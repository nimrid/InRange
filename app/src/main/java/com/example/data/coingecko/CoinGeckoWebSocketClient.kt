package com.example.data.coingecko

import com.example.domain.LivePoolStatsSnapshot
import com.example.domain.PoolTradeEvent
import com.example.domain.StreamConnectionState
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject

sealed interface CoinGeckoWsEvent {
  data class Trade(val trade: PoolTradeEvent) : CoinGeckoWsEvent

  data class OhlcvTick(
    val poolAddress: String,
    val interval: String,
    val tokenSide: String,
    val timestampSeconds: Long,
    val openUsd: Double,
    val highUsd: Double,
    val lowUsd: Double,
    val closeUsd: Double,
    val volumeUsd: Double
  ) : CoinGeckoWsEvent

  data class PoolStats(val snapshot: LivePoolStatsSnapshot) : CoinGeckoWsEvent
}

/**
 * Lifecycle-aware CoinGecko WebSocket client (`wss://stream.coingecko.com/v1`)
 * streaming sub-second OnchainTrade (G2), OnchainOHLCV (G3), and OnchainPoolStats (G5)
 * updates for Solana pools while the app is in the foreground.
 *
 * Automatically disconnects on backgrounding (saving battery & API credits) and degrades
 * silently to REST polling when no Analyst/Pro key is present or auth is rejected.
 */
