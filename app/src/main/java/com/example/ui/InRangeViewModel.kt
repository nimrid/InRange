package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.alerts.LpAlertEvaluator
import com.example.alerts.LpAlertWorker
import com.example.alerts.LpNotificationManager
import com.example.data.coingecko.CoinGeckoClient
import com.example.data.coingecko.CoinGeckoDiagnostic
import com.example.data.coingecko.CoinGeckoTransportMode
import com.example.data.coingecko.CoinGeckoWebSocketClient
import com.example.data.coingecko.CoinGeckoWsEvent
import com.example.data.jupiter.JupiterQuote
import com.example.data.jupiter.JupiterSwapClient
import com.example.data.local.AlertEventEntity
import com.example.data.local.InRangeDatabase
import com.example.data.local.LpPositionRepository
import com.example.data.local.TrackedPositionEntity
import com.example.data.scanner.DiscoveredLpPosition
import com.example.data.scanner.WalletLpScanner
import com.example.domain.DexProtocol
import com.example.domain.DlmmShape
import com.example.domain.LivePoolStatsSnapshot
import com.example.domain.LpDepositPlan
import com.example.domain.LpMathEngine
import com.example.domain.OhlcvCandle
import com.example.domain.PoolHealthScorer
import com.example.domain.PoolLiquidityEvent
import com.example.domain.PoolOpportunity
import com.example.domain.PoolSortOption
import com.example.domain.PoolTradeEvent
import com.example.domain.PricedWalletToken
import com.example.domain.RangeEvaluation
import com.example.domain.RangeStatus
import com.example.domain.ScreenerPreset
import com.example.domain.StreamConnectionState
import com.example.domain.TimeInRangeBacktest
import com.example.domain.TokenAnalystIntel
import com.example.domain.WalletMatchedPool
import com.example.solana.Base58
import com.example.solana.SolanaCluster
import com.example.solana.SolanaRpcClient
import com.example.solana.SolanaUnits
import com.example.wallet.ConnectionMode
import com.example.wallet.MwaResult
import com.example.wallet.MwaWalletManager
import com.example.wallet.PersistedWalletSession
import com.example.wallet.WalletSessionStore
import com.example.widget.InRangeWidgetProvider
import com.solana.mobilewalletadapter.clientlib.ActivityResultSender
import java.math.BigDecimal
import java.math.RoundingMode
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class InRangeTab(val route: String) {
  HOME("home"),
  DISCOVER("discover"),
  ALERTS("alerts")
}

data class EnrichedPosition(
  val entity: TrackedPositionEntity,
  val livePool: PoolOpportunity?,
  val evaluation: RangeEvaluation,
  val currentRatio: Double,
  val currentReserveUsd: Double,
  val currentVolume24hUsd: Double
)

data class RangeLabState(
  val pool: PoolOpportunity,
  val editingPositionId: Long? = null,
  val candles: List<OhlcvCandle> = emptyList(),
  val timeframe: String = "hour",
  val isLoadingChart: Boolean = false,
  val analystIntel: TokenAnalystIntel? = null,
  val isLoadingIntel: Boolean = false,
  val recentTrades: List<PoolTradeEvent> = emptyList(),
  val isLoadingTrades: Boolean = false,
  val tradeMinVolumeUsd: Double = 0.0,
  val liquidityEvents: List<PoolLiquidityEvent> = emptyList(),
  val isLoadingLiquidityEvents: Boolean = false,
  val liveStats: LivePoolStatsSnapshot? = null,
  val isStreamingLive: Boolean = false,
  val lowerPctOffset: Float = -15f, // e.g. -15% below current ratio
  val upperPctOffset: Float = 15f,  // e.g. +15% above current ratio
  val depositUsd: Double = 1000.0,
  val dlmmShape: DlmmShape = DlmmShape.SPOT,
  val maxIlAlertPct: Float = 4.0f,
  val liquidityFloorMultiplier: Float = 0.5f // alert if TVL drops below 50% of current
) {
  val minRatio: Double
    get() = (pool.pairRatio * (1.0 + lowerPctOffset / 100.0)).coerceAtLeast(1e-12)

  val maxRatio: Double
    get() = (pool.pairRatio * (1.0 + upperPctOffset / 100.0)).coerceAtLeast(minRatio * 1.01)

  val projectedEval: RangeEvaluation
    get() = LpMathEngine.evaluatePosition(
      entryRatio = pool.pairRatio,
      currentRatio = pool.pairRatio,
      minRatio = minRatio,
      maxRatio = maxRatio,
      depositUsd = depositUsd,
      volume24hUsd = pool.volume24hUsd,
      reserveUsd = pool.reserveUsd,
      feeTierBps = pool.feeTierBps,
      elapsedHours = 24.0,
      isFullRangeAmm = pool.dexProtocol.isFullRangeAmm
    )

  val worstCaseBoundIlPct: Double
    get() = LpMathEngine.worstCaseBoundIlPct(
      entryRatio = pool.pairRatio,
      minRatio = minRatio,
      maxRatio = maxRatio,
      isFullRangeAmm = pool.dexProtocol.isFullRangeAmm
    )

  val timeInRangeBacktest: TimeInRangeBacktest?
    get() = LpMathEngine.calculateTimeInRangeBacktest(
      candles = candles,
      minRatio = minRatio,
      maxRatio = maxRatio,
      timeframe = timeframe
    )
}

data class RebalanceSheetState(
  val poolAddress: String,
  val pairName: String,
  val dexId: String,
  val inputMint: String,
  val outputMint: String,
  val inputSymbol: String,
  val outputSymbol: String,
  val inputDecimals: Int = 9,
  val outputDecimals: Int = 6,
  val inputWalletBalance: Double? = null,
  val amountInput: String = "0.25",
  val slippageBps: Int = 50,
  val quote: JupiterQuote? = null,
  val isQuoting: Boolean = false,
  val quoteError: String? = null,
  val lastTxSignature: String? = null,
  val txConfirmationStatus: String? = null
)

data class WalletLpScanState(
  val walletInput: String = "",
  val lastScannedWallet: String? = null,
  val isScanning: Boolean = false,
  val hasScanned: Boolean = false,
  val discovered: List<DiscoveredLpPosition> = emptyList(),
  val warnings: List<String> = emptyList(),
  val errorMessage: String? = null
)

data class InRangeUiState(
  val session: PersistedWalletSession = PersistedWalletSession(),
  val selectedTab: InRangeTab = InRangeTab.HOME,
  val selectedDexFilter: DexProtocol = DexProtocol.ALL,
  val selectedScreenerPreset: ScreenerPreset = ScreenerPreset.ALL_LIVE,
  val selectedSort: PoolSortOption = PoolSortOption.BEST_YIELD,
  val walletOnlyFilter: Boolean = false,
  val searchQuery: String = "",
  val discoverPools: List<PoolOpportunity> = emptyList(),
  val discoverPage: Int = 1,
  val discoverHasMore: Boolean = true,
  val screenerPools: List<PoolOpportunity> = emptyList(),
  val screenerPage: Int = 1,
  val screenerHasMore: Boolean = true,
  val isLoadingScreener: Boolean = false,
  val isLoadingMorePools: Boolean = false,
  val walletDiscoveredPools: List<PoolOpportunity> = emptyList(),
  val isLoadingWalletPools: Boolean = false,
  val searchResults: List<PoolOpportunity> = emptyList(),
  val isSearchingPools: Boolean = false,
  val lastPoolsUpdatedAtMillis: Long? = null,
  val livePoolCache: Map<String, PoolOpportunity> = emptyMap(),
  val liveStatsByPool: Map<String, LivePoolStatsSnapshot> = emptyMap(),
  val wsConnectionState: StreamConnectionState = StreamConnectionState.IDLE,
  val enrichedPositions: List<EnrichedPosition> = emptyList(),
  val alertEvents: List<AlertEventEntity> = emptyList(),
  val walletTokens: List<PricedWalletToken> = emptyList(),
  val solBalance: Double? = null,
  val solPriceUsd: Double? = null,
  val isLoadingPools: Boolean = false,
  val isCheckingAlerts: Boolean = false,
  val isBusyMwa: Boolean = false,
  val busyMwaLabel: String? = null,
  val poolsError: String? = null,
  val transportMode: CoinGeckoTransportMode = CoinGeckoTransportMode.PUBLIC_FALLBACK,
  val diagnosticResult: CoinGeckoDiagnostic? = null,
  val isRunningDiagnostic: Boolean = false,
  val hasNotificationPermission: Boolean = true,
  val toastMessage: String? = null,
  val toastIsError: Boolean = false,
  val showNoWalletDialog: Boolean = false,
  val showPreferencesSheet: Boolean = false,
  val rangeLab: RangeLabState? = null,
  val rebalanceSheet: RebalanceSheetState? = null,
  val walletLpScan: WalletLpScanState? = null
) {
  val isMwaConnected: Boolean
    get() = session.connectionMode == ConnectionMode.MWA_CONNECTED && !session.publicKeyBase58.isNullOrBlank()

  val totalDepositUsd: Double
    get() = enrichedPositions.sumOf { it.entity.depositUsd }

  val totalDailyFeeRunRateUsd: Double
    get() = enrichedPositions.sumOf { it.evaluation.estimatedDailyFeeUsd }

  val totalEarnedFeesUsd: Double
    get() = enrichedPositions.sumOf { it.evaluation.estimatedEarnedFeesUsd }

  val totalIlUsd: Double
    get() = enrichedPositions.sumOf { it.evaluation.concentratedIlUsd }

  val totalNetPnlUsd: Double
    get() = totalEarnedFeesUsd - totalIlUsd

  val inRangeCount: Int
    get() = enrichedPositions.count {
      it.evaluation.status == RangeStatus.IN_RANGE || it.evaluation.status == RangeStatus.NEAR_EDGE
    }

  val unreadAlertsCount: Int
    get() = alertEvents.count { !it.isRead }

  val walletMatchedPools: List<WalletMatchedPool>
    get() = if (!isMwaConnected) {
      emptyList()
    } else {
      val combined = LinkedHashMap<String, PoolOpportunity>()
      walletDiscoveredPools.forEach { combined[it.poolAddress] = it }
      discoverPools.forEach { combined.putIfAbsent(it.poolAddress, it) }
      LpMathEngine.matchPoolsForWallet(
        pools = combined.values.toList(),
        solBalance = solBalance,
        walletTokens = walletTokens
      )
    }

  val canLoadMoreDiscoverPools: Boolean
    get() {
      val query = searchQuery.trim()
      if (query.length >= 2 || walletOnlyFilter) return false
      return if (selectedScreenerPreset != ScreenerPreset.ALL_LIVE) {
        screenerHasMore && screenerPage < 10 && !isLoadingScreener
      } else {
        discoverHasMore && discoverPage < 10 && !isLoadingPools
      }
    }

  val filteredDiscoverPools: List<PoolOpportunity>
    get() {
      val query = searchQuery.trim().lowercase()
      val isScreenerMode = selectedScreenerPreset != ScreenerPreset.ALL_LIVE &&
        query.length < 2 &&
        !walletOnlyFilter

      val poolSource = when {
        query.length >= 2 && searchResults.isNotEmpty() -> {
          val merged = LinkedHashMap<String, PoolOpportunity>()
          searchResults.forEach { merged[it.poolAddress] = it }
          discoverPools.forEach { merged.putIfAbsent(it.poolAddress, it) }
          merged.values.toList()
        }

        walletOnlyFilter && isMwaConnected -> {
          walletMatchedPools.map { it.pool }
        }

        // Never silently fall back to discoverPools when a screener tab is active
        isScreenerMode -> screenerPools

        else -> discoverPools
      }

      val base = poolSource.filter { pool ->
        val matchesDex = selectedDexFilter == DexProtocol.ALL || pool.dexProtocol == selectedDexFilter
        val matchesQuery = query.isEmpty() ||
          pool.name.lowercase().contains(query) ||
          pool.baseSymbol.lowercase().contains(query) ||
          pool.quoteSymbol.lowercase().contains(query) ||
          pool.poolAddress.lowercase().contains(query) ||
          pool.baseMint.lowercase().contains(query) ||
          searchResults.any { it.poolAddress == pool.poolAddress }
        val isInvestable = when {
          query.isNotEmpty() || walletOnlyFilter -> true
          isScreenerMode -> pool.reserveUsd >= 1_000.0 && pool.priceChange24hPct > -98.0
          selectedDexFilter != DexProtocol.ALL -> pool.reserveUsd >= 1_000.0 && pool.priceChange24hPct > -95.0
          else -> pool.reserveUsd >= 5_000.0 && pool.priceChange24hPct > -95.0
        }
        matchesDex && matchesQuery && isInvestable
      }

      if (isScreenerMode) {
        return base
      }

      return when (selectedSort) {
        PoolSortOption.BEST_YIELD -> base.sortedByDescending {
          // Prioritize healthy liquidity pools that print sustainable fee velocity
          val tvlWeight = (it.reserveUsd / 25_000.0).coerceIn(0.05, 1.0)
          it.dailyFeePer1kUsd * tvlWeight
        }
        PoolSortOption.MOST_ACTIVE -> base.sortedByDescending { it.volume24hUsd }
        PoolSortOption.DEEPEST_TVL -> base.sortedByDescending { it.reserveUsd }
        PoolSortOption.TRENDING -> base.sortedByDescending { it.volume1hUsd }
      }
    }

  val topThreeCuratedPicks: List<PoolOpportunity>
    get() = discoverPools
      .filter { it.reserveUsd >= 25_000.0 && it.volume24hUsd >= 10_000.0 && it.priceChange24hPct > -90.0 }
      .sortedByDescending { it.healthScore * 0.65 + (it.dailyFeePer1kUsd.coerceAtMost(80.0)) * 0.7 }
      .take(3)
      .ifEmpty { discoverPools.filter { it.reserveUsd >= 5_000.0 }.take(3) }
}