class CoinGeckoWebSocketClient(
  private val httpClient: OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(15, TimeUnit.SECONDS)
    .readTimeout(0, TimeUnit.MILLISECONDS) // Persistent WebSocket stream
    .pingInterval(25, TimeUnit.SECONDS)
    .retryOnConnectionFailure(true)
    .build()
) {
  companion object {
    internal fun wsEndpointForProxy(proxyBaseUrl: String = CoinGeckoClient.DEFAULT_PROXY_BASE_URL): String {
      val base = CoinGeckoClient.resolveProxyBaseUrl(proxyBaseUrl)
      val wsBase = when {
        base.startsWith("https://", ignoreCase = true) -> "wss://" + base.removePrefix("https://")
        base.startsWith("http://", ignoreCase = true) -> "ws://" + base.removePrefix("http://")
        else -> "wss://inrange-coingecko-proxy.aoki91460.workers.dev"
      }
      return "$wsBase/ws"
    }

    private const val CHANNEL_TRADE = "OnchainTrade"
    private const val CHANNEL_OHLCV = "OnchainOHLCV"
    private const val CHANNEL_STATS = "OnchainPoolStats"
    private const val MAX_POOLS_PER_CHANNEL = 90

    fun mapTimeframeToWsInterval(timeframe: String): String = when (timeframe) {
      "minute" -> "15m"
      "day" -> "1d"
      else -> "1h"
    }

    /**
     * Pure parser for CoinGecko WebSocket JSON frames (`G2`, `G3`, `G5`).
     * Supports both flat top-level payloads and ActionCable `"message"` envelopes.
     */
    fun parseWsMessage(rawText: String): CoinGeckoWsEvent? {
      if (rawText.isBlank()) return null
      val root = runCatching { JSONObject(rawText) }.getOrNull() ?: return null
      // Ignore ActionCable control frames here (handled separately in listener)
      if (root.has("type") && !root.has("ch") && !root.has("pa") && !root.has("message")) {
        return null
      }
      val payload = root.optJSONObject("message") ?: root
      val chField = payload.optString("ch", "").ifBlank {
        val rawC = payload.opt("c")
        if (rawC is String) rawC else ""
      }
      if (chField.isBlank()) return null

      val network = payload.optString("n", "")
      if (network.isNotBlank() && !network.equals("solana", ignoreCase = true)) {
        return null
      }
      val poolAddress = payload.optString("pa", "").trim()
      if (poolAddress.isBlank()) return null

      return when (chField) {
        "G2" -> parseG2Trade(payload, poolAddress)
        "G3" -> parseG3Ohlcv(payload, poolAddress)
        "G5" -> parseG5Stats(payload, poolAddress)
        else -> null
      }
    }

    private fun parseG2Trade(obj: JSONObject, poolAddress: String): CoinGeckoWsEvent.Trade? {
      val priceQuote = obj.optDouble("pc", Double.NaN)
      val priceUsd = obj.optDouble("pu", Double.NaN)
      val volUsd = obj.optDouble("vo", 0.0)
      if ((!priceQuote.isFinite() || priceQuote <= 0.0) && (!priceUsd.isFinite() || priceUsd <= 0.0)) {
        return null
      }
      val rawTs = obj.optLong("t", System.currentTimeMillis())
      val tsMillis = if (rawTs in 1L..9_999_999_999L) rawTs * 1000L else rawTs
      val tradeType = obj.optString("ty", "b")
      val txHash = obj.optString("tx", "")
      val txFrom = obj.optString("txf", "")
      val baseAmt = obj.optDouble("to", 0.0).takeIf { it.isFinite() } ?: 0.0
      val quoteAmt = obj.optDouble("toq", 0.0).takeIf { it.isFinite() } ?: 0.0

      return CoinGeckoWsEvent.Trade(
        PoolTradeEvent(
          id = txHash.ifBlank { "ws_${poolAddress.take(6)}_$tsMillis" },
          poolAddress = poolAddress,
          txHash = txHash,
          txFromAddress = txFrom,
          isBuy = !tradeType.equals("s", ignoreCase = true),
          volumeUsd = volUsd.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0,
          priceQuote = priceQuote.takeIf { it.isFinite() && it > 0.0 } ?: 0.0,
          priceUsd = priceUsd.takeIf { it.isFinite() && it > 0.0 } ?: 0.0,
          baseAmount = baseAmt,
          quoteAmount = quoteAmt,
          timestampMillis = tsMillis,
          isAnomalous = false,
          isFromWebSocket = true
        )
      )
    }

    private fun parseG3Ohlcv(obj: JSONObject, poolAddress: String): CoinGeckoWsEvent.OhlcvTick? {
      val open = obj.optDouble("o", Double.NaN)
      val high = obj.optDouble("h", Double.NaN)
      val low = obj.optDouble("l", Double.NaN)
      val close = obj.optDouble("c", Double.NaN)
      if (!open.isFinite() || !high.isFinite() || !low.isFinite() || !close.isFinite() ||
        open <= 0.0 || high <= 0.0 || low <= 0.0 || close <= 0.0
      ) {
        return null
      }
      val volume = obj.optDouble("v", 0.0).takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
      val rawTs = obj.optLong("t", System.currentTimeMillis() / 1000L)
      val tsSeconds = if (rawTs > 9_999_999_999L) rawTs / 1000L else rawTs
      return CoinGeckoWsEvent.OhlcvTick(
        poolAddress = poolAddress,
        interval = obj.optString("i", "1h"),
        tokenSide = obj.optString("to", "base"),
        timestampSeconds = tsSeconds,
        openUsd = open,
        highUsd = high,
        lowUsd = low,
        closeUsd = close,
        volumeUsd = volume
      )
    }

    private fun parseG5Stats(obj: JSONObject, poolAddress: String): CoinGeckoWsEvent.PoolStats {
      val m5 = obj.optJSONObject("m5")
      val h1 = obj.optJSONObject("h1")
      val h24 = obj.optJSONObject("h24")
      val rawTs = obj.optLong("t", System.currentTimeMillis() / 1000L)
      val tsMillis = if (rawTs in 1L..9_999_999_999L) rawTs * 1000L else rawTs

      return CoinGeckoWsEvent.PoolStats(
        LivePoolStatsSnapshot(
          poolAddress = poolAddress,
          buys5m = m5?.optInt("b", 0) ?: 0,
          sells5m = m5?.optInt("s", 0) ?: 0,
          buyVol5mUsd = m5?.optDouble("bvo", 0.0)?.takeIf { it.isFinite() } ?: 0.0,
          sellVol5mUsd = m5?.optDouble("svo", 0.0)?.takeIf { it.isFinite() } ?: 0.0,
          buys1h = h1?.optInt("b", 0) ?: 0,
          sells1h = h1?.optInt("s", 0) ?: 0,
          buyVol1hUsd = h1?.optDouble("bvo", 0.0)?.takeIf { it.isFinite() } ?: 0.0,
          sellVol1hUsd = h1?.optDouble("svo", 0.0)?.takeIf { it.isFinite() } ?: 0.0,
          buys24h = h24?.optInt("b", 0) ?: 0,
          sells24h = h24?.optInt("s", 0) ?: 0,
          buyVol24hUsd = h24?.optDouble("bvo", 0.0)?.takeIf { it.isFinite() } ?: 0.0,
          sellVol24hUsd = h24?.optDouble("svo", 0.0)?.takeIf { it.isFinite() } ?: 0.0,
          updatedAtMillis = tsMillis
        )
      )
    }
  }

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val lock = Any()

  private val _connectionState = MutableStateFlow(StreamConnectionState.IDLE)
  val connectionState: StateFlow<StreamConnectionState> = _connectionState.asStateFlow()

  private val _events = MutableSharedFlow<CoinGeckoWsEvent>(
    replay = 0,
    extraBufferCapacity = 64,
    onBufferOverflow = BufferOverflow.DROP_OLDEST
  )
  val events: SharedFlow<CoinGeckoWsEvent> = _events.asSharedFlow()

  private var webSocket: WebSocket? = null
  private var reconnectJob: Job? = null
  private var reconnectAttempt = 0
  private var authRejected = false

  private var isForeground = false
  private var trackedPools: List<String> = emptyList()
  private var ohlcvPool: String? = null
  private var ohlcvInterval: String = "1h"

  private val subscribedChannels = mutableSetOf<String>()
  private val confirmedChannels = mutableSetOf<String>()

  fun setForegroundActive(active: Boolean) {
    synchronized(lock) {
      if (isForeground == active) return
      isForeground = active
      if (!active) {
        disconnectLocked(targetState = if (!authRejected) StreamConnectionState.IDLE else StreamConnectionState.UNAVAILABLE)
      } else {
        syncConnectionLocked()
      }
    }
  }

  fun updateSubscriptions(
    poolAddresses: List<String>,
    activeOhlcvPool: String?,
    activeOhlcvTimeframe: String
  ) {
    val cleanPools = poolAddresses
      .map { it.trim() }
      .filter { it.isNotEmpty() }
      .distinct()
      .take(MAX_POOLS_PER_CHANNEL)
    val cleanOhlcvPool = activeOhlcvPool?.trim()?.takeIf { it.isNotEmpty() }
    val mappedInterval = mapTimeframeToWsInterval(activeOhlcvTimeframe)

    synchronized(lock) {
      val poolsChanged = cleanPools != trackedPools
      val ohlcvChanged = cleanOhlcvPool != ohlcvPool || mappedInterval != ohlcvInterval
      trackedPools = cleanPools
      ohlcvPool = cleanOhlcvPool
      ohlcvInterval = mappedInterval

      if (!isForeground) return
      if (trackedPools.isEmpty() && ohlcvPool == null) {
        disconnectLocked(targetState = if (!authRejected) StreamConnectionState.IDLE else StreamConnectionState.UNAVAILABLE)
        return
      }
      if (webSocket == null) {
        syncConnectionLocked()
        return
      }
      if (poolsChanged) {
        sendPoolFiltersLocked(CHANNEL_TRADE)
        sendPoolFiltersLocked(CHANNEL_STATS)
      }
      if (ohlcvChanged) {
        if (ohlcvPool != null) {
          ensureChannelSubscribedLocked(CHANNEL_OHLCV)
          sendOhlcvFilterLocked()
        } else if (CHANNEL_OHLCV in subscribedChannels) {
          sendUnsubscribeLocked(CHANNEL_OHLCV)
        }
      }
    }
  }

  fun shutdown() {
    synchronized(lock) {
      isForeground = false
      disconnectLocked(StreamConnectionState.IDLE)
    }
    scope.cancel()
  }

  private fun syncConnectionLocked() {
    if (authRejected) {
      _connectionState.value = StreamConnectionState.UNAVAILABLE
      return
    }
    if (!isForeground || (trackedPools.isEmpty() && ohlcvPool == null)) {
      disconnectLocked(StreamConnectionState.IDLE)
      return
    }
    if (webSocket != null) return

    reconnectJob?.cancel()
    reconnectJob = null
    subscribedChannels.clear()
    confirmedChannels.clear()
    _connectionState.value = if (reconnectAttempt > 0) {
      StreamConnectionState.RECONNECTING
    } else {
      StreamConnectionState.CONNECTING
    }

    val request = Request.Builder()
      .url(wsEndpointForProxy())
      .header("User-Agent", "InRange-Android/1.0")
      .build()

    webSocket = httpClient.newWebSocket(request, socketListener)
  }

  private fun disconnectLocked(targetState: StreamConnectionState) {
    reconnectJob?.cancel()
    reconnectJob = null
    subscribedChannels.clear()
    confirmedChannels.clear()
    val ws = webSocket
    webSocket = null
    ws?.close(1000, "lifecycle")
    _connectionState.value = targetState
  }

  private fun scheduleReconnectLocked() {
    if (!isForeground || authRejected || (trackedPools.isEmpty() && ohlcvPool == null)) {
      _connectionState.value = if (!authRejected) {
        StreamConnectionState.IDLE
      } else {
        StreamConnectionState.UNAVAILABLE
      }
      return
    }
    reconnectJob?.cancel()
    val delayMs = (2_000L shl reconnectAttempt.coerceAtMost(4)).coerceAtMost(30_000L)
    reconnectAttempt++
    _connectionState.value = StreamConnectionState.RECONNECTING
    reconnectJob = scope.launch {
      delay(delayMs)
      synchronized(lock) {
        if (isForeground && webSocket == null && !authRejected) {
          syncConnectionLocked()
        }
      }
    }
  }

  private fun ensureChannelSubscribedLocked(channel: String) {
    val ws = webSocket ?: return
    if (channel in subscribedChannels) return
    subscribedChannels.add(channel)
    val payload = JSONObject().apply {
      put("command", "subscribe")
      put("identifier", JSONObject().put("channel", channel).toString())
    }
    ws.send(payload.toString())
  }

  private fun sendUnsubscribeLocked(channel: String) {
    val ws = webSocket ?: return
    subscribedChannels.remove(channel)
    confirmedChannels.remove(channel)
    val payload = JSONObject().apply {
      put("command", "unsubscribe")
      put("identifier", JSONObject().put("channel", channel).toString())
    }
    ws.send(payload.toString())
  }

  private fun sendPoolFiltersLocked(channel: String) {
    val ws = webSocket ?: return
    if (channel !in confirmedChannels) return
    val pools = buildSet {
      addAll(trackedPools)
      ohlcvPool?.let { add(it) }
    }.take(MAX_POOLS_PER_CHANNEL)
    if (pools.isEmpty()) return

    val addressesArr = JSONArray().apply {
      pools.forEach { put("solana:$it") }
    }
    val dataObj = JSONObject().apply {
      put("network_id:pool_addresses", addressesArr)
      put("action", "set_pools")
    }
    val msg = JSONObject().apply {
      put("command", "message")
      put("identifier", JSONObject().put("channel", channel).toString())
      put("data", dataObj.toString())
    }
    ws.send(msg.toString())
  }

  private fun sendOhlcvFilterLocked() {
    val ws = webSocket ?: return
    if (CHANNEL_OHLCV !in confirmedChannels) return
    val targetPool = ohlcvPool ?: return

    val addressesArr = JSONArray().put("solana:$targetPool")
    val dataObj = JSONObject().apply {
      put("network_id:pool_addresses", addressesArr)
      put("interval", ohlcvInterval)
      put("token", "base")
      put("action", "set_pools")
    }
    val msg = JSONObject().apply {
      put("command", "message")
      put("identifier", JSONObject().put("channel", CHANNEL_OHLCV).toString())
      put("data", dataObj.toString())
    }
    ws.send(msg.toString())
  }

  private val socketListener = object : WebSocketListener() {
    override fun onOpen(webSocket: WebSocket, response: Response) {
      synchronized(lock) {
        if (this@CoinGeckoWebSocketClient.webSocket !== webSocket) {
          webSocket.close(1000, "superseded")
          return
        }
        reconnectAttempt = 0
        _connectionState.value = StreamConnectionState.LIVE
        ensureChannelSubscribedLocked(CHANNEL_TRADE)
        ensureChannelSubscribedLocked(CHANNEL_STATS)
        if (ohlcvPool != null) {
          ensureChannelSubscribedLocked(CHANNEL_OHLCV)
        }
      }
    }

    override fun onMessage(webSocket: WebSocket, text: String) {
      val root = runCatching { JSONObject(text) }.getOrNull() ?: return
      when (root.optString("type", "")) {
        "ping", "welcome" -> return
        "confirm_subscription" -> {
          val idStr = root.optString("identifier", "")
          val channel = runCatching { JSONObject(idStr).optString("channel", "") }.getOrDefault("")
          synchronized(lock) {
            if (this@CoinGeckoWebSocketClient.webSocket !== webSocket) return
            if (channel.isNotBlank()) {
              confirmedChannels.add(channel)
              when (channel) {
                CHANNEL_TRADE, CHANNEL_STATS -> sendPoolFiltersLocked(channel)
                CHANNEL_OHLCV -> sendOhlcvFilterLocked()
              }
            }
          }
          return
        }

        "reject_subscription" -> {
          val idStr = root.optString("identifier", "")
          val channel = runCatching { JSONObject(idStr).optString("channel", "") }.getOrDefault("")
          synchronized(lock) {
            if (this@CoinGeckoWebSocketClient.webSocket !== webSocket) return
            subscribedChannels.remove(channel)
            confirmedChannels.remove(channel)
            // If core on-chain channels are rejected (e.g. API tier lacks WS access), disable WS cleanly
            if ((channel == CHANNEL_TRADE || channel == CHANNEL_STATS) && confirmedChannels.isEmpty()) {
              authRejected = true
              disconnectLocked(StreamConnectionState.UNAVAILABLE)
            }
          }
          return
        }
      }

      parseWsMessage(text)?.let { event ->
        _events.tryEmit(event)
      }
    }

    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
      webSocket.close(1000, null)
    }

    override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
      synchronized(lock) {
        if (this@CoinGeckoWebSocketClient.webSocket !== webSocket) return
        this@CoinGeckoWebSocketClient.webSocket = null
        subscribedChannels.clear()
        confirmedChannels.clear()
        if (code != 1000 && isForeground) {
          scheduleReconnectLocked()
        } else if (!isForeground) {
          _connectionState.value = if (!authRejected) StreamConnectionState.IDLE else StreamConnectionState.UNAVAILABLE
        }
      }
    }

    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
      synchronized(lock) {
        if (this@CoinGeckoWebSocketClient.webSocket !== webSocket) return
        this@CoinGeckoWebSocketClient.webSocket = null
        subscribedChannels.clear()
        confirmedChannels.clear()
        if (response != null && response.code in listOf(401, 403, 404, 405, 426)) {
          // Proxy /ws route unavailable or tier lacks WS access — stop retrying and stay cleanly on REST
          authRejected = true
          _connectionState.value = StreamConnectionState.UNAVAILABLE
          return
        }
        scheduleReconnectLocked()
      }
    }
  }
}