class InRangeViewModel(application: Application) : AndroidViewModel(application) {
  private val appContext = application.applicationContext
  private val sessionStore = WalletSessionStore(appContext)
  private val repository = LpPositionRepository(InRangeDatabase.getInstance(appContext).dao())
  private val coinGeckoClient = CoinGeckoClient()
  private val jupiterClient = JupiterSwapClient()
  private val rpcClient = SolanaRpcClient()
  private val mwaManager = MwaWalletManager()
  private val alertEvaluator = LpAlertEvaluator(appContext, repository, coinGeckoClient)
  private val walletLpScanner = WalletLpScanner(rpcClient, coinGeckoClient)
  private val wsClient = CoinGeckoWebSocketClient()

  private val _livePoolsMap = MutableStateFlow<Map<String, PoolOpportunity>>(emptyMap())
  private val _uiState = MutableStateFlow(
    InRangeUiState(
      hasNotificationPermission = LpNotificationManager.hasNotificationPermission(appContext),
      transportMode = coinGeckoClient.activeTransportMode(""),
      wsConnectionState = wsClient.connectionState.value
    )
  )
  val uiState: StateFlow<InRangeUiState> = _uiState.asStateFlow()

  private var searchJob: Job? = null
  private var quoteJob: Job? = null
  private var screenerJob: Job? = null
  private var loadMoreJob: Job? = null
  private var lastSubscribedPoolsKey: String = ""
  private val lastLiveBreachAlertMillis = HashMap<Long, Long>()

  init {
    LpNotificationManager.ensureChannel(appContext)

    // Observe CoinGecko WebSocket connection status
    viewModelScope.launch {
      wsClient.connectionState.collect { wsState ->
        _uiState.update { cur ->
          cur.copy(
            wsConnectionState = wsState,
            rangeLab = cur.rangeLab?.copy(isStreamingLive = wsState == StreamConnectionState.LIVE)
          )
        }
      }
    }

    // Observe real-time CoinGecko WebSocket events (G2 Trades, G3 OHLCV, G5 Pool Stats)
    viewModelScope.launch {
      wsClient.events.collect { event ->
        handleWebSocketEvent(event)
      }
    }

    // Kick off live CoinGecko pool loading immediately without waiting on DataStore/WorkManager
    refreshDiscoverPools(forceRefresh = false)

    viewModelScope.launch {
      sessionStore.sessionFlow
        .distinctUntilChanged()
        .collect { persisted ->
          val prev = _uiState.value.session
          val mode = coinGeckoClient.activeTransportMode(persisted.proxyBaseUrl)
          _uiState.update { it.copy(session = persisted, transportMode = mode) }

          runCatching {
            LpAlertWorker.schedule(appContext, persisted.pollIntervalMinutes)
          }

          val proxyChanged = prev.proxyBaseUrl != persisted.proxyBaseUrl
          if (proxyChanged || (_uiState.value.discoverPools.isEmpty() && !_uiState.value.isLoadingPools)) {
            refreshDiscoverPools(forceRefresh = proxyChanged)
          }
          if (persisted.publicKeyBase58 != null &&
            (prev.publicKeyBase58 != persisted.publicKeyBase58 || prev.cluster != persisted.cluster || _uiState.value.solBalance == null)
          ) {
            refreshWalletBalances()
          }
        }
    }

    viewModelScope.launch {
      combine(
        repository.positions,
        _livePoolsMap,
        repository.alertEvents
      ) { positions, liveMap, alerts ->
        Triple(positions, liveMap, alerts)
      }.collect { (positions, liveMap, alerts) ->
        val now = System.currentTimeMillis()
        val enriched = positions.map { entity ->
          val live = liveMap[entity.poolAddress]
          val ratio = live?.pairRatio ?: entity.lastObservedRatio
          val reserve = live?.reserveUsd ?: entity.lastObservedReserveUsd
          val volume24h = live?.volume24hUsd ?: entity.lastObservedVolume24h
          val elapsedHours = ((now - entity.createdAtMillis).coerceAtLeast(600_000L)) / 3_600_000.0
          val eval = LpMathEngine.evaluatePosition(
            entryRatio = entity.entryPairRatio,
            currentRatio = ratio,
            minRatio = entity.minPairRatio,
            maxRatio = entity.maxPairRatio,
            depositUsd = entity.depositUsd,
            volume24hUsd = volume24h,
            reserveUsd = reserve,
            feeTierBps = entity.feeTierBps,
            elapsedHours = elapsedHours,
            nearEdgeBufferPct = entity.nearEdgeBufferPct,
            isFullRangeAmm = DexProtocol.fromDexId(entity.dexId).isFullRangeAmm
          )
          EnrichedPosition(
            entity = entity,
            livePool = live,
            evaluation = eval,
            currentRatio = ratio,
            currentReserveUsd = reserve,
            currentVolume24hUsd = volume24h
          )
        }
        _uiState.update {
          it.copy(
            enrichedPositions = enriched,
            livePoolCache = liveMap,
            alertEvents = alerts
          )
        }
        val poolKey = positions.map { it.poolAddress }.distinct().sorted().joinToString(",")
        if (poolKey != lastSubscribedPoolsKey) {
          lastSubscribedPoolsKey = poolKey
          syncWebSocketSubscriptions()
        }
      }
    }
  }

  override fun onCleared() {
    super.onCleared()
    wsClient.shutdown()
  }

  fun setAppInForeground(inForeground: Boolean) {
    wsClient.setForegroundActive(inForeground)
    if (inForeground) {
      syncWebSocketSubscriptions()
    }
  }

  private fun syncWebSocketSubscriptions() {
    val state = _uiState.value
    val trackedAddrs = state.enrichedPositions.map { it.entity.poolAddress }
    val labPoolAddr = state.rangeLab?.pool?.poolAddress
    val allPools = buildList {
      addAll(trackedAddrs)
      if (!labPoolAddr.isNullOrBlank()) add(labPoolAddr)
    }.distinct()
    wsClient.updateSubscriptions(
      poolAddresses = allPools,
      activeOhlcvPool = labPoolAddr,
      activeOhlcvTimeframe = state.rangeLab?.timeframe ?: "hour"
    )
  }

  private fun handleWebSocketEvent(event: CoinGeckoWsEvent) {
    when (event) {
      is CoinGeckoWsEvent.Trade -> {
        val trade = event.trade
        val poolAddr = trade.poolAddress
        var newRatio = trade.priceQuote
        _livePoolsMap.update { currentMap ->
          val existing = currentMap[poolAddr] ?: return@update currentMap
          val inferredQuoteUsd = if (trade.priceQuote > 0.0 && trade.priceUsd > 0.0) {
            (trade.priceUsd / trade.priceQuote).takeIf { it.isFinite() && it > 0.0 } ?: existing.quotePriceUsd
          } else {
            existing.quotePriceUsd
          }
          val resolvedRatio = when {
            trade.priceQuote > 0.0 -> trade.priceQuote
            trade.priceUsd > 0.0 && inferredQuoteUsd > 0.0 -> trade.priceUsd / inferredQuoteUsd
            else -> existing.pairRatio
          }
          newRatio = resolvedRatio
          val resolvedBaseUsd = if (trade.priceUsd > 0.0) trade.priceUsd else resolvedRatio * inferredQuoteUsd
          currentMap + (
            poolAddr to existing.copy(
              pairRatio = resolvedRatio.coerceAtLeast(1e-12),
              basePriceUsd = resolvedBaseUsd,
              quotePriceUsd = inferredQuoteUsd
            )
          )
        }

        _uiState.update { cur ->
          val lab = cur.rangeLab
          val updatedLab = if (lab != null && lab.pool.poolAddress == poolAddr) {
            val inferredQuoteUsd = if (trade.priceQuote > 0.0 && trade.priceUsd > 0.0) {
              (trade.priceUsd / trade.priceQuote).takeIf { it.isFinite() && it > 0.0 } ?: lab.pool.quotePriceUsd
            } else {
              lab.pool.quotePriceUsd
            }
            val resolvedRatio = when {
              trade.priceQuote > 0.0 -> trade.priceQuote
              trade.priceUsd > 0.0 && inferredQuoteUsd > 0.0 -> trade.priceUsd / inferredQuoteUsd
              else -> lab.pool.pairRatio
            }
            val updatedCandles = if (lab.candles.isNotEmpty() && resolvedRatio > 0.0 && resolvedRatio.isFinite()) {
              val last = lab.candles.last()
              lab.candles.dropLast(1) + last.copy(
                close = resolvedRatio,
                high = maxOf(last.high, resolvedRatio),
                low = minOf(last.low, resolvedRatio),
                volumeUsd = last.volumeUsd + trade.volumeUsd
              )
            } else lab.candles

            val updatedTrades = if (trade.volumeUsd >= lab.tradeMinVolumeUsd) {
              val dedup = lab.recentTrades.filterNot {
                (trade.txHash.isNotBlank() && it.txHash == trade.txHash) || it.id == trade.id
              }
              (listOf(trade) + dedup).take(25)
            } else lab.recentTrades

            lab.copy(
              pool = lab.pool.copy(
                pairRatio = resolvedRatio.coerceAtLeast(1e-12),
                basePriceUsd = if (trade.priceUsd > 0.0) trade.priceUsd else resolvedRatio * inferredQuoteUsd,
                quotePriceUsd = inferredQuoteUsd
              ),
              candles = updatedCandles,
              recentTrades = updatedTrades,
              isStreamingLive = true
            )
          } else lab

          cur.copy(
            rangeLab = updatedLab,
            lastPoolsUpdatedAtMillis = System.currentTimeMillis()
          )
        }

        if (newRatio > 0.0 && newRatio.isFinite()) {
          checkForegroundRangeBreach(poolAddr, newRatio)
        }
      }

      is CoinGeckoWsEvent.OhlcvTick -> {
        val lab = _uiState.value.rangeLab ?: return
        if (lab.pool.poolAddress != event.poolAddress) return
        val expectedInterval = CoinGeckoWebSocketClient.mapTimeframeToWsInterval(lab.timeframe)
        if (event.interval.isNotBlank() && event.interval != expectedInterval) return
        val quoteUsd = lab.pool.quotePriceUsd.takeIf { it.isFinite() && it > 0.0 } ?: return

        val oRatio = event.openUsd / quoteUsd
        val hRatio = event.highUsd / quoteUsd
        val lRatio = event.lowUsd / quoteUsd
        val cRatio = event.closeUsd / quoteUsd
        if (!oRatio.isFinite() || !hRatio.isFinite() || !lRatio.isFinite() || !cRatio.isFinite() ||
          oRatio <= 0.0 || hRatio <= 0.0 || lRatio <= 0.0 || cRatio <= 0.0
        ) return
        // Safety guard against scale mismatch on inverted quote pairs
        val scaleDrift = cRatio / lab.pool.pairRatio.coerceAtLeast(1e-12)
        if (scaleDrift !in 0.25..4.0) return

        val liveCandle = OhlcvCandle(
          timestampSeconds = event.timestampSeconds,
          open = oRatio,
          high = maxOf(hRatio, oRatio, cRatio),
          low = minOf(lRatio, oRatio, cRatio),
          close = cRatio,
          volumeUsd = event.volumeUsd
        )

        _uiState.update { cur ->
          val activeLab = cur.rangeLab
          if (activeLab == null || activeLab.pool.poolAddress != event.poolAddress) return@update cur
          val existing = activeLab.candles
          val updated = when {
            existing.isEmpty() -> listOf(liveCandle)
            event.timestampSeconds == existing.last().timestampSeconds -> existing.dropLast(1) + liveCandle
            event.timestampSeconds > existing.last().timestampSeconds -> (existing + liveCandle).takeLast(72)
            else -> existing
          }
          cur.copy(rangeLab = activeLab.copy(candles = updated, isStreamingLive = true))
        }
      }

      is CoinGeckoWsEvent.PoolStats -> {
        val snap = event.snapshot
        val total1h = snap.buys1h + snap.sells1h
        val buyPressure = if (total1h > 0) (snap.buys1h * 100) / total1h else null
        val vol5m = snap.buyVol5mUsd + snap.sellVol5mUsd
        val vol1h = snap.buyVol1hUsd + snap.sellVol1hUsd
        val vol24h = snap.buyVol24hUsd + snap.sellVol24hUsd

        _livePoolsMap.update { currentMap ->
          val existing = currentMap[snap.poolAddress] ?: return@update currentMap
          val newVol24h = if (vol24h > 0.0) vol24h else existing.volume24hUsd
          val newDailyFee = LpMathEngine.estimateBalancedDailyFeePer1k(
            volume24hUsd = newVol24h,
            reserveUsd = existing.reserveUsd,
            feeTierBps = existing.feeTierBps
          )
          currentMap + (
            snap.poolAddress to existing.copy(
              volume5mUsd = if (vol5m > 0.0) vol5m else existing.volume5mUsd,
              volume1hUsd = if (vol1h > 0.0) vol1h else existing.volume1hUsd,
              volume24hUsd = newVol24h,
              buysH1 = if (total1h > 0) snap.buys1h else existing.buysH1,
              sellsH1 = if (total1h > 0) snap.sells1h else existing.sellsH1,
              buysH24 = if (snap.buys24h + snap.sells24h > 0) snap.buys24h else existing.buysH24,
              sellsH24 = if (snap.buys24h + snap.sells24h > 0) snap.sells24h else existing.sellsH24,
              buyPressurePct = buyPressure ?: existing.buyPressurePct,
              dailyFeePer1kUsd = newDailyFee
            )
          )
        }

        _uiState.update { cur ->
          val updatedLab = cur.rangeLab?.let { lab ->
            if (lab.pool.poolAddress == snap.poolAddress) {
              lab.copy(liveStats = snap, isStreamingLive = true)
            } else lab
          }
          cur.copy(
            liveStatsByPool = cur.liveStatsByPool + (snap.poolAddress to snap),
            rangeLab = updatedLab
          )
        }
      }
    }
  }

  private fun checkForegroundRangeBreach(poolAddress: String, liveRatio: Double) {
    val now = System.currentTimeMillis()
    val cooldownMs = 10 * 60_000L
    val matchingPositions = _uiState.value.enrichedPositions.filter {
      it.entity.poolAddress == poolAddress && it.entity.alertsEnabled
    }
    for (pos in matchingPositions) {
      val e = pos.entity
      val isFullRangeAmm = DexProtocol.fromDexId(e.dexId).isFullRangeAmm
      val breachedLow = liveRatio < e.minPairRatio
      val breachedHigh = liveRatio > e.maxPairRatio
      if (!breachedLow && !breachedHigh) continue
      val lastTriggered = maxOf(e.lastTriggeredAtMillis, lastLiveBreachAlertMillis[e.id] ?: 0L)
      if (now - lastTriggered < cooldownMs) continue

      lastLiveBreachAlertMillis[e.id] = now
      val direction = if (breachedHigh) "above upper bound" else "below lower bound"
      val alertType = if (breachedHigh) "OUT_OF_RANGE_HIGH" else "OUT_OF_RANGE_LOW"
      val headline = if (isFullRangeAmm) {
        "${e.pairName} crossed price alert"
      } else {
        "${e.pairName} exited range live"
      }
      val detail = if (isFullRangeAmm) {
        "Live trade crossed $direction. Full-range LP stays 50/50 and keeps earning fees."
      } else {
        "Live trade crossed $direction. Tap to rebalance via Jupiter + MWA."
      }
      val event = AlertEventEntity(
        positionId = e.id,
        poolAddress = e.poolAddress,
        pairName = e.pairName,
        dexId = e.dexId,
        baseMint = e.baseMint,
        quoteMint = e.quoteMint,
        severity = "CRITICAL",
        alertType = alertType,
        headline = headline,
        detail = detail
      )
      viewModelScope.launch {
        repository.logAlert(event)
        repository.markPositionTriggered(e.id, now)
        if (LpNotificationManager.hasNotificationPermission(appContext)) {
          LpNotificationManager.postAlertNotification(appContext, event)
        }
        showToast("${e.pairName} crossed $direction (live alert)", isError = true)
      }
    }
  }

  fun selectTab(tab: InRangeTab) {
    _uiState.update { it.copy(selectedTab = tab) }
    if (tab == InRangeTab.ALERTS) {
      viewModelScope.launch { repository.markAllAlertsRead() }
    }
  }

  fun selectDexFilter(protocol: DexProtocol) {
    loadMoreJob?.cancel()
    _uiState.update {
      it.copy(
        selectedDexFilter = protocol,
        discoverPage = 1,
        discoverHasMore = true,
        isLoadingMorePools = false
      )
    }
    val activePreset = _uiState.value.selectedScreenerPreset
    if (activePreset != ScreenerPreset.ALL_LIVE) {
      _uiState.update {
        it.copy(
          screenerPools = emptyList(),
          screenerPage = 1,
          screenerHasMore = true,
          isLoadingScreener = true
        )
      }
      loadScreenerPreset(activePreset, protocol, forceRefresh = false)
      return
    }
    if (protocol != DexProtocol.ALL &&
      _uiState.value.discoverPools.count { it.dexProtocol == protocol } < 25
    ) {
      val proxy = _uiState.value.session.proxyBaseUrl
      viewModelScope.launch {
        _uiState.update { it.copy(isLoadingPools = true) }
        val p1Def = async {
          coinGeckoClient.fetchPoolsForProtocol(protocol, proxy, forceRefresh = false, page = 1)
        }
        val p2Def = async {
          coinGeckoClient.fetchPoolsForProtocol(protocol, proxy, forceRefresh = false, page = 2)
        }
        val p1 = p1Def.await().getOrDefault(emptyList())
        val p2 = p2Def.await().getOrDefault(emptyList())
        val fetched = (p1 + p2).distinctBy { it.poolAddress }
        if (fetched.isNotEmpty()) {
          _livePoolsMap.update { existing -> existing + fetched.associateBy { it.poolAddress } }
          _uiState.update { cur ->
            val merged = LinkedHashMap<String, PoolOpportunity>()
            cur.discoverPools.forEach { merged[it.poolAddress] = it }
            fetched.forEach { merged[it.poolAddress] = it }
            cur.copy(
              isLoadingPools = false,
              discoverPools = merged.values.toList(),
              discoverPage = if (p2.isNotEmpty()) 2 else 1,
              discoverHasMore = p2.size >= 15,
              lastPoolsUpdatedAtMillis = System.currentTimeMillis()
            )
          }
        } else {
          _uiState.update { it.copy(isLoadingPools = false, discoverHasMore = false) }
        }
      }
    }
  }

  fun selectScreenerPreset(preset: ScreenerPreset) {
    loadMoreJob?.cancel()
    _uiState.update {
      it.copy(
        selectedScreenerPreset = preset,
        walletOnlyFilter = if (preset != ScreenerPreset.ALL_LIVE) false else it.walletOnlyFilter,
        screenerPools = emptyList(),
        screenerPage = 1,
        screenerHasMore = true,
        isLoadingScreener = preset != ScreenerPreset.ALL_LIVE,
        isLoadingMorePools = false
      )
    }
    if (preset == ScreenerPreset.ALL_LIVE) {
      screenerJob?.cancel()
      return
    }
    loadScreenerPreset(preset, _uiState.value.selectedDexFilter, forceRefresh = false)
  }

  private fun loadScreenerPreset(
    preset: ScreenerPreset,
    protocol: DexProtocol,
    forceRefresh: Boolean
  ) {
    screenerJob?.cancel()
    val proxy = _uiState.value.session.proxyBaseUrl
    screenerJob = viewModelScope.launch {
      _uiState.update { it.copy(isLoadingScreener = true) }
      val page1Def = async {
        coinGeckoClient.fetchMegafilterPools(
          preset = preset,
          protocol = protocol,
          proxyBaseUrl = proxy,
          page = 1,
          forceRefresh = forceRefresh
        )
      }
      val page2Def = async {
        coinGeckoClient.fetchMegafilterPools(
          preset = preset,
          protocol = protocol,
          proxyBaseUrl = proxy,
          page = 2,
          forceRefresh = forceRefresh
        )
      }
      val res1 = page1Def.await()
      val res2 = page2Def.await()
      val list1 = res1.getOrDefault(emptyList())
      val list2 = res2.getOrDefault(emptyList())
      val merged = LinkedHashMap<String, PoolOpportunity>()
      list1.forEach { merged.putIfAbsent(it.poolAddress, it) }
      list2.forEach { merged.putIfAbsent(it.poolAddress, it) }
      val combined = merged.values.toList()

      if (combined.isNotEmpty()) {
        _livePoolsMap.update { existing -> existing + combined.associateBy { it.poolAddress } }
        _uiState.update { cur ->
          if (cur.selectedScreenerPreset != preset || cur.selectedDexFilter != protocol) cur
          else cur.copy(
            screenerPools = combined,
            screenerPage = if (list2.isNotEmpty()) 2 else 1,
            screenerHasMore = list2.size >= 15,
            isLoadingScreener = false,
            lastPoolsUpdatedAtMillis = System.currentTimeMillis()
          )
        }
      } else {
        // Distinct local fallback only if API failed or returned 0 pools
        val localFiltered = computeLocalScreenerFallback(
          pools = _uiState.value.discoverPools,
          preset = preset,
          protocol = protocol
        )
        _uiState.update { cur ->
          if (cur.selectedScreenerPreset != preset || cur.selectedDexFilter != protocol) cur
          else cur.copy(
            screenerPools = localFiltered,
            screenerPage = 1,
            screenerHasMore = false,
            isLoadingScreener = false
          )
        }
      }
    }
  }

  fun loadMoreDiscoverPools() {
    val snap = _uiState.value
    if (snap.isLoadingMorePools || !snap.canLoadMoreDiscoverPools) return
    val preset = snap.selectedScreenerPreset
    val protocol = snap.selectedDexFilter
    val proxy = snap.session.proxyBaseUrl

    loadMoreJob?.cancel()
    loadMoreJob = viewModelScope.launch {
      _uiState.update { it.copy(isLoadingMorePools = true) }
      if (preset != ScreenerPreset.ALL_LIVE) {
        val nextPage = (snap.screenerPage + 1).coerceAtMost(10)
        val fetched = coinGeckoClient.fetchMegafilterPools(
          preset = preset,
          protocol = protocol,
          proxyBaseUrl = proxy,
          page = nextPage,
          forceRefresh = false
        ).getOrDefault(emptyList())

        if (fetched.isNotEmpty()) {
          _livePoolsMap.update { existing -> existing + fetched.associateBy { it.poolAddress } }
        }
        _uiState.update { cur ->
          if (cur.selectedScreenerPreset != preset || cur.selectedDexFilter != protocol) {
            cur.copy(isLoadingMorePools = false)
          } else {
            val merged = LinkedHashMap<String, PoolOpportunity>()
            cur.screenerPools.forEach { merged[it.poolAddress] = it }
            val before = merged.size
            fetched.forEach { merged.putIfAbsent(it.poolAddress, it) }
            val added = merged.size - before
            cur.copy(
              screenerPools = merged.values.toList(),
              screenerPage = nextPage,
              screenerHasMore = added > 0 && fetched.size >= 10 && nextPage < 10,
              isLoadingMorePools = false
            )
          }
        }
      } else {
        val nextPage = (snap.discoverPage + 1).coerceAtMost(10)
        val fetched = coinGeckoClient.fetchPoolsForProtocol(
          protocol = protocol,
          proxyBaseUrl = proxy,
          forceRefresh = false,
          page = nextPage
        ).getOrDefault(emptyList())

        if (fetched.isNotEmpty()) {
          _livePoolsMap.update { existing -> existing + fetched.associateBy { it.poolAddress } }
        }
        _uiState.update { cur ->
          if (cur.selectedScreenerPreset != ScreenerPreset.ALL_LIVE || cur.selectedDexFilter != protocol) {
            cur.copy(isLoadingMorePools = false)
          } else {
            val merged = LinkedHashMap<String, PoolOpportunity>()
            cur.discoverPools.forEach { merged[it.poolAddress] = it }
            val before = merged.size
            fetched.forEach { merged.putIfAbsent(it.poolAddress, it) }
            val added = merged.size - before
            cur.copy(
              discoverPools = merged.values.toList(),
              discoverPage = nextPage,
              discoverHasMore = added > 0 && nextPage < 10,
              isLoadingMorePools = false
            )
          }
        }
      }
    }
  }

  private fun computeLocalScreenerFallback(
    pools: List<PoolOpportunity>,
    preset: ScreenerPreset,
    protocol: DexProtocol
  ): List<PoolOpportunity> {
    val minTvl = preset.minReserveUsd ?: 0.0
    val filtered = pools.filter { p ->
      (protocol == DexProtocol.ALL || p.dexProtocol == protocol) && p.reserveUsd >= minTvl
    }
    return when (preset) {
      ScreenerPreset.SAFE_YIELD -> filtered
        .filter { it.healthScore >= 60 }
        .ifEmpty { filtered }
        .sortedByDescending { it.volume24hUsd }
      ScreenerPreset.TRENDING_1H -> filtered.sortedByDescending { it.volume1hUsd }
      ScreenerPreset.FRESH_LAUNCHES -> filtered.sortedWith(
        compareByDescending<PoolOpportunity> { it.createdAtMillis ?: 0L }
          .thenByDescending { it.volToTvlRatio }
      )
      ScreenerPreset.MOST_SWAPS -> filtered.sortedByDescending { it.buysH24 + it.sellsH24 }
      ScreenerPreset.ALL_LIVE -> filtered
    }
  }

  fun selectSort(sort: PoolSortOption) {
    loadMoreJob?.cancel()
    _uiState.update {
      it.copy(
        selectedSort = sort,
        selectedScreenerPreset = ScreenerPreset.ALL_LIVE,
        screenerPools = emptyList(),
        isLoadingScreener = false,
        isLoadingMorePools = false
      )
    }
  }

  fun toggleWalletOnlyFilter() {
    val turningOn = !_uiState.value.walletOnlyFilter
    _uiState.update {
      it.copy(
        walletOnlyFilter = turningOn,
        selectedScreenerPreset = if (turningOn) ScreenerPreset.ALL_LIVE else it.selectedScreenerPreset
      )
    }
    if (turningOn && _uiState.value.walletDiscoveredPools.isEmpty()) {
      refreshWalletTokenPools()
    }
  }

  fun updateSearchQuery(query: String) {
    _uiState.update { it.copy(searchQuery = query) }
    searchJob?.cancel()
    val trimmed = query.trim()
    if (trimmed.length < 2) {
      _uiState.update { it.copy(searchResults = emptyList(), isSearchingPools = false) }
      return
    }
    searchJob = viewModelScope.launch {
      delay(350L)
      _uiState.update { it.copy(isSearchingPools = true) }
      val proxy = _uiState.value.session.proxyBaseUrl
      val res = coinGeckoClient.searchSolanaPools(trimmed, proxy).getOrDefault(emptyList())
      if (res.isNotEmpty()) {
        _livePoolsMap.update { existing -> existing + res.associateBy { it.poolAddress } }
      }
      _uiState.update { cur ->
        if (cur.searchQuery.trim() != trimmed) cur
        else cur.copy(searchResults = res, isSearchingPools = false)
      }
    }
  }

  fun updateNotificationPermission(granted: Boolean) {
    _uiState.update { it.copy(hasNotificationPermission = granted) }
  }

  fun clearToast() {
    _uiState.update { it.copy(toastMessage = null, toastIsError = false) }
  }

  fun showToast(message: String, isError: Boolean = false) {
    _uiState.update { it.copy(toastMessage = message, toastIsError = isError) }
  }

  fun dismissNoWalletDialog() {
    _uiState.update { it.copy(showNoWalletDialog = false) }
  }

  fun setPreferencesSheetVisible(visible: Boolean) {
    _uiState.update { it.copy(showPreferencesSheet = visible) }
  }

  fun refreshDiscoverPools(forceRefresh: Boolean = true) {
    loadMoreJob?.cancel()
    val activePreset = _uiState.value.selectedScreenerPreset
    if (activePreset != ScreenerPreset.ALL_LIVE) {
      _uiState.update { it.copy(screenerPage = 1, screenerHasMore = true, isLoadingMorePools = false) }
      loadScreenerPreset(activePreset, _uiState.value.selectedDexFilter, forceRefresh = forceRefresh)
    }
    val proxy = _uiState.value.session.proxyBaseUrl
    viewModelScope.launch {
      _uiState.update {
        it.copy(
          isLoadingPools = true,
          isLoadingMorePools = false,
          discoverPage = 1,
          discoverHasMore = true,
          poolsError = null
        )
      }
      val allResult = coinGeckoClient.fetchPoolsForProtocol(
        protocol = DexProtocol.ALL,
        proxyBaseUrl = proxy,
        forceRefresh = forceRefresh,
        page = 1
      )
      allResult.fold(
        onSuccess = { pools ->
          _livePoolsMap.update { existing ->
            existing + pools.associateBy { it.poolAddress }
          }
          _uiState.update {
            it.copy(
              isLoadingPools = false,
              discoverPools = pools,
              discoverPage = 1,
              discoverHasMore = pools.isNotEmpty(),
              lastPoolsUpdatedAtMillis = System.currentTimeMillis(),
              poolsError = null
            )
          }
          refreshTrackedPositionsQuietly()
        },
        onFailure = { err ->
          _uiState.update {
            it.copy(
              isLoadingPools = false,
              poolsError = err.localizedMessage ?: "Unable to reach CoinGecko pools API"
            )
          }
        }
      )
    }
  }

  private fun refreshTrackedPositionsQuietly() {
    viewModelScope.launch {
      val positions = repository.getAllPositionsOnce()
      if (positions.isEmpty()) return@launch
      val proxy = _uiState.value.session.proxyBaseUrl
      val map = coinGeckoClient.fetchPoolsByAddresses(
        poolAddresses = positions.map { it.poolAddress },
        proxyBaseUrl = proxy,
        forceRefresh = false
      ).getOrNull() ?: return@launch
      _livePoolsMap.update { it + map }
    }
  }

  fun runLiveAlertCheckNow() {
    val proxy = _uiState.value.session.proxyBaseUrl
    viewModelScope.launch {
      _uiState.update { it.copy(isCheckingAlerts = true) }
      val summary = alertEvaluator.evaluateAll(proxyBaseUrl = proxy, ignoreCooldown = true)
      if (summary.updatedPools.isNotEmpty()) {
        _livePoolsMap.update { it + summary.updatedPools }
      }
      runCatching { InRangeWidgetProvider.requestWidgetRefresh(appContext) }
      _uiState.update {
        it.copy(
          isCheckingAlerts = false,
          lastPoolsUpdatedAtMillis = if (summary.updatedPools.isNotEmpty()) System.currentTimeMillis() else it.lastPoolsUpdatedAtMillis
        )
      }
      when {
        summary.errorMessage != null -> showToast(summary.errorMessage, isError = true)
        summary.checkedCount == 0 -> showToast("Track a pool first to arm live range guards.")
        summary.triggeredEvents.isEmpty() ->
          showToast("All ${summary.checkedCount} armed positions are comfortably in range.")
        else ->
          showToast("${summary.triggeredEvents.size} alert(s) triggered and pushed.")
      }
    }
  }

  // ---- Interactive Range Lab Sheet ----

  fun openRangeLab(pool: PoolOpportunity, existingPosition: TrackedPositionEntity? = null) {
    val defaultDeposit = existingPosition?.depositUsd ?: _uiState.value.session.defaultDepositUsd
    val lowerPct = if (existingPosition != null && pool.pairRatio > 0) {
      (((existingPosition.minPairRatio / pool.pairRatio) - 1.0) * 100.0).toFloat().coerceIn(-75f, -2f)
    } else -15f
    val upperPct = if (existingPosition != null && pool.pairRatio > 0) {
      (((existingPosition.maxPairRatio / pool.pairRatio) - 1.0) * 100.0).toFloat().coerceIn(2f, 120f)
    } else 15f

    val cachedStats = _uiState.value.liveStatsByPool[pool.poolAddress]
    _uiState.update {
      it.copy(
        rangeLab = RangeLabState(
          pool = pool,
          editingPositionId = existingPosition?.id,
          isLoadingChart = true,
          isLoadingIntel = true,
          isLoadingTrades = true,
          isLoadingLiquidityEvents = pool.dexProtocol.supportsLiquidityEvents,
          liveStats = cachedStats,
          isStreamingLive = it.wsConnectionState == StreamConnectionState.LIVE,
          lowerPctOffset = lowerPct,
          upperPctOffset = upperPct,
          depositUsd = defaultDeposit,
          maxIlAlertPct = existingPosition?.maxIlAlertPct?.toFloat() ?: 4.0f
        )
      )
    }
    syncWebSocketSubscriptions()
    loadRangeLabData(pool, timeframe = "hour")
  }

  fun openPositionInRangeLab(enriched: EnrichedPosition) {
    val solPrice = _uiState.value.solPriceUsd?.takeIf { it > 0.0 }
    val inferredQuoteUsd = when (enriched.entity.quoteMint) {
      JupiterSwapClient.SOL_MINT -> solPrice ?: 150.0
      else -> 1.0
    }
    val inferredBaseUsd = (enriched.currentRatio * inferredQuoteUsd).coerceAtLeast(1e-9)
    val pool = enriched.livePool ?: PoolOpportunity(
      poolAddress = enriched.entity.poolAddress,
      dexId = enriched.entity.dexId,
      dexProtocol = DexProtocol.fromDexId(enriched.entity.dexId),
      name = enriched.entity.pairName,
      baseSymbol = enriched.entity.baseSymbol,
      quoteSymbol = enriched.entity.quoteSymbol,
      baseMint = enriched.entity.baseMint,
      quoteMint = enriched.entity.quoteMint,
      baseDecimals = enriched.entity.baseDecimals,
      quoteDecimals = enriched.entity.quoteDecimals,
      baseImageUrl = enriched.entity.baseImageUrl,
      quoteImageUrl = enriched.entity.quoteImageUrl,
      basePriceUsd = inferredBaseUsd,
      quotePriceUsd = inferredQuoteUsd,
      pairRatio = enriched.currentRatio,
      reserveUsd = enriched.currentReserveUsd,
      volume5mUsd = 0.0,
      volume1hUsd = 0.0,
      volume6hUsd = 0.0,
      volume24hUsd = enriched.currentVolume24hUsd,
      priceChange1hPct = 0.0,
      priceChange24hPct = 0.0,
      buysH1 = 0,
      sellsH1 = 0,
      buysH24 = 0,
      sellsH24 = 0,
      fdvUsd = null,
      feeTierBps = enriched.entity.feeTierBps,
      volToTvlRatio = if (enriched.currentReserveUsd > 0) enriched.currentVolume24hUsd / enriched.currentReserveUsd else 0.0,
      dailyFeePer1kUsd = LpMathEngine.estimateBalancedDailyFeePer1k(
        enriched.currentVolume24hUsd,
        enriched.currentReserveUsd,
        enriched.entity.feeTierBps
      ),
      buyPressurePct = 50,
      healthScore = 70,
      healthTier = com.example.domain.PoolHealthTier.BALANCED,
      healthVerdict = "Refreshing live pool snapshot..."
    )
    openRangeLab(pool, existingPosition = enriched.entity)
  }

  private fun loadRangeLabData(pool: PoolOpportunity, timeframe: String) {
    val proxy = _uiState.value.session.proxyBaseUrl
    viewModelScope.launch {
      val candlesDef = async {
        coinGeckoClient.fetchPoolOhlcv(pool.poolAddress, timeframe, proxy)
      }
      val intelDef = async {
        coinGeckoClient.fetchTokenAnalystIntel(
          tokenAddress = pool.baseMint,
          poolAddress = pool.poolAddress,
          proxyBaseUrl = proxy
        )
      }
      val tradesDef = async {
        coinGeckoClient.fetchPoolRecentTrades(
          poolAddress = pool.poolAddress,
          minVolumeUsd = 0.0,
          proxyBaseUrl = proxy
        )
      }
      val liqDef = if (pool.dexProtocol.supportsLiquidityEvents) {
        async {
          coinGeckoClient.fetchPoolLiquidityEvents(
            poolAddress = pool.poolAddress,
            protocol = pool.dexProtocol,
            proxyBaseUrl = proxy
          )
        }
      } else null

      val candles = candlesDef.await().getOrDefault(emptyList())
      val intel = intelDef.await()
      val trades = tradesDef.await().getOrDefault(emptyList())
      val liqEvents = liqDef?.await()?.getOrDefault(emptyList()) ?: emptyList()

      _uiState.update { current ->
        val lab = current.rangeLab
        if (lab == null || lab.pool.poolAddress != pool.poolAddress) current
        else {
          // Preserve any live WS trades that arrived while REST trades were loading
          val wsTrades = lab.recentTrades.filter { it.isFromWebSocket }
          val mergedTrades = (wsTrades + trades)
            .distinctBy { if (it.txHash.isNotBlank()) it.txHash else it.id }
            .sortedByDescending { it.timestampMillis }
            .take(25)
          val adjustedHealth = if (intel.isAnalystDataLoaded) {
            PoolHealthScorer.scorePool(
              reserveUsd = lab.pool.reserveUsd,
              volume24hUsd = lab.pool.volume24hUsd,
              buysH1 = lab.pool.buysH1,
              sellsH1 = lab.pool.sellsH1,
              priceChange24hPct = lab.pool.priceChange24hPct,
              analystIntel = intel
            )
          } else null
          val updatedPool = if (adjustedHealth != null) {
            lab.pool.copy(
              healthScore = adjustedHealth.score,
              healthTier = adjustedHealth.tier,
              healthVerdict = adjustedHealth.verdict
            )
          } else lab.pool
          current.copy(
            rangeLab = lab.copy(
              pool = updatedPool,
              candles = candles,
              timeframe = timeframe,
              isLoadingChart = false,
              analystIntel = intel,
              isLoadingIntel = false,
              recentTrades = mergedTrades,
              isLoadingTrades = false,
              liquidityEvents = liqEvents,
              isLoadingLiquidityEvents = false
            )
          )
        }
      }
    }
  }

  fun setRangeLabTradeMinVolume(minVolumeUsd: Double) {
    val lab = _uiState.value.rangeLab ?: return
    val targetPool = lab.pool.poolAddress
    val proxy = _uiState.value.session.proxyBaseUrl
    _uiState.update {
      it.copy(
        rangeLab = lab.copy(
          tradeMinVolumeUsd = minVolumeUsd,
          isLoadingTrades = true
        )
      )
    }
    viewModelScope.launch {
      val trades = coinGeckoClient.fetchPoolRecentTrades(
        poolAddress = targetPool,
        minVolumeUsd = minVolumeUsd,
        proxyBaseUrl = proxy
      ).getOrDefault(emptyList())
      _uiState.update { cur ->
        val activeLab = cur.rangeLab
        if (activeLab == null ||
          activeLab.pool.poolAddress != targetPool ||
          activeLab.tradeMinVolumeUsd != minVolumeUsd
        ) cur
        else cur.copy(
          rangeLab = activeLab.copy(
            recentTrades = trades.take(25),
            isLoadingTrades = false
          )
        )
      }
    }
  }

  fun changeRangeLabTimeframe(timeframe: String) {
    val lab = _uiState.value.rangeLab ?: return
    val targetPool = lab.pool.poolAddress
    _uiState.update { it.copy(rangeLab = lab.copy(timeframe = timeframe, isLoadingChart = true)) }
    syncWebSocketSubscriptions()
    val proxy = _uiState.value.session.proxyBaseUrl
    viewModelScope.launch {
      val candles = coinGeckoClient.fetchPoolOhlcv(targetPool, timeframe, proxy)
        .getOrDefault(emptyList())
      _uiState.update { current ->
        val curLab = current.rangeLab
        if (curLab == null || curLab.pool.poolAddress != targetPool || curLab.timeframe != timeframe) {
          current
        } else {
          current.copy(rangeLab = curLab.copy(candles = candles, isLoadingChart = false))
        }
      }
    }
  }

  fun updateRangeLabBounds(lowerPct: Float, upperPct: Float) {
    _uiState.update { current ->
      val lab = current.rangeLab ?: return@update current
      current.copy(
        rangeLab = lab.copy(
          lowerPctOffset = lowerPct.coerceIn(-75f, -2f),
          upperPctOffset = upperPct.coerceIn(2f, 120f)
        )
      )
    }
  }

  fun updateRangeLabDeposit(depositUsd: Double) {
    _uiState.update { current ->
      val lab = current.rangeLab ?: return@update current
      current.copy(rangeLab = lab.copy(depositUsd = depositUsd.coerceIn(10.0, 500_000.0)))
    }
  }

  fun updateRangeLabShape(shape: DlmmShape) {
    _uiState.update { current ->
      val lab = current.rangeLab ?: return@update current
      current.copy(rangeLab = lab.copy(dlmmShape = shape))
    }
  }

  fun computeRangeLabDepositPlan(lab: RangeLabState): LpDepositPlan {
    val baseBal = walletBalanceForMint(lab.pool.baseMint)
    val quoteBal = walletBalanceForMint(lab.pool.quoteMint)
    return LpMathEngine.calculateDepositPlan(
      pool = lab.pool,
      minRatio = lab.minRatio,
      maxRatio = lab.maxRatio,
      depositUsd = lab.depositUsd,
      dlmmShape = lab.dlmmShape,
      walletBaseBalance = baseBal,
      walletQuoteBalance = quoteBal
    )
  }

  fun openRatioPrepSwapFromLab() {
    val lab = _uiState.value.rangeLab ?: return
    val plan = computeRangeLabDepositPlan(lab)
    openRebalanceSheet(
      poolAddress = lab.pool.poolAddress,
      pairName = lab.pool.name,
      dexId = lab.pool.dexId,
      baseMint = plan.recommendedSwapOutputMint,
      quoteMint = plan.recommendedSwapInputMint,
      baseSymbol = plan.recommendedSwapOutputSymbol,
      quoteSymbol = plan.recommendedSwapInputSymbol,
      baseDecimals = plan.recommendedSwapOutputDecimals,
      quoteDecimals = plan.recommendedSwapInputDecimals,
      initialAmountInput = plan.recommendedSwapAmountUi
    )
  }

  fun closeRangeLab() {
    _uiState.update { it.copy(rangeLab = null) }
    syncWebSocketSubscriptions()
  }

  fun saveRangeLabPosition() {
    val lab = _uiState.value.rangeLab ?: return
    val pool = lab.pool
    viewModelScope.launch {
      val existing = lab.editingPositionId?.let { id ->
        _uiState.value.enrichedPositions.firstOrNull { it.entity.id == id }?.entity
      }
      val entity = TrackedPositionEntity(
        id = lab.editingPositionId ?: 0L,
        poolAddress = pool.poolAddress,
        dexId = pool.dexId,
        dexDisplayName = pool.dexProtocol.displayName,
        pairName = pool.name,
        baseMint = pool.baseMint,
        quoteMint = pool.quoteMint,
        baseSymbol = pool.baseSymbol,
        quoteSymbol = pool.quoteSymbol,
        baseDecimals = pool.baseDecimals,
        quoteDecimals = pool.quoteDecimals,
        baseImageUrl = pool.baseImageUrl,
        quoteImageUrl = pool.quoteImageUrl,
        depositUsd = lab.depositUsd,
        feeTierBps = pool.feeTierBps,
        entryPairRatio = existing?.entryPairRatio ?: pool.pairRatio,
        minPairRatio = lab.minRatio,
        maxPairRatio = lab.maxRatio,
        minLiquidityFloorUsd = (pool.reserveUsd * lab.liquidityFloorMultiplier).coerceAtLeast(10_000.0),
        maxIlAlertPct = lab.maxIlAlertPct.toDouble(),
        alertsEnabled = existing?.alertsEnabled ?: true,
        lastObservedRatio = pool.pairRatio,
        lastObservedReserveUsd = pool.reserveUsd,
        lastObservedVolume24h = pool.volume24hUsd,
        lastCheckedAtMillis = System.currentTimeMillis(),
        createdAtMillis = existing?.createdAtMillis ?: System.currentTimeMillis(),
        lastTriggeredAtMillis = existing?.lastTriggeredAtMillis ?: 0L
      )
      repository.savePosition(entity)
      runCatching { LpAlertWorker.schedule(appContext, _uiState.value.session.pollIntervalMinutes) }
      runCatching { InRangeWidgetProvider.requestWidgetRefresh(appContext) }
      _uiState.update {
        it.copy(
          rangeLab = null,
          selectedTab = InRangeTab.HOME,
          toastMessage = "Range guard armed for ${pool.name}",
          toastIsError = false
        )
      }
    }
  }

  fun togglePositionAlerts(id: Long, enabled: Boolean) {
    viewModelScope.launch {
      repository.setAlertsEnabled(id, enabled)
    }
  }

  fun deletePosition(id: Long) {
    viewModelScope.launch {
      repository.deletePosition(id)
      runCatching { InRangeWidgetProvider.requestWidgetRefresh(appContext) }
      showToast("Position removed from Heartbeat")
    }
  }

  fun clearAlertHistory() {
    viewModelScope.launch {
      repository.clearAlerts()
      showToast("Alert history cleared")
    }
  }

  // ---- Wallet LP Position Auto-Scanner ----

  fun openWalletLpScanner() {
    val connected = _uiState.value.session.publicKeyBase58.orEmpty()
    _uiState.update {
      it.copy(
        walletLpScan = WalletLpScanState(walletInput = connected)
      )
    }
    if (connected.isNotBlank()) {
      scanWalletLpPositions()
    }
  }

  fun closeWalletLpScanner() {
    _uiState.update { it.copy(walletLpScan = null) }
  }

  fun updateScanWalletInput(value: String) {
    _uiState.update { cur ->
      val s = cur.walletLpScan ?: return@update cur
      cur.copy(walletLpScan = s.copy(walletInput = value.trim(), errorMessage = null))
    }
  }

  fun useConnectedWalletForScan() {
    val connected = _uiState.value.session.publicKeyBase58.orEmpty()
    if (connected.isBlank()) return
    updateScanWalletInput(connected)
    scanWalletLpPositions()
  }

  fun scanWalletLpPositions() {
    val scanState = _uiState.value.walletLpScan ?: return
    val targetWallet = scanState.walletInput.trim()
    if (!Base58.isValidSolanaPublicKey(targetWallet)) {
      _uiState.update { cur ->
        cur.copy(walletLpScan = cur.walletLpScan?.copy(errorMessage = "Enter a valid Solana wallet address"))
      }
      return
    }
    val session = _uiState.value.session
    val rpcUrl = session.effectiveRpcUrl
    val proxy = session.proxyBaseUrl

    viewModelScope.launch {
      _uiState.update { cur ->
        cur.copy(
          walletLpScan = cur.walletLpScan?.copy(
            isScanning = true,
            errorMessage = null,
            warnings = emptyList()
          )
        )
      }
      val result = walletLpScanner.scanWallet(
        walletAddress = targetWallet,
        rpcUrl = rpcUrl,
        proxyBaseUrl = proxy
      )
      result.fold(
        onSuccess = { scanRes ->
          _uiState.update { cur ->
            cur.copy(
              walletLpScan = cur.walletLpScan?.copy(
                lastScannedWallet = scanRes.walletAddress,
                isScanning = false,
                hasScanned = true,
                discovered = scanRes.positions,
                warnings = scanRes.warnings,
                errorMessage = null
              )
            )
          }
        },
        onFailure = { err ->
          _uiState.update { cur ->
            cur.copy(
              walletLpScan = cur.walletLpScan?.copy(
                isScanning = false,
                hasScanned = true,
                errorMessage = err.localizedMessage ?: "Failed to scan wallet LP positions"
              )
            )
          }
        }
      )
    }
  }

  fun isDiscoveredPositionTracked(pos: DiscoveredLpPosition): Boolean {
    return findMatchingTrackedEntity(pos, _uiState.value.enrichedPositions.map { it.entity }) != null
  }

  private fun findMatchingTrackedEntity(
    pos: DiscoveredLpPosition,
    existingEntities: List<TrackedPositionEntity>
  ): TrackedPositionEntity? {
    val samePool = existingEntities.filter { it.poolAddress == pos.poolAddress }
    if (samePool.isEmpty()) return null
    val hasMultipleInScan = (_uiState.value.walletLpScan?.discovered?.count { it.poolAddress == pos.poolAddress } ?: 0) > 1
    // When multiple distinct ranges exist in the same pool, match by bounds (within 2%) so we don't overwrite sibling positions.
    val exactBoundsMatch = samePool.firstOrNull { e ->
      val minDiff = kotlin.math.abs(e.minPairRatio - pos.minPairRatio) / pos.minPairRatio.coerceAtLeast(1e-12)
      val maxDiff = kotlin.math.abs(e.maxPairRatio - pos.maxPairRatio) / pos.maxPairRatio.coerceAtLeast(1e-12)
      minDiff <= 0.02 && maxDiff <= 0.02
    }
    return exactBoundsMatch ?: if (!hasMultipleInScan && samePool.size == 1) samePool.first() else null
  }

  fun importDiscoveredPosition(pos: DiscoveredLpPosition) {
    viewModelScope.launch {
      persistDiscoveredPosition(pos)
      runCatching { LpAlertWorker.schedule(appContext, _uiState.value.session.pollIntervalMinutes) }
      runCatching { InRangeWidgetProvider.requestWidgetRefresh(appContext) }
      showToast("Imported ${pos.pairName} (${pos.dexProtocol.shortTag}) into Heartbeat")
    }
  }

  fun importAllDiscoveredPositions() {
    val discovered = _uiState.value.walletLpScan?.discovered.orEmpty()
    val toImport = discovered.filter { !isDiscoveredPositionTracked(it) }
    if (toImport.isEmpty()) return
    viewModelScope.launch {
      val currentDb = repository.getAllPositionsOnce().toMutableList()
      var imported = 0
      for (pos in toImport) {
        val saved = persistDiscoveredPosition(pos, currentDb)
        currentDb.removeAll { it.id == saved.id }
        currentDb.add(saved)
        imported++
      }
      runCatching { LpAlertWorker.schedule(appContext, _uiState.value.session.pollIntervalMinutes) }
      runCatching { InRangeWidgetProvider.requestWidgetRefresh(appContext) }
      _uiState.update {
        it.copy(
          walletLpScan = null,
          selectedTab = InRangeTab.HOME,
          toastMessage = "Imported $imported live LP position${if (imported == 1) "" else "s"} into Heartbeat",
          toastIsError = false
        )
      }
    }
  }

  private suspend fun persistDiscoveredPosition(
    pos: DiscoveredLpPosition,
    existingSnapshot: List<TrackedPositionEntity> = _uiState.value.enrichedPositions.map { it.entity }
  ): TrackedPositionEntity {
    val existing = findMatchingTrackedEntity(pos, existingSnapshot)
    val entity = TrackedPositionEntity(
      id = existing?.id ?: 0L,
      poolAddress = pos.poolAddress,
      dexId = pos.dexId,
      dexDisplayName = pos.dexProtocol.displayName,
      pairName = pos.pairName,
      baseMint = pos.baseMint,
      quoteMint = pos.quoteMint,
      baseSymbol = pos.baseSymbol,
      quoteSymbol = pos.quoteSymbol,
      baseDecimals = pos.baseDecimals,
      quoteDecimals = pos.quoteDecimals,
      baseImageUrl = pos.baseImageUrl,
      quoteImageUrl = pos.quoteImageUrl,
      depositUsd = pos.estimatedDepositUsd,
      feeTierBps = pos.feeTierBps,
      entryPairRatio = existing?.entryPairRatio ?: pos.currentRatio,
      minPairRatio = pos.minPairRatio,
      maxPairRatio = pos.maxPairRatio,
      minLiquidityFloorUsd = (pos.reserveUsd * 0.5).coerceAtLeast(10_000.0),
      maxIlAlertPct = existing?.maxIlAlertPct ?: 4.0,
      alertsEnabled = existing?.alertsEnabled ?: true,
      lastObservedRatio = pos.currentRatio,
      lastObservedReserveUsd = pos.reserveUsd,
      lastObservedVolume24h = pos.volume24hUsd,
      lastCheckedAtMillis = System.currentTimeMillis(),
      createdAtMillis = existing?.createdAtMillis ?: pos.createdAtMillis,
      lastTriggeredAtMillis = existing?.lastTriggeredAtMillis ?: 0L
    )
    val id = repository.savePosition(entity)
    return entity.copy(id = id)
  }

  /**
   * Fires a real Android high-priority push notification with the deep-linked "Rebalance Swap"
   * action button so users can immediately verify lock-screen delivery and one-tap rebalancing.
   */
  fun sendTestPushAlert() {
    if (!LpNotificationManager.hasNotificationPermission(appContext)) {
      showToast("Enable notification permission first to receive push alerts.", isError = true)
      return
    }
    viewModelScope.launch {
      val topPos = _uiState.value.enrichedPositions.firstOrNull()
      val fallbackPool = _uiState.value.topThreeCuratedPicks.firstOrNull()
      val pairName = topPos?.entity?.pairName ?: fallbackPool?.name ?: "SOL / USDC"
      val poolAddress = topPos?.entity?.poolAddress ?: fallbackPool?.poolAddress ?: ""
      val dexId = topPos?.entity?.dexId ?: fallbackPool?.dexId ?: "meteora"
      val baseMint = topPos?.entity?.baseMint ?: fallbackPool?.baseMint ?: JupiterSwapClient.SOL_MINT
      val quoteMint = topPos?.entity?.quoteMint ?: fallbackPool?.quoteMint ?: JupiterSwapClient.USDC_MINT

      val event = AlertEventEntity(
        positionId = topPos?.entity?.id ?: 0L,
        poolAddress = poolAddress,
        pairName = pairName,
        dexId = dexId,
        baseMint = baseMint,
        quoteMint = quoteMint,
        severity = "CRITICAL",
        alertType = "NEAR_EDGE",
        headline = "$pairName approaching range edge",
        detail = "Live CoinGecko ratio is within 4% of your upper bound. Tap Rebalance Swap to adjust via Jupiter + MWA."
      )
      repository.logAlert(event)
      LpNotificationManager.postAlertNotification(appContext, event)
      showToast("Test push alert sent — tap it to jump into Rebalance Swap.")
    }
  }

  /**
   * Handles Android Share-Sheet text (`ACTION_SEND`) from X, Telegram, Discord, or DEX links:
   * extracts any Solana Base58 address or $TICKER and opens it directly in Range Lab or Discover.
   */
  fun handleSharedText(rawText: String) {
    val cleaned = rawText.trim()
    if (cleaned.isBlank()) return
    val base58Match = Regex("""[1-9A-HJ-NP-Za-km-z]{32,44}""").find(cleaned)?.value
    val tickerMatch = Regex("""\$([A-Za-z0-9]{2,10})""").find(cleaned)?.groupValues?.getOrNull(1)
    val query = base58Match ?: tickerMatch ?: cleaned.take(44)

    _uiState.update { it.copy(selectedTab = InRangeTab.DISCOVER) }
    updateSearchQuery(query)

    if (base58Match != null) {
      val proxy = _uiState.value.session.proxyBaseUrl
      viewModelScope.launch {
        showToast("Inspecting shared Solana address via CoinGecko...")
        val exactPool = coinGeckoClient.fetchPoolByAddress(base58Match, proxy).getOrNull()
        if (exactPool != null) {
          _livePoolsMap.update { it + (exactPool.poolAddress to exactPool) }
          openRangeLab(exactPool)
        }
      }
    }
  }

  // ---- Jupiter + MWA Rebalance Sheet ----

  private fun resolveKnownDecimals(mint: String, hint: Int?): Int {
    if (hint != null && hint in 0..18) return hint
    return when (mint) {
      JupiterSwapClient.SOL_MINT -> 9
      JupiterSwapClient.USDC_MINT,
      "Es9vMFrzaCERmJfrF4H2FYD4KCoNkY11McCe8BenwNYB",
      "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN" -> 6
      "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263" -> 5
      "3NZ9JMVBmGAqocybic2c7LQCJScmgsAZ6vQqTDzcqmJh" -> 8
      else -> 6
    }
  }

  private fun walletBalanceForMint(mint: String): Double? {
    val state = _uiState.value
    if (!state.isMwaConnected) return null
    if (mint == JupiterSwapClient.SOL_MINT) return state.solBalance
    val matching = state.walletTokens.filter { it.mintAddress == mint }
    return if (matching.isEmpty()) null else matching.sumOf { it.uiBalance }
  }

  fun openRebalanceSheet(
    poolAddress: String,
    pairName: String,
    dexId: String,
    baseMint: String,
    quoteMint: String,
    baseSymbol: String,
    quoteSymbol: String,
    baseDecimals: Int? = null,
    quoteDecimals: Int? = null,
    initialAmountInput: String? = null
  ) {
    val cachedPool = _uiState.value.livePoolCache[poolAddress]
    val trackedPos = _uiState.value.enrichedPositions
      .firstOrNull { it.entity.poolAddress == poolAddress }
      ?.entity
    val rawInMint = quoteMint.ifBlank { JupiterSwapClient.SOL_MINT }
    val rawOutMint = baseMint.ifBlank { JupiterSwapClient.USDC_MINT }
    val safeInMint = rawInMint
    val safeOutMint = if (rawOutMint == safeInMint) {
      if (safeInMint == JupiterSwapClient.SOL_MINT) JupiterSwapClient.USDC_MINT else JupiterSwapClient.SOL_MINT
    } else rawOutMint

    fun sanitizeSym(raw: String): String =
      raw.trim().split(Regex("\\s+")).firstOrNull().orEmpty()

    val resolvedInSym = when {
      safeInMint == JupiterSwapClient.SOL_MINT -> "SOL"
      safeInMint == JupiterSwapClient.USDC_MINT -> "USDC"
      cachedPool != null && cachedPool.quoteMint == safeInMint -> cachedPool.quoteSymbol
      cachedPool != null && cachedPool.baseMint == safeInMint -> cachedPool.baseSymbol
      trackedPos != null && trackedPos.quoteMint == safeInMint -> trackedPos.quoteSymbol
      trackedPos != null && trackedPos.baseMint == safeInMint -> trackedPos.baseSymbol
      else -> sanitizeSym(quoteSymbol).ifBlank { "SOL" }
    }
    val resolvedOutSym = when {
      safeOutMint == JupiterSwapClient.SOL_MINT -> "SOL"
      safeOutMint == JupiterSwapClient.USDC_MINT -> "USDC"
      cachedPool != null && cachedPool.baseMint == safeOutMint -> cachedPool.baseSymbol
      cachedPool != null && cachedPool.quoteMint == safeOutMint -> cachedPool.quoteSymbol
      trackedPos != null && trackedPos.baseMint == safeOutMint -> trackedPos.baseSymbol
      trackedPos != null && trackedPos.quoteMint == safeOutMint -> trackedPos.quoteSymbol
      else -> sanitizeSym(baseSymbol).ifBlank { "TOKEN" }
    }
    val inDecHint = quoteDecimals
      ?: cachedPool?.let { if (it.quoteMint == safeInMint) it.quoteDecimals else if (it.baseMint == safeInMint) it.baseDecimals else null }
      ?: trackedPos?.let { if (it.quoteMint == safeInMint) it.quoteDecimals else if (it.baseMint == safeInMint) it.baseDecimals else null }
    val outDecHint = baseDecimals
      ?: cachedPool?.let { if (it.baseMint == safeOutMint) it.baseDecimals else if (it.quoteMint == safeOutMint) it.quoteDecimals else null }
      ?: trackedPos?.let { if (it.baseMint == safeOutMint) it.baseDecimals else if (it.quoteMint == safeOutMint) it.quoteDecimals else null }
    val inDecimals = resolveKnownDecimals(safeInMint, inDecHint)
    val outDecimals = resolveKnownDecimals(safeOutMint, outDecHint)
    val inSymbol = resolvedInSym
    val outSymbol = resolvedOutSym
    val defaultAmt = initialAmountInput?.takeIf { it.isNotBlank() } ?: when {
      safeInMint == JupiterSwapClient.SOL_MINT -> "0.25"
      safeInMint == JupiterSwapClient.USDC_MINT -> "50"
      else -> "10"
    }

    _uiState.update {
      it.copy(
        rangeLab = null,
        rebalanceSheet = RebalanceSheetState(
          poolAddress = poolAddress,
          pairName = pairName,
          dexId = dexId,
          inputMint = safeInMint,
          outputMint = safeOutMint,
          inputSymbol = inSymbol,
          outputSymbol = outSymbol,
          inputDecimals = inDecimals,
          outputDecimals = outDecimals,
          inputWalletBalance = walletBalanceForMint(safeInMint),
          amountInput = defaultAmt
        )
      )
    }
    syncWebSocketSubscriptions()

    // Verify exact on-chain mint decimals when neither cache nor hint supplied them
    if (cachedPool == null && (baseDecimals == null || quoteDecimals == null)) {
      val rpcUrl = _uiState.value.session.effectiveRpcUrl
      viewModelScope.launch {
        val fetchedIn = rpcClient.getTokenMintDecimals(safeInMint, rpcUrl)
        val fetchedOut = rpcClient.getTokenMintDecimals(safeOutMint, rpcUrl)
        _uiState.update { cur ->
          val s = cur.rebalanceSheet
          if (s == null || s.inputMint != safeInMint) cur
          else cur.copy(
            rebalanceSheet = s.copy(
              inputDecimals = fetchedIn ?: s.inputDecimals,
              outputDecimals = fetchedOut ?: s.outputDecimals
            )
          )
        }
        fetchJupiterQuote()
      }
    } else {
      fetchJupiterQuote()
    }
  }

  fun closeRebalanceSheet() {
    _uiState.update { it.copy(rebalanceSheet = null) }
  }

  fun flipRebalanceDirection() {
    _uiState.update { current ->
      val sheet = current.rebalanceSheet ?: return@update current
      current.copy(
        rebalanceSheet = sheet.copy(
          inputMint = sheet.outputMint,
          outputMint = sheet.inputMint,
          inputSymbol = sheet.outputSymbol,
          outputSymbol = sheet.inputSymbol,
          inputDecimals = sheet.outputDecimals,
          outputDecimals = sheet.inputDecimals,
          inputWalletBalance = walletBalanceForMint(sheet.outputMint),
          quote = null,
          quoteError = null
        )
      )
    }
    fetchJupiterQuote()
  }

  fun applyWalletBalanceFraction(fraction: Double) {
    val sheet = _uiState.value.rebalanceSheet ?: return
    val bal = sheet.inputWalletBalance ?: return
    if (bal <= 0.0) return
    val usable = if (sheet.inputMint == JupiterSwapClient.SOL_MINT && fraction >= 0.99) {
      (bal - 0.01).coerceAtLeast(0.0)
    } else {
      bal * fraction
    }
    if (usable <= 0.0) return
    val scale = if (usable >= 100.0) 2 else if (usable >= 1.0) 4 else 6
    val formatted = BigDecimal.valueOf(usable)
      .setScale(scale, RoundingMode.DOWN)
      .stripTrailingZeros()
      .toPlainString()
    updateRebalanceAmount(formatted)
    fetchJupiterQuote()
  }

  fun updateRebalanceAmount(value: String) {
    val sanitized = value.filter { it.isDigit() || it == '.' }
    if (sanitized.count { it == '.' } > 1) return
    quoteJob?.cancel()
    _uiState.update { current ->
      val sheet = current.rebalanceSheet ?: return@update current
      // Immediately clear stale quote whenever amount changes so the user can never sign an outdated quote.
      current.copy(
        rebalanceSheet = sheet.copy(
          amountInput = sanitized,
          quote = null,
          quoteError = null,
          isQuoting = false
        )
      )
    }
    if (sanitized.isNotBlank() && sanitized != ".") {
      quoteJob = viewModelScope.launch {
        delay(450L)
        fetchJupiterQuote()
      }
    }
  }

  fun updateRebalanceSlippage(bps: Int) {
    _uiState.update { current ->
      val sheet = current.rebalanceSheet ?: return@update current
      current.copy(rebalanceSheet = sheet.copy(slippageBps = bps, quote = null))
    }
    fetchJupiterQuote()
  }

  fun fetchJupiterQuote() {
    quoteJob?.cancel()
    val sheet = _uiState.value.rebalanceSheet ?: return
    val requestedInput = sheet.amountInput
    val requestedInMint = sheet.inputMint
    val requestedOutMint = sheet.outputMint
    val requestedSlippage = sheet.slippageBps
    val parsedDecimal = runCatching { BigDecimal(requestedInput.trim()) }.getOrNull()
    if (parsedDecimal == null || parsedDecimal <= BigDecimal.ZERO) {
      _uiState.update { cur ->
        cur.copy(rebalanceSheet = cur.rebalanceSheet?.copy(quote = null, isQuoting = false, quoteError = "Enter an amount greater than 0."))
      }
      return
    }
    val scaledAtomic = runCatching {
      parsedDecimal.multiply(BigDecimal.TEN.pow(sheet.inputDecimals.coerceIn(0, 18)))
        .setScale(0, RoundingMode.DOWN)
    }.getOrNull()
    val amountAtomic = runCatching { scaledAtomic?.longValueExact() }.getOrNull()

    if (scaledAtomic != null && scaledAtomic > BigDecimal.ZERO && amountAtomic == null) {
      _uiState.update { cur ->
        cur.copy(rebalanceSheet = cur.rebalanceSheet?.copy(quote = null, isQuoting = false, quoteError = "Amount is too large for a single swap."))
      }
      return
    }
    if (amountAtomic == null || amountAtomic <= 0L) {
      _uiState.update { cur ->
        cur.copy(rebalanceSheet = cur.rebalanceSheet?.copy(quote = null, isQuoting = false, quoteError = "Amount is too small for this token's decimals."))
      }
      return
    }

    quoteJob = viewModelScope.launch {
      _uiState.update { cur ->
        cur.copy(rebalanceSheet = cur.rebalanceSheet?.copy(isQuoting = true, quoteError = null))
      }
      val result = jupiterClient.getQuote(
        inputMint = requestedInMint,
        outputMint = requestedOutMint,
        amountAtomic = amountAtomic,
        slippageBps = requestedSlippage
      )
      result.fold(
        onSuccess = { quote ->
          _uiState.update { cur ->
            val active = cur.rebalanceSheet
            if (active == null ||
              active.amountInput != requestedInput ||
              active.inputMint != requestedInMint ||
              active.outputMint != requestedOutMint ||
              active.slippageBps != requestedSlippage
            ) {
              cur
            } else {
              cur.copy(rebalanceSheet = active.copy(isQuoting = false, quote = quote, quoteError = null))
            }
          }
        },
        onFailure = { err ->
          _uiState.update { cur ->
            val active = cur.rebalanceSheet
            if (active == null ||
              active.amountInput != requestedInput ||
              active.inputMint != requestedInMint ||
              active.outputMint != requestedOutMint ||
              active.slippageBps != requestedSlippage
            ) {
              cur
            } else {
              cur.copy(
                rebalanceSheet = active.copy(
                  isQuoting = false,
                  quote = null,
                  quoteError = err.message ?: "No Jupiter route found for this pair."
                )
              )
            }
          }
        }
      )
    }
  }

  fun executeJupiterRebalanceSwap(sender: ActivityResultSender) {
    val sheet = _uiState.value.rebalanceSheet ?: return
    val session = _uiState.value.session
    if (session.cluster != SolanaCluster.MAINNET) {
      showToast("Jupiter swaps execute on Solana Mainnet. Switch network to Mainnet first.", isError = true)
      return
    }
    val quote = sheet.quote ?: run {
      showToast("Fetch a live Jupiter quote first", isError = true)
      return
    }

    viewModelScope.launch {
      _uiState.update { it.copy(isBusyMwa = true, busyMwaLabel = "Preparing Jupiter swap in wallet...") }
      val result = mwaManager.signAndSendTransaction(
        sender = sender,
        cluster = session.cluster,
        cachedAuthToken = session.authToken
      ) { authorizedPubkey ->
        jupiterClient.buildSwapTransactionBytes(quote, authorizedPubkey).getOrThrow()
      }

      when (result) {
        is MwaResult.Success -> {
          val tx = result.data
          sessionStore.saveMwaConnection(
            publicKeyBase58 = tx.account.publicKeyBase58,
            accountLabel = tx.account.accountLabel,
            authToken = tx.account.authToken,
            walletUriBase = tx.account.walletUriBase
          )
          _uiState.update { cur ->
            cur.copy(
              isBusyMwa = false,
              busyMwaLabel = null,
              rebalanceSheet = cur.rebalanceSheet?.copy(
                lastTxSignature = tx.signatureBase58,
                txConfirmationStatus = "Confirming on Solana..."
              ),
              toastMessage = "Swap submitted: ${Base58.shortenAddress(tx.signatureBase58)}",
              toastIsError = false
            )
          }
          pollSwapConfirmation(tx.signatureBase58, session.effectiveRpcUrl)
          refreshWalletBalances()
        }

        is MwaResult.NoWalletFound -> {
          _uiState.update {
            it.copy(isBusyMwa = false, busyMwaLabel = null, showNoWalletDialog = true)
          }
        }

        is MwaResult.Failure -> {
          _uiState.update {
            it.copy(
              isBusyMwa = false,
              busyMwaLabel = null,
              toastMessage = result.message,
              toastIsError = true
            )
          }
        }
      }
    }
  }

  // ---- MWA Wallet & Balances ----

  fun connectWallet(sender: ActivityResultSender) {
    val session = _uiState.value.session
    viewModelScope.launch {
      _uiState.update { it.copy(isBusyMwa = true, busyMwaLabel = "Connecting Solana wallet...") }
      when (val res = mwaManager.connect(sender, session.cluster, session.authToken)) {
        is MwaResult.Success -> {
          val acct = res.data
          sessionStore.saveMwaConnection(
            publicKeyBase58 = acct.publicKeyBase58,
            accountLabel = acct.accountLabel,
            authToken = acct.authToken,
            walletUriBase = acct.walletUriBase
          )
          _uiState.update {
            it.copy(
              isBusyMwa = false,
              busyMwaLabel = null,
              toastMessage = "Connected ${acct.accountLabel ?: Base58.shortenAddress(acct.publicKeyBase58)}",
              toastIsError = false
            )
          }
          refreshWalletBalances()
        }

        is MwaResult.NoWalletFound -> {
          _uiState.update {
            it.copy(isBusyMwa = false, busyMwaLabel = null, showNoWalletDialog = true)
          }
        }

        is MwaResult.Failure -> {
          _uiState.update {
            it.copy(isBusyMwa = false, busyMwaLabel = null, toastMessage = res.message, toastIsError = true)
          }
        }
      }
    }
  }

  fun signInWithSolana(sender: ActivityResultSender) {
    val session = _uiState.value.session
    viewModelScope.launch {
      _uiState.update { it.copy(isBusyMwa = true, busyMwaLabel = "Verifying Sign In With Solana...") }
      when (val res = mwaManager.signInWithSolana(sender, session.cluster)) {
        is MwaResult.Success -> {
          val acct = res.data
          sessionStore.saveMwaConnection(
            publicKeyBase58 = acct.publicKeyBase58,
            accountLabel = acct.accountLabel,
            authToken = acct.authToken,
            walletUriBase = acct.walletUriBase
          )
          _uiState.update {
            it.copy(
              isBusyMwa = false,
              busyMwaLabel = null,
              toastMessage = "Signed in as ${Base58.shortenAddress(acct.publicKeyBase58)}",
              toastIsError = false
            )
          }
          refreshWalletBalances()
        }

        is MwaResult.NoWalletFound -> {
          _uiState.update { it.copy(isBusyMwa = false, busyMwaLabel = null, showNoWalletDialog = true) }
        }

        is MwaResult.Failure -> {
          _uiState.update {
            it.copy(isBusyMwa = false, busyMwaLabel = null, toastMessage = res.message, toastIsError = true)
          }
        }
      }
    }
  }

  fun disconnectWallet(sender: ActivityResultSender) {
    val session = _uiState.value.session
    viewModelScope.launch {
      if (session.authToken != null) {
        mwaManager.disconnect(sender, session.cluster, session.authToken)
      }
      sessionStore.clearConnection()
      _uiState.update {
        it.copy(
          solBalance = null,
          walletTokens = emptyList(),
          walletDiscoveredPools = emptyList(),
          walletOnlyFilter = false,
          toastMessage = "Wallet disconnected",
          toastIsError = false
        )
      }
    }
  }

  fun refreshWalletBalances() {
    val session = _uiState.value.session
    val address = session.publicKeyBase58 ?: return
    val rpcUrl = session.effectiveRpcUrl
    val proxy = session.proxyBaseUrl

    viewModelScope.launch {
      val solDef = async { rpcClient.getBalance(address, rpcUrl) }
      val splDef = async { rpcClient.getTokenAccountsByOwner(address, rpcUrl) }

      val lamports = solDef.await().getOrNull()
      val splHoldings = splDef.await().getOrDefault(emptyList())

      val mintsToPrice = buildList {
        add(JupiterSwapClient.SOL_MINT)
        splHoldings.forEach { add(it.mintAddress) }
      }
      val pricesMap = coinGeckoClient.fetchSimpleTokenPricesUsd(mintsToPrice, proxy)
        .getOrDefault(emptyMap())

      val solPrice = pricesMap[JupiterSwapClient.SOL_MINT]
      val aggregatedByMint = LinkedHashMap<String, Pair<String, Double>>()
      splHoldings.forEach { h ->
        val uiAmt = h.uiAmountString.toDoubleOrNull() ?: return@forEach
        if (uiAmt <= 0.0 || h.mintAddress.isBlank()) return@forEach
        val prev = aggregatedByMint[h.mintAddress]
        aggregatedByMint[h.mintAddress] = (prev?.first ?: h.symbolHint) to ((prev?.second ?: 0.0) + uiAmt)
      }
      val pricedTokens = aggregatedByMint.map { (mint, symAndAmt) ->
        val (symbol, totalAmt) = symAndAmt
        val p = pricesMap[mint]
        PricedWalletToken(
          mintAddress = mint,
          symbol = symbol,
          uiBalance = totalAmt,
          priceUsd = p,
          valueUsd = p?.let { it * totalAmt }
        )
      }.sortedByDescending { it.valueUsd ?: 0.0 }

      val newSolBal = lamports?.let { l -> l.toDouble() / SolanaUnits.LAMPORTS_PER_SOL }
      _uiState.update { cur ->
        val updatedSheet = cur.rebalanceSheet?.let { s ->
          val bal = if (!cur.isMwaConnected) null
          else if (s.inputMint == JupiterSwapClient.SOL_MINT) newSolBal
          else pricedTokens.firstOrNull { it.mintAddress == s.inputMint }?.uiBalance
          s.copy(inputWalletBalance = bal)
        }
        cur.copy(
          solBalance = newSolBal,
          solPriceUsd = solPrice,
          walletTokens = pricedTokens,
          rebalanceSheet = updatedSheet
        )
      }
      refreshWalletTokenPools()
    }
  }

  fun refreshWalletTokenPools() {
    val state = _uiState.value
    if (!state.isMwaConnected) return
    val mints = buildList {
      state.walletTokens
        .sortedByDescending { it.valueUsd ?: 0.0 }
        .forEach { if (it.uiBalance > 0.0) add(it.mintAddress) }
      if ((state.solBalance ?: 0.0) >= 0.05) {
        add(JupiterSwapClient.SOL_MINT)
      }
    }.distinct()
    if (mints.isEmpty()) return
    val proxy = state.session.proxyBaseUrl
    viewModelScope.launch {
      _uiState.update { it.copy(isLoadingWalletPools = true) }
      val pools = coinGeckoClient.fetchPoolsForWalletTokens(mints, proxy).getOrDefault(emptyList())
      if (pools.isNotEmpty()) {
        _livePoolsMap.update { existing -> existing + pools.associateBy { it.poolAddress } }
      }
      _uiState.update { cur ->
        cur.copy(
          walletDiscoveredPools = pools,
          isLoadingWalletPools = false
        )
      }
    }
  }

  // ---- Preferences & Proxy Diagnostics ----

  fun saveProxyBaseUrl(url: String) {
    val cleaned = url.trim().trimEnd('/')
    if (cleaned.isNotEmpty()) {
      val parsed = cleaned.toHttpUrlOrNull()
      if (parsed == null || (parsed.scheme != "https" && parsed.scheme != "http")) {
        showToast("Enter a valid https:// proxy URL", isError = true)
        return
      }
    }
    viewModelScope.launch {
      sessionStore.setProxyBaseUrl(cleaned)
      showToast(if (cleaned.isEmpty()) "Using default CoinGecko transport" else "Backend proxy URL saved")
    }
  }

  fun savePollInterval(minutes: Int) {
    viewModelScope.launch {
      sessionStore.setPollIntervalMinutes(minutes)
      LpAlertWorker.schedule(appContext, minutes)
      showToast("Background alert sweep set to every ${minutes}m")
    }
  }

  fun saveDefaultDepositUsd(depositUsd: Double) {
    viewModelScope.launch {
      sessionStore.setDefaultDepositUsd(depositUsd)
    }
  }

  private fun pollSwapConfirmation(signature: String, rpcUrl: String) {
    viewModelScope.launch {
      repeat(6) {
        delay(2500L)
        val status = rpcClient.getSignatureStatus(signature, rpcUrl).getOrNull()
        if (status != null) {
          val label = when (status.lowercase()) {
            "finalized" -> "Finalized on Solana ✓"
            "confirmed" -> "Confirmed on Solana ✓"
            "failed" -> "Failed on-chain"
            else -> "Processed on Solana..."
          }
          _uiState.update { cur ->
            val s = cur.rebalanceSheet
            if (s == null || s.lastTxSignature != signature) cur
            else cur.copy(rebalanceSheet = s.copy(txConfirmationStatus = label))
          }
          if (status.equals("confirmed", true) || status.equals("finalized", true) || status.equals("failed", true)) {
            refreshWalletBalances()
            return@launch
          }
        }
      }
    }
  }

  fun saveCluster(cluster: SolanaCluster) {
    viewModelScope.launch {
      sessionStore.setCluster(cluster)
      _uiState.update {
        it.copy(
          solBalance = null,
          walletTokens = emptyList(),
          walletDiscoveredPools = emptyList(),
          rebalanceSheet = it.rebalanceSheet?.copy(inputWalletBalance = null)
        )
      }
      showToast("Switched Solana network to ${cluster.displayName}")
    }
  }

  fun runCoinGeckoDiagnostic() {
    val proxy = _uiState.value.session.proxyBaseUrl
    viewModelScope.launch {
      _uiState.update { it.copy(isRunningDiagnostic = true, diagnosticResult = null) }
      val diag = coinGeckoClient.runDiagnosticPing(proxy)
      _uiState.update { it.copy(isRunningDiagnostic = false, diagnosticResult = diag) }
    }
  }
}
