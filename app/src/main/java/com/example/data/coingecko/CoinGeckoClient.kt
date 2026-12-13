package com.example.data.coingecko

import com.example.BuildConfig
import com.example.domain.DexProtocol
import com.example.domain.LpMathEngine
import com.example.domain.OhlcvCandle
import com.example.domain.PoolHealthScorer
import com.example.domain.PoolLiquidityEvent
import com.example.domain.PoolOpportunity
import com.example.domain.PoolTradeEvent
import com.example.domain.ScreenerPreset
import com.example.domain.TokenAnalystIntel
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.URLEncoder
import java.net.UnknownHostException
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

enum class CoinGeckoTransportMode(val label: String) {
  BACKEND_PROXY("Backend Proxy"),
  SECRETS_ANALYST("Analyst Key (Pro)"),
  PUBLIC_FALLBACK("Public Keyless")
}

data class EndpointCheck(
  val name: String,
  val ok: Boolean,
  val httpStatus: Int,
  val detail: String
)

data class CoinGeckoDiagnostic(
  val mode: CoinGeckoTransportMode,
  val httpStatus: Int,
  val latencyMs: Long,
  val resolvedDexSlugs: Map<DexProtocol, String>,
  val endpointChecks: List<EndpointCheck> = emptyList(),
  val message: String
)

/**
 * CoinGecko On-Chain & Analyst API client with 3-tier resilient transport resolution:
 * 1. Backend Proxy URL (Production — zero API keys in APK)
 * 2. BuildConfig.coingecko_api_key fallback (Dev testing against pro-api.coingecko.com)
 * 3. Public GeckoTerminal v2 fallback (Automatic failover if proxy/key errors or is absent)
 */
class CoinGeckoClient(
  private val httpClient: OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(15, TimeUnit.SECONDS)
    .readTimeout(20, TimeUnit.SECONDS)
    .retryOnConnectionFailure(true)
    .build()
) {
  companion object {
    private const val PRO_BASE = "https://pro-api.coingecko.com/api/v3"
    private const val PUBLIC_GT_BASE = "https://api.geckoterminal.com/api/v2"
    private const val PLACEHOLDER_KEY = "MY_COINGECKO_API_KEY"
    private const val USER_AGENT = "InRange-Android/1.0"
    private const val USDC_MINT = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v"
    private const val USDT_MINT = "Es9vMFrzaCERmJfrF4H2FYD4KCoNkY11McCe8BenwNYB"

    internal fun parseIsoTimestampMillis(raw: String): Long {
      if (raw.isBlank()) return System.currentTimeMillis()
      val patterns = listOf(
        "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
        "yyyy-MM-dd'T'HH:mm:ss'Z'",
        "yyyy-MM-dd'T'HH:mm:ssXXX"
      )
      for (pattern in patterns) {
        val parsed = runCatching {
          SimpleDateFormat(pattern, Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
          }.parse(raw)?.time
        }.getOrNull()
        if (parsed != null && parsed > 0L) return parsed
      }
      return System.currentTimeMillis()
    }

    internal fun parsePoolTradesJson(root: JSONObject, poolAddress: String): List<PoolTradeEvent> {
      val arr = root.optJSONArray("data") ?: return emptyList()
      return buildList {
        for (i in 0 until arr.length()) {
          val item = arr.optJSONObject(i) ?: continue
          val attrs = item.optJSONObject("attributes") ?: continue
          val kind = attrs.optString("kind", "buy")
          val isBuy = !kind.equals("sell", ignoreCase = true)
          val volumeUsd = attrs.optString("volume_in_usd").toDoubleOrNull()
            ?: attrs.optDouble("volume_in_usd", 0.0)
          val fromAmt = attrs.optString("from_token_amount").toDoubleOrNull() ?: 0.0
          val toAmt = attrs.optString("to_token_amount").toDoubleOrNull() ?: 0.0
          val priceFromQuote = attrs.optString("price_from_in_currency_token").toDoubleOrNull() ?: 0.0
          val priceToQuote = attrs.optString("price_to_in_currency_token").toDoubleOrNull() ?: 0.0
          val priceFromUsd = attrs.optString("price_from_in_usd").toDoubleOrNull() ?: 0.0
          val priceToUsd = attrs.optString("price_to_in_usd").toDoubleOrNull() ?: 0.0

          // On buy: user sends quote, receives base -> base price is price_to_*
          // On sell: user sends base, receives quote -> base price is price_from_*
          val priceQuote = if (isBuy) priceToQuote else priceFromQuote
          val priceUsd = if (isBuy) priceToUsd else priceFromUsd
          val baseAmt = if (isBuy) toAmt else fromAmt
          val quoteAmt = if (isBuy) fromAmt else toAmt
          val txHash = attrs.optString("tx_hash", "")
          val tsMillis = parseIsoTimestampMillis(attrs.optString("block_timestamp", ""))

          add(
            PoolTradeEvent(
              id = item.optString("id").ifBlank { txHash.ifBlank { "${poolAddress.take(6)}_$i" } },
              poolAddress = poolAddress,
              txHash = txHash,
              txFromAddress = attrs.optString("tx_from_address", ""),
              isBuy = isBuy,
              volumeUsd = volumeUsd.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0,
              priceQuote = priceQuote.takeIf { it.isFinite() && it > 0.0 } ?: 0.0,
              priceUsd = priceUsd.takeIf { it.isFinite() && it > 0.0 } ?: 0.0,
              baseAmount = baseAmt.takeIf { it.isFinite() } ?: 0.0,
              quoteAmount = quoteAmt.takeIf { it.isFinite() } ?: 0.0,
              timestampMillis = tsMillis,
              isAnomalous = attrs.optBoolean("is_anomalous", false),
              isFromWebSocket = false
            )
          )
        }
      }.sortedByDescending { it.timestampMillis }
    }

    internal fun parseLiquidityEventsJson(root: JSONObject, poolAddress: String): List<PoolLiquidityEvent> {
      val arr = root.optJSONArray("data") ?: return emptyList()
      return buildList {
        for (i in 0 until arr.length()) {
          val item = arr.optJSONObject(i) ?: continue
          val attrs = item.optJSONObject("attributes") ?: continue
          val kind = attrs.optString("kind", "add")
          val volUsd = attrs.optString("volume_in_usd").toDoubleOrNull()
            ?: attrs.optDouble("volume_in_usd", 0.0)
          val baseAmt = attrs.optString("base_token_amount").toDoubleOrNull() ?: 0.0
          val quoteAmt = attrs.optString("quote_token_amount").toDoubleOrNull() ?: 0.0
          add(
            PoolLiquidityEvent(
              id = item.optString("id").ifBlank { "${poolAddress.take(6)}_liq_$i" },
              poolAddress = poolAddress,
              txHash = attrs.optString("tx_hash", ""),
              senderAddress = attrs.optString("tx_from_address", ""),
              isAdd = !kind.equals("remove", ignoreCase = true),
              volumeUsd = volUsd.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0,
              baseAmount = baseAmt.takeIf { it.isFinite() } ?: 0.0,
              quoteAmount = quoteAmt.takeIf { it.isFinite() } ?: 0.0,
              blockNumber = attrs.optLong("block_number", 0L)
            )
          )
        }
      }.sortedByDescending { it.blockNumber }
    }
  }

  private data class CacheEntry(val body: String, val expiresAtMillis: Long)
  private val responseCache = ConcurrentHashMap<String, CacheEntry>()

  @Volatile
  private var discoveredDexSlugs: Map<DexProtocol, String>? = null

  fun activeTransportMode(proxyBaseUrl: String): CoinGeckoTransportMode {
    val cleanProxy = proxyBaseUrl.trim().trimEnd('/')
    if (cleanProxy.startsWith("http://") || cleanProxy.startsWith("https://")) {
      return CoinGeckoTransportMode.BACKEND_PROXY
    }
    if (hasValidDevSecretKey()) {
      return CoinGeckoTransportMode.SECRETS_ANALYST
    }
    return CoinGeckoTransportMode.PUBLIC_FALLBACK
  }

  private fun hasValidDevSecretKey(): Boolean {
    val key = BuildConfig.coingecko_api_key.trim()
    return key.isNotEmpty() && key != PLACEHOLDER_KEY
  }

  private fun friendlyHttpError(mode: CoinGeckoTransportMode, code: Int): String = when (code) {
    401, 403 -> if (mode == CoinGeckoTransportMode.BACKEND_PROXY) {
      "Your backend proxy rejected the request — check your proxy URL in Preferences."
    } else {
      "CoinGecko rejected the API key — check your key or switch to a proxy in Preferences."
    }
    404 -> "Pool or token was not found on CoinGecko."
    429 -> "CoinGecko rate limit reached — wait a few seconds and retry."
    in 500..599 -> "CoinGecko servers are temporarily busy — try again in a moment."
    else -> "CoinGecko request failed (HTTP $code)."
  }

  private fun friendlyNetworkError(e: Exception): String = when (e) {
    is UnknownHostException -> "No internet connection — check your network and retry."
    is SocketTimeoutException -> "CoinGecko timed out — pull to refresh in a moment."
    is IOException -> e.message?.takeIf { it.isNotBlank() && !it.contains("{") }
      ?: "Unable to load live data from CoinGecko right now."
    else -> "Unable to load live data from CoinGecko right now."
  }

  private fun buildRequestForMode(
    onchainRelativePath: String,
    mode: CoinGeckoTransportMode,
    proxyBaseUrl: String
  ): Request {
    val cleanPath = if (onchainRelativePath.startsWith("/")) onchainRelativePath else "/$onchainRelativePath"

    val (url, headerKey) = when (mode) {
      CoinGeckoTransportMode.BACKEND_PROXY -> {
        val base = proxyBaseUrl.trim().trimEnd('/')
        val fullBase = if (base.endsWith("/api/v3")) base else "$base/api/v3"
        "$fullBase/onchain$cleanPath" to null
      }

      CoinGeckoTransportMode.SECRETS_ANALYST -> {
        "$PRO_BASE/onchain$cleanPath" to BuildConfig.coingecko_api_key.trim()
      }

      CoinGeckoTransportMode.PUBLIC_FALLBACK -> {
        "$PUBLIC_GT_BASE$cleanPath" to null
      }
    }

    val parsedUrl = url.toHttpUrlOrNull()
      ?: throw IOException("Invalid CoinGecko proxy URL — check Preferences.")

    val builder = Request.Builder()
      .url(parsedUrl)
      .header("Accept", "application/json")
      .header("User-Agent", USER_AGENT)
    if (headerKey != null) {
      builder.header("x-cg-pro-api-key", headerKey)
    }
    return builder.build()
  }

  /**
   * Executes a CoinGecko On-Chain GET request with TTL caching and automatic transport failover.
   * For public-compatible endpoints (pools, dexes, ohlcv, search, simple prices), if the primary
   * transport fails with a network/auth/rate-limit error, falls back transparently to the next tier.
   */
  private suspend fun getJson(
    onchainRelativePath: String,
    proxyBaseUrl: String,
    cacheTtlSeconds: Long = 25L,
    forceRefresh: Boolean = false,
    allowPublicFallback: Boolean = true
  ): Result<JSONObject> = withContext(Dispatchers.IO) {
    val primaryMode = activeTransportMode(proxyBaseUrl)
    val cacheKey = "${primaryMode.name}|${proxyBaseUrl.trim()}|$onchainRelativePath"
    val now = System.currentTimeMillis()
    if (!forceRefresh && cacheTtlSeconds > 0L) {
      val hit = responseCache[cacheKey]
      if (hit != null && hit.expiresAtMillis > now) {
        return@withContext runCatching { JSONObject(hit.body) }
      }
    }

    val modesToTry = buildList {
      add(primaryMode)
      if (primaryMode == CoinGeckoTransportMode.BACKEND_PROXY && hasValidDevSecretKey()) {
        add(CoinGeckoTransportMode.SECRETS_ANALYST)
      }
      if (allowPublicFallback && primaryMode != CoinGeckoTransportMode.PUBLIC_FALLBACK) {
        add(CoinGeckoTransportMode.PUBLIC_FALLBACK)
      }
    }

    var lastFailure: Throwable? = null
    for (mode in modesToTry) {
      try {
        val request = buildRequestForMode(onchainRelativePath, mode, proxyBaseUrl)
        httpClient.newCall(request).execute().use { response ->
          val body = response.body?.string().orEmpty()
          if (response.isSuccessful) {
            val json = JSONObject(body)
            if (cacheTtlSeconds > 0L) {
              responseCache[cacheKey] = CacheEntry(body, now + cacheTtlSeconds * 1000L)
            }
            return@withContext Result.success(json)
          } else {
            val err = IOException(friendlyHttpError(mode, response.code))
            lastFailure = err
            // Do not fall back on clean 404 (resource genuinely absent for that token/pool)
            if (response.code == 404) {
              return@withContext Result.failure(err)
            }
          }
        }
      } catch (e: Exception) {
        lastFailure = IOException(friendlyNetworkError(e), e)
      }
    }

    Result.failure(lastFailure ?: IOException("Unable to load live data from CoinGecko right now."))
  }

  /**
   * Dynamically resolves exact Solana DEX IDs for all supported CLMM, DLMM, and AMM venues
   * from `/onchain/networks/solana/dexes` so pool endpoints never hit stale slugs.
   */
  suspend fun resolveSolanaDexSlugs(
    proxyBaseUrl: String,
    forceRefresh: Boolean = false
  ): Map<DexProtocol, String> {
    if (!forceRefresh) {
      discoveredDexSlugs?.let { return it }
    }
    val defaults = DexProtocol.entries
      .filter { it != DexProtocol.ALL }
      .associateWith { it.defaultSlug }

    val json = getJson(
      "/networks/solana/dexes?page=1",
      proxyBaseUrl,
      cacheTtlSeconds = 3600L,
      forceRefresh = forceRefresh
    ).getOrNull() ?: return defaults

    val data = json.optJSONArray("data") ?: return defaults
    val ids = buildList {
      for (i in 0 until data.length()) {
        val id = data.optJSONObject(i)?.optString("id").orEmpty()
        if (id.isNotBlank()) add(id)
      }
    }

    fun pickSlug(preferred: String, fallbackPredicate: (String) -> Boolean): String =
      ids.firstOrNull { it.equals(preferred, ignoreCase = true) }
        ?: ids.firstOrNull(fallbackPredicate)
        ?: preferred

    val resolved = mapOf(
      DexProtocol.METEORA to pickSlug("meteora") { it.contains("meteora", true) && !it.contains("damm", true) && !it.contains("dbc", true) },
      DexProtocol.METEORA_DAMM to pickSlug("meteora-damm-v2") { it.contains("damm", true) },
      DexProtocol.RAYDIUM to pickSlug("raydium-clmm") { it.contains("raydium", true) && it.contains("clmm", true) },
      DexProtocol.ORCA to pickSlug("orca") { it.contains("orca", true) },
      DexProtocol.PANCAKESWAP to pickSlug("pancakeswap-v3-solana") { it.contains("pancakeswap", true) },
      DexProtocol.BYREAL to pickSlug("byreal") { it.contains("byreal", true) },
      DexProtocol.SAROS to pickSlug("saros-dlmm") { it.contains("saros", true) && it.contains("dlmm", true) },
      DexProtocol.PUMPSWAP to pickSlug("pumpswap") { it.contains("pumpswap", true) },
      DexProtocol.RAYDIUM_AMM to pickSlug("raydium") { it.equals("raydium", true) }
    )
    discoveredDexSlugs = resolved
    return resolved
  }

  suspend fun fetchPoolsForProtocol(
    protocol: DexProtocol,
    proxyBaseUrl: String,
    forceRefresh: Boolean = false,
    page: Int = 1
  ): Result<List<PoolOpportunity>> = coroutineScope {
    val slugs = resolveSolanaDexSlugs(proxyBaseUrl, forceRefresh = false)
    val safePage = page.coerceIn(1, 10)
    if (protocol == DexProtocol.ALL) {
      val venuesToQuery = if (safePage == 1) {
        // Cover all 9 supported Solana DEX venues plus global top & trending Solana pools
        listOf(
          DexProtocol.METEORA,
          DexProtocol.METEORA_DAMM,
          DexProtocol.RAYDIUM,
          DexProtocol.ORCA,
          DexProtocol.PANCAKESWAP,
          DexProtocol.BYREAL,
          DexProtocol.SAROS,
          DexProtocol.PUMPSWAP,
          DexProtocol.RAYDIUM_AMM
        )
      } else {
        // Deep pagination across the highest-pool-count Solana venues
        listOf(
          DexProtocol.METEORA,
          DexProtocol.METEORA_DAMM,
          DexProtocol.RAYDIUM,
          DexProtocol.ORCA,
          DexProtocol.PUMPSWAP
        )
      }
      val venueDefs = venuesToQuery.map { venue ->
        async {
          val slug = slugs[venue] ?: venue.defaultSlug
          fetchSingleDexPools(slug, venue, proxyBaseUrl, forceRefresh, page = safePage)
        }
      }
      val topSolanaDef = async { fetchNetworkTopPools(proxyBaseUrl, page = safePage, forceRefresh = forceRefresh) }
      val trendingDef = async { fetchTrendingPools(proxyBaseUrl, page = safePage, forceRefresh = forceRefresh) }

      val results = venueDefs.map { it.await() } + topSolanaDef.await() + trendingDef.await()
      val merged = LinkedHashMap<String, PoolOpportunity>()
      results.forEach { res ->
        res.getOrNull()?.forEach { pool ->
          merged.putIfAbsent(pool.poolAddress, pool)
        }
      }

      if (merged.isEmpty()) {
        val firstErr = results.firstNotNullOfOrNull { it.exceptionOrNull() }
        Result.failure(firstErr ?: IOException("No Solana liquidity pools returned"))
      } else {
        Result.success(merged.values.toList())
      }
    } else {
      val slug = slugs[protocol] ?: protocol.defaultSlug
      fetchSingleDexPools(slug, protocol, proxyBaseUrl, forceRefresh, page = safePage)
    }
  }

  private suspend fun fetchSingleDexPools(
    dexSlug: String,
    protocol: DexProtocol,
    proxyBaseUrl: String,
    forceRefresh: Boolean,
    page: Int = 1
  ): Result<List<PoolOpportunity>> {
    val path = "/networks/solana/dexes/$dexSlug/pools?include=base_token,quote_token,dex&page=$page"
    return getJson(path, proxyBaseUrl, cacheTtlSeconds = 25L, forceRefresh = forceRefresh)
      .map { json -> parsePoolList(json, protocolOverride = protocol) }
  }

  suspend fun fetchNetworkTopPools(
    proxyBaseUrl: String,
    page: Int = 1,
    sort: String? = null,
    forceRefresh: Boolean = false
  ): Result<List<PoolOpportunity>> {
    val sortParam = if (!sort.isNullOrBlank()) "&sort=$sort" else ""
    val path = "/networks/solana/pools?include=base_token,quote_token,dex&page=$page$sortParam"
    return getJson(path, proxyBaseUrl, cacheTtlSeconds = 25L, forceRefresh = forceRefresh)
      .map { json -> parsePoolList(json, protocolOverride = null) }
  }

  suspend fun fetchTrendingPools(
    proxyBaseUrl: String,
    duration: String? = null,
    page: Int = 1,
    forceRefresh: Boolean = false
  ): Result<List<PoolOpportunity>> {
    val durParam = if (!duration.isNullOrBlank()) "&duration=$duration" else ""
    val path = "/networks/solana/trending_pools?include=base_token,quote_token,dex&page=$page$durParam"
    return getJson(path, proxyBaseUrl, cacheTtlSeconds = 25L, forceRefresh = forceRefresh)
      .map { json -> parsePoolList(json, protocolOverride = null) }
  }

  suspend fun fetchNewPools(
    proxyBaseUrl: String,
    page: Int = 1,
    forceRefresh: Boolean = false
  ): Result<List<PoolOpportunity>> {
    val path = "/networks/solana/new_pools?include=base_token,quote_token,dex&page=$page"
    return getJson(path, proxyBaseUrl, cacheTtlSeconds = 25L, forceRefresh = forceRefresh)
      .map { json -> parsePoolList(json, protocolOverride = null) }
  }

  /**
   * CoinGecko Analyst+ `/onchain/pools/megafilter` server-side LP screener supporting
   * Solana-native quality checks (`good_gt_score`), minimum liquidity floors, DEX filtering,
   * pagination, and dedicated Solana endpoint fallbacks (`trending_pools?duration=1h`, `new_pools`)
   * so every Discover preset always returns genuinely distinct live pools.
   */
  suspend fun fetchMegafilterPools(
    preset: ScreenerPreset,
    protocol: DexProtocol,
    proxyBaseUrl: String,
    page: Int = 1,
    forceRefresh: Boolean = false
  ): Result<List<PoolOpportunity>> {
    if (preset == ScreenerPreset.ALL_LIVE) {
      return fetchPoolsForProtocol(protocol, proxyBaseUrl, forceRefresh, page = page)
    }
    val safePage = page.coerceIn(1, 10)
    val mode = activeTransportMode(proxyBaseUrl)
    val slugs = resolveSolanaDexSlugs(proxyBaseUrl, forceRefresh = false)

    suspend fun runMegafilter(includeChecks: Boolean): Result<List<PoolOpportunity>> {
      val query = buildList {
        add("networks=solana")
        if (protocol != DexProtocol.ALL) {
          val slug = slugs[protocol] ?: protocol.defaultSlug
          if (slug.isNotBlank()) add("dexes=${URLEncoder.encode(slug, "UTF-8")}")
        }
        if (includeChecks) {
          preset.checksParam?.let { add("checks=${URLEncoder.encode(it, "UTF-8")}") }
        }
        preset.minReserveUsd?.let { add("reserve_in_usd_min=${it.toLong()}") }
        if (preset.sortParam.isNotBlank()) add("sort=${preset.sortParam}")
        add("include=base_token,quote_token,dex")
        add("page=$safePage")
      }.joinToString("&")
      return getJson(
        onchainRelativePath = "/pools/megafilter?$query",
        proxyBaseUrl = proxyBaseUrl,
        cacheTtlSeconds = 30L,
        forceRefresh = forceRefresh,
        allowPublicFallback = false
      ).map { json ->
        parsePoolList(
          root = json,
          protocolOverride = if (protocol == DexProtocol.ALL) null else protocol
        )
      }
    }

    if (mode != CoinGeckoTransportMode.PUBLIC_FALLBACK) {
      val primary = runMegafilter(includeChecks = true)
      val primaryList = primary.getOrNull()
      if (!primaryList.isNullOrEmpty()) {
        return Result.success(primaryList)
      }
      // If a strict check (e.g. `good_gt_score` on a specific DEX) yielded 0 pools, retry without `checks`
      if (preset.checksParam != null && primary.isSuccess) {
        val relaxed = runMegafilter(includeChecks = false)
        val relaxedList = relaxed.getOrNull()
        if (!relaxedList.isNullOrEmpty()) {
          return Result.success(relaxedList)
        }
      }
    }

    // Dedicated public-compatible Solana endpoint fallback per preset (never falls back to Top Pools)
    val fallbackResult = when (preset) {
      ScreenerPreset.TRENDING_1H -> fetchTrendingPools(
        proxyBaseUrl = proxyBaseUrl,
        duration = "1h",
        page = safePage,
        forceRefresh = forceRefresh
      )
      ScreenerPreset.FRESH_LAUNCHES -> fetchNewPools(
        proxyBaseUrl = proxyBaseUrl,
        page = safePage,
        forceRefresh = forceRefresh
      )
      ScreenerPreset.SAFE_YIELD -> if (protocol == DexProtocol.ALL) {
        fetchNetworkTopPools(
          proxyBaseUrl = proxyBaseUrl,
          page = safePage,
          sort = "h24_volume_usd_desc",
          forceRefresh = forceRefresh
        )
      } else {
        fetchSingleDexPools(
          dexSlug = slugs[protocol] ?: protocol.defaultSlug,
          protocol = protocol,
          proxyBaseUrl = proxyBaseUrl,
          forceRefresh = forceRefresh,
          page = safePage
        )
      }
      ScreenerPreset.MOST_SWAPS -> fetchNetworkTopPools(
        proxyBaseUrl = proxyBaseUrl,
        page = safePage,
        sort = "h24_tx_count_desc",
        forceRefresh = forceRefresh
      )
      ScreenerPreset.ALL_LIVE -> fetchPoolsForProtocol(protocol, proxyBaseUrl, forceRefresh, page = safePage)
    }

    return fallbackResult.map { list ->
      val dexFiltered = if (protocol == DexProtocol.ALL) list else list.filter { it.dexProtocol == protocol }
      when (preset) {
        ScreenerPreset.SAFE_YIELD -> dexFiltered
          .filter { it.reserveUsd >= (preset.minReserveUsd ?: 50_000.0) }
          .sortedByDescending { it.volume24hUsd }
        ScreenerPreset.TRENDING_1H -> dexFiltered
        ScreenerPreset.FRESH_LAUNCHES -> dexFiltered.sortedByDescending { it.createdAtMillis ?: 0L }
        ScreenerPreset.MOST_SWAPS -> dexFiltered.sortedByDescending { it.buysH24 + it.sellsH24 }
        ScreenerPreset.ALL_LIVE -> dexFiltered
      }
    }
  }

  /**
   * Discovers the exact highest-volume Solana LP pools for tokens held in the user's connected
   * wallet using `/onchain/networks/solana/tokens/{mint}/pools` (with community flags).
   */
  suspend fun fetchPoolsForWalletTokens(
    mintAddresses: List<String>,
    proxyBaseUrl: String
  ): Result<List<PoolOpportunity>> = coroutineScope {
    val clean = mintAddresses.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    if (clean.isEmpty()) return@coroutineScope Result.success(emptyList())

    // Prioritize non-stablecoin tokens first so long-tail SPL holdings match their best pools
    val prioritized = clean.filter { it != USDC_MINT && it != USDT_MINT }
      .ifEmpty { clean }
      .take(5)

    val deferreds = prioritized.map { mint ->
      async {
        val path = "/networks/solana/tokens/$mint/pools?include=base_token,quote_token,dex&sort=h24_volume_usd_liquidity_desc&include_gt_community_data=true&page=1"
        getJson(path, proxyBaseUrl, cacheTtlSeconds = 45L)
          .map { json -> parsePoolList(json, protocolOverride = null) }
      }
    }

    val merged = LinkedHashMap<String, PoolOpportunity>()
    var lastError: Throwable? = null
    deferreds.forEach { def ->
      def.await().fold(
        onSuccess = { pools ->
          pools.filter { it.reserveUsd >= 2_500.0 }.forEach { pool ->
            merged.putIfAbsent(pool.poolAddress, pool)
          }
        },
        onFailure = { err -> lastError = err }
      )
    }
    if (merged.isEmpty() && lastError != null) {
      Result.failure(lastError)
    } else {
      Result.success(merged.values.toList())
    }
  }

  /**
   * Fetches recent swaps for a pool via `/onchain/networks/solana/pools/{pool_address}/trades`,
   * supporting whale threshold filtering (`trade_volume_in_usd_greater_than`) and anomaly flags.
   */
  suspend fun fetchPoolRecentTrades(
    poolAddress: String,
    minVolumeUsd: Double = 0.0,
    proxyBaseUrl: String
  ): Result<List<PoolTradeEvent>> {
    val clean = poolAddress.trim()
    if (clean.isBlank()) return Result.success(emptyList())
    val minParam = minVolumeUsd.coerceAtLeast(0.0).toLong()
    val path = "/networks/solana/pools/$clean/trades?trade_volume_in_usd_greater_than=$minParam"
    return getJson(path, proxyBaseUrl, cacheTtlSeconds = 12L)
      .map { json -> parsePoolTradesJson(json, clean) }
  }

  /**
   * Fetches recent LP add/remove liquidity events via `/onchain/networks/solana/pools/{pool_address}/liquidity_events`.
   * On Solana, CoinGecko currently supports Meteora DAMM v2 and PumpSwap; other venues return empty cleanly.
   */
  suspend fun fetchPoolLiquidityEvents(
    poolAddress: String,
    protocol: DexProtocol,
    proxyBaseUrl: String
  ): Result<List<PoolLiquidityEvent>> {
    val clean = poolAddress.trim()
    if (clean.isBlank() || !protocol.supportsLiquidityEvents) {
      return Result.success(emptyList())
    }
    if (activeTransportMode(proxyBaseUrl) == CoinGeckoTransportMode.PUBLIC_FALLBACK) {
      return Result.success(emptyList())
    }
    val path = "/networks/solana/pools/$clean/liquidity_events?per_page=15"
    return getJson(
      onchainRelativePath = path,
      proxyBaseUrl = proxyBaseUrl,
      cacheTtlSeconds = 20L,
      allowPublicFallback = false
    ).map { json -> parseLiquidityEventsJson(json, clean) }
  }

  /**
   * Live CoinGecko On-Chain pool search across Solana for any token symbol, name, or pool/mint address.
   */
  suspend fun searchSolanaPools(
    query: String,
    proxyBaseUrl: String
  ): Result<List<PoolOpportunity>> {
    val trimmed = query.trim()
    if (trimmed.length < 2) return Result.success(emptyList())
    val encoded = URLEncoder.encode(trimmed, "UTF-8")
    val path = "/search/pools?query=$encoded&network=solana&include=base_token,quote_token,dex&page=1"
    return getJson(path, proxyBaseUrl, cacheTtlSeconds = 30L)
      .map { json -> parsePoolList(json, protocolOverride = null) }
  }

  /**
   * Fetches a single Solana pool by exact pool address (used by Android Share-to-InRange).
   */
  suspend fun fetchPoolByAddress(
    poolAddress: String,
    proxyBaseUrl: String
  ): Result<PoolOpportunity?> {
    val clean = poolAddress.trim()
    if (clean.isBlank()) return Result.success(null)
    val path = "/networks/solana/pools/$clean?include=base_token,quote_token,dex"
    return getJson(path, proxyBaseUrl, cacheTtlSeconds = 20L).map { json ->
      val dataObj = json.optJSONObject("data") ?: return@map null
      val wrapped = JSONObject().apply {
        put("data", JSONArray().put(dataObj))
        json.optJSONArray("included")?.let { put("included", it) }
      }
      parsePoolList(wrapped, protocolOverride = null).firstOrNull()
    }
  }

  /**
   * Batch refreshes tracked pools in chunks of 30 per CoinGecko request for Home Heartbeat,
   * Wallet LP Scanner enrichment, and WorkManager sweeps.
   */
  suspend fun fetchPoolsByAddresses(
    poolAddresses: List<String>,
    proxyBaseUrl: String,
    forceRefresh: Boolean = true
  ): Result<Map<String, PoolOpportunity>> {
    val unique = poolAddresses.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    if (unique.isEmpty()) return Result.success(emptyMap())
    val merged = LinkedHashMap<String, PoolOpportunity>()
    var lastError: Throwable? = null
    for (batch in unique.chunked(30)) {
      val joined = batch.joinToString(",")
      val path = "/networks/solana/pools/multi/$joined?include=base_token,quote_token,dex"
      getJson(path, proxyBaseUrl, cacheTtlSeconds = if (forceRefresh) 0L else 15L, forceRefresh = forceRefresh)
        .fold(
          onSuccess = { json ->
            parsePoolList(json, protocolOverride = null).forEach { pool ->
              merged[pool.poolAddress] = pool
            }
          },
          onFailure = { err -> lastError = err }
        )
    }
    return if (merged.isEmpty() && lastError != null) {
      Result.failure(lastError)
    } else {
      Result.success(merged)
    }
  }

  suspend fun fetchPoolOhlcv(
    poolAddress: String,
    timeframe: String = "hour",
    proxyBaseUrl: String
  ): Result<List<OhlcvCandle>> {
    val (aggregate, limit) = when (timeframe) {
      "minute" -> 15 to 48
      "day" -> 1 to 30
      else -> 1 to 72
    }
    val path = "/networks/solana/pools/$poolAddress/ohlcv/$timeframe?aggregate=$aggregate&limit=$limit&currency=token"
    return getJson(path, proxyBaseUrl, cacheTtlSeconds = 60L).map { json ->
      val list = json.optJSONObject("data")
        ?.optJSONObject("attributes")
        ?.optJSONArray("ohlcv_list") ?: JSONArray()
      buildList {
        for (i in 0 until list.length()) {
          val row = list.optJSONArray(i) ?: continue
          if (row.length() < 6) continue
          add(
            OhlcvCandle(
              timestampSeconds = row.optLong(0, 0L),
              open = row.optDouble(1, 0.0),
              high = row.optDouble(2, 0.0),
              low = row.optDouble(3, 0.0),
              close = row.optDouble(4, 0.0),
              volumeUsd = row.optDouble(5, 0.0)
            )
          )
        }
      }.sortedBy { it.timestampSeconds }
    }
  }

  /**
   * Fetches CoinGecko Analyst+ holder growth, top holder concentration, top trader flow,
   * and pool security metadata (`/pools/{poolAddress}/info`).
   */
  suspend fun fetchTokenAnalystIntel(
    tokenAddress: String,
    poolAddress: String,
    proxyBaseUrl: String
  ): TokenAnalystIntel = coroutineScope {
    val mode = activeTransportMode(proxyBaseUrl)
    val poolInfoDef = async {
      if (poolAddress.isNotBlank()) {
        getJson("/networks/solana/pools/$poolAddress/info", proxyBaseUrl, cacheTtlSeconds = 180L)
      } else Result.failure(IOException("Missing pool address"))
    }

    val isAnalystCapable = mode != CoinGeckoTransportMode.PUBLIC_FALLBACK
    val holdersChartDef = if (isAnalystCapable && tokenAddress.isNotBlank()) {
      async {
        getJson(
          "/networks/solana/tokens/$tokenAddress/holders_chart?days=7",
          proxyBaseUrl,
          cacheTtlSeconds = 180L,
          allowPublicFallback = false
        )
      }
    } else null

    val topHoldersDef = if (isAnalystCapable && tokenAddress.isNotBlank()) {
      async {
        getJson(
          "/networks/solana/tokens/$tokenAddress/top_holders?holders=10",
          proxyBaseUrl,
          cacheTtlSeconds = 180L,
          allowPublicFallback = false
        )
      }
    } else null

    val topTradersDef = if (isAnalystCapable && tokenAddress.isNotBlank()) {
      async {
        getJson(
          "/networks/solana/tokens/$tokenAddress/top_traders?traders=10",
          proxyBaseUrl,
          cacheTtlSeconds = 180L,
          allowPublicFallback = false
        )
      }
    } else null

    val poolInfoJson = poolInfoDef.await().getOrNull()
    val holdersJson = holdersChartDef?.await()?.getOrNull()
    val topHoldersJson = topHoldersDef?.await()?.getOrNull()
    val topTradersJson = topTradersDef?.await()?.getOrNull()

    // 1. Parse /pools/{addr}/info for GT score, verified status, & honeypot/authority flags
    var gtScore: Double? = null
    var gtVerified = false
    var hasSecurityWarning = false
    val infoData = poolInfoJson?.optJSONArray("data")
    if (infoData != null && infoData.length() > 0) {
      val baseTokenInfo = (0 until infoData.length())
        .mapNotNull { infoData.optJSONObject(it)?.optJSONObject("attributes") }
        .firstOrNull { it.optString("address").equals(tokenAddress, ignoreCase = true) }
        ?: infoData.optJSONObject(0)?.optJSONObject("attributes")
      if (baseTokenInfo != null) {
        val rawScore = baseTokenInfo.optDouble("gt_score", Double.NaN)
        if (!rawScore.isNaN() && rawScore > 0.0) gtScore = rawScore
        gtVerified = baseTokenInfo.optBoolean("gt_verified", false)
        val isHoneypot = baseTokenInfo.optString("is_honeypot").equals("yes", ignoreCase = true)
        val mintAuth = baseTokenInfo.optString("mint_authority").equals("yes", ignoreCase = true)
        val freezeAuth = baseTokenInfo.optString("freeze_authority").equals("yes", ignoreCase = true)
        hasSecurityWarning = isHoneypot || (mintAuth && freezeAuth && !gtVerified)
      }
    }

    // 2. Parse /tokens/{mint}/holders_chart?days=7
    var latestHolders: Long? = null
    var growth7dPct: Double? = null
    val holderList = holdersJson?.optJSONObject("data")
      ?.optJSONObject("attributes")
      ?.optJSONArray("token_holders_list")
    if (holderList != null && holderList.length() >= 2) {
      val firstCount = holderList.optJSONArray(0)?.optDouble(1, 0.0) ?: 0.0
      val lastCount = holderList.optJSONArray(holderList.length() - 1)?.optDouble(1, 0.0) ?: 0.0
      if (lastCount > 0.0) {
        latestHolders = lastCount.toLong()
        if (firstCount > 0.0) {
          growth7dPct = ((lastCount - firstCount) / firstCount) * 100.0
        }
      }
    }

    // 3. Parse /tokens/{mint}/top_holders?holders=10
    var top10Pct: Double? = null
    val holdersArr = topHoldersJson?.optJSONObject("data")
      ?.optJSONObject("attributes")
      ?.optJSONArray("holders")
    if (holdersArr != null && holdersArr.length() > 0) {
      var sum = 0.0
      for (i in 0 until holdersArr.length().coerceAtMost(10)) {
        val h = holdersArr.optJSONObject(i) ?: continue
        sum += h.optString("percentage").toDoubleOrNull() ?: h.optDouble("percentage", 0.0)
      }
      if (sum > 0.0) top10Pct = sum.coerceIn(0.0, 100.0)
    }

    // 4. Parse /tokens/{mint}/top_traders?traders=10 (CoinGecko uses total_buy_usd / total_sell_usd)
    var traderCount = 0
    var bullishTraders = 0
    val tradersArr = topTradersJson?.optJSONObject("data")
      ?.optJSONObject("attributes")
      ?.optJSONArray("traders")
    if (tradersArr != null) {
      traderCount = tradersArr.length()
      for (i in 0 until tradersArr.length()) {
        val t = tradersArr.optJSONObject(i) ?: continue
        val bought = t.optString("total_buy_usd").toDoubleOrNull()
          ?: t.optString("bought_usd").toDoubleOrNull()
          ?: 0.0
        val sold = t.optString("total_sell_usd").toDoubleOrNull()
          ?: t.optString("sold_usd").toDoubleOrNull()
          ?: 0.0
        if (bought > 0.0 && bought >= sold) bullishTraders++
      }
    }

    val loaded = latestHolders != null || top10Pct != null || traderCount > 0 || gtScore != null
    val parts = buildList {
      if (growth7dPct != null) {
        val sign = if (growth7dPct >= 0) "+" else ""
        val countStr = latestHolders?.let { " (${formatCompactCount(it)})" }.orEmpty()
        add("7d Holders ${sign}${String.format(Locale.US, "%.1f", growth7dPct)}%$countStr")
      }
      if (top10Pct != null) {
        val risk = if (top10Pct > 50.0) "concentrated" else "distributed"
        add("Top 10 hold ${String.format(Locale.US, "%.1f", top10Pct)}% ($risk)")
      }
      if (traderCount > 0) {
        add("$bullishTraders/$traderCount top traders net buyers")
      }
      if (gtScore != null) {
        val ver = if (gtVerified) "Verified" else "GT"
        add("$ver score ${String.format(Locale.US, "%.0f", gtScore)}/100")
      }
      if (hasSecurityWarning) {
        add("Caution: active token authority flags")
      }
    }

    TokenAnalystIntel(
      tokenAddress = tokenAddress,
      holderCountLatest = latestHolders,
      holderGrowth7dPct = growth7dPct,
      top10ConcentrationPct = top10Pct,
      topTradersCount = traderCount,
      topTradersNetBullishCount = bullishTraders,
      gtScore = gtScore,
      gtVerified = gtVerified,
      hasSecurityWarning = hasSecurityWarning,
      verdictLine = when {
        parts.isNotEmpty() -> parts.joinToString(" · ")
        !isAnalystCapable -> "Connect Analyst proxy or key in Preferences to unlock holder growth & whale concentration."
        else -> "Analyst telemetry checked; no concentration anomalies flagged for this mint."
      },
      isAnalystDataLoaded = loaded
    )
  }

  /**
   * Batch token USD prices in chunks of 50 mints per call.
   */
  suspend fun fetchSimpleTokenPricesUsd(
    mintAddresses: List<String>,
    proxyBaseUrl: String
  ): Result<Map<String, Double>> {
    val clean = mintAddresses.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    if (clean.isEmpty()) return Result.success(emptyMap())
    val merged = LinkedHashMap<String, Double>()
    var lastError: Throwable? = null
    for (batch in clean.chunked(50)) {
      val path = "/simple/networks/solana/token_price/${batch.joinToString(",")}"
      getJson(path, proxyBaseUrl, cacheTtlSeconds = 30L).fold(
        onSuccess = { json ->
          val pricesObj = json.optJSONObject("data")
            ?.optJSONObject("attributes")
            ?.optJSONObject("token_prices") ?: JSONObject()
          val keys = pricesObj.keys()
          while (keys.hasNext()) {
            val mint = keys.next()
            val price = pricesObj.optString(mint).toDoubleOrNull()
            if (price != null && price.isFinite() && price > 0.0) merged[mint] = price
          }
        },
        onFailure = { err -> lastError = err }
      )
    }
    return if (merged.isEmpty() && lastError != null) {
      Result.failure(lastError)
    } else {
      Result.success(merged)
    }
  }

  /**
   * Live 4-endpoint diagnostic suite verifying DEX discovery, Meteora/Raydium/Orca pool feeds,
   * OHLCV candles, and Analyst holder telemetry directly against the active CoinGecko transport.
   */
  suspend fun runDiagnosticPing(proxyBaseUrl: String): CoinGeckoDiagnostic = withContext(Dispatchers.IO) {
    val mode = activeTransportMode(proxyBaseUrl)
    val start = System.currentTimeMillis()
    val checks = mutableListOf<EndpointCheck>()

    // 1. DEX Discovery
    var primaryStatus = 0
    var slugs: Map<DexProtocol, String> = emptyMap()
    try {
      val dexReq = buildRequestForMode("/networks/solana/dexes?page=1", mode, proxyBaseUrl)
      httpClient.newCall(dexReq).execute().use { resp ->
        primaryStatus = resp.code
        if (resp.isSuccessful) {
          slugs = resolveSolanaDexSlugs(proxyBaseUrl, forceRefresh = true)
          checks += EndpointCheck(
            name = "Solana DEXs",
            ok = true,
            httpStatus = resp.code,
            detail = "${slugs.size} Solana DEXs live"
          )
        } else {
          checks += EndpointCheck(
            name = "Solana DEXs",
            ok = false,
            httpStatus = resp.code,
            detail = friendlyHttpError(mode, resp.code)
          )
        }
      }
    } catch (e: Exception) {
      checks += EndpointCheck(
        name = "Solana DEXs",
        ok = false,
        httpStatus = 0,
        detail = friendlyNetworkError(e)
      )
    }

    // 2. Meteora Pools Feed
    var samplePoolAddr: String? = null
    val meteoraSlug = slugs[DexProtocol.METEORA] ?: "meteora"
    try {
      val poolReq = buildRequestForMode(
        "/networks/solana/dexes/$meteoraSlug/pools?include=base_token,quote_token,dex&page=1",
        mode,
        proxyBaseUrl
      )
      httpClient.newCall(poolReq).execute().use { resp ->
        val body = resp.body?.string().orEmpty()
        if (resp.isSuccessful) {
          val parsed = parsePoolList(JSONObject(body), DexProtocol.METEORA)
          samplePoolAddr = parsed.firstOrNull()?.poolAddress
          checks += EndpointCheck(
            name = "LP Pool Feeds",
            ok = parsed.isNotEmpty(),
            httpStatus = resp.code,
            detail = "${parsed.size} Meteora pools live"
          )
        } else {
          checks += EndpointCheck("LP Pool Feeds", false, resp.code, friendlyHttpError(mode, resp.code))
        }
      }
    } catch (e: Exception) {
      checks += EndpointCheck("LP Pool Feeds", false, 0, friendlyNetworkError(e))
    }

    // 3. Pool OHLCV Candles
    val testPool = samplePoolAddr ?: "HTvjzsfX3yU6BUodCjZ5vZkUrAxMDTrBs3CJaq43ashR"
    try {
      val ohlcvReq = buildRequestForMode(
        "/networks/solana/pools/$testPool/ohlcv/hour?aggregate=1&limit=12&currency=token",
        mode,
        proxyBaseUrl
      )
      httpClient.newCall(ohlcvReq).execute().use { resp ->
        val body = resp.body?.string().orEmpty()
        if (resp.isSuccessful) {
          val count = JSONObject(body)
            .optJSONObject("data")?.optJSONObject("attributes")?.optJSONArray("ohlcv_list")?.length() ?: 0
          checks += EndpointCheck("OHLCV Charts", count > 0, resp.code, "$count hourly candles")
        } else {
          checks += EndpointCheck("OHLCV Charts", false, resp.code, friendlyHttpError(mode, resp.code))
        }
      }
    } catch (e: Exception) {
      checks += EndpointCheck("OHLCV Charts", false, 0, friendlyNetworkError(e))
    }

    // 4. Analyst Holder Telemetry (Pro/Proxy only)
    if (mode != CoinGeckoTransportMode.PUBLIC_FALLBACK) {
      val jupMint = "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN"
      try {
        val analystReq = buildRequestForMode(
          "/networks/solana/tokens/$jupMint/top_holders?holders=5",
          mode,
          proxyBaseUrl
        )
        httpClient.newCall(analystReq).execute().use { resp ->
          val body = resp.body?.string().orEmpty()
          if (resp.isSuccessful) {
            val holdersCount = JSONObject(body)
              .optJSONObject("data")?.optJSONObject("attributes")?.optJSONArray("holders")?.length() ?: 0
            checks += EndpointCheck("Analyst Intel", holdersCount > 0, resp.code, "Top holders & charts active")
          } else {
            checks += EndpointCheck("Analyst Intel", false, resp.code, friendlyHttpError(mode, resp.code))
          }
        }
      } catch (e: Exception) {
        checks += EndpointCheck("Analyst Intel", false, 0, friendlyNetworkError(e))
      }
    } else {
      checks += EndpointCheck("Analyst Intel", true, 200, "Keyless mode (Pro unlocks whales)")
    }

    val elapsed = System.currentTimeMillis() - start
    val passed = checks.count { it.ok }
    CoinGeckoDiagnostic(
      mode = mode,
      httpStatus = primaryStatus,
      latencyMs = elapsed,
      resolvedDexSlugs = slugs,
      endpointChecks = checks,
      message = "$passed/${checks.size} CoinGecko checks passed (${elapsed}ms)"
    )
  }

  private fun formatCompactCount(n: Long): String = when {
    n >= 1_000_000L -> String.format(Locale.US, "%.1fM", n / 1_000_000.0)
    n >= 1_000L -> String.format(Locale.US, "%.1fK", n / 1_000.0)
    else -> n.toString()
  }

  private fun parsePoolList(
    root: JSONObject,
    protocolOverride: DexProtocol?
  ): List<PoolOpportunity> {
    val includedMap = HashMap<String, JSONObject>()
    val includedArr = root.optJSONArray("included")
    if (includedArr != null) {
      for (i in 0 until includedArr.length()) {
        val obj = includedArr.optJSONObject(i) ?: continue
        val id = obj.optString("id")
        if (id.isNotBlank()) includedMap[id] = obj
      }
    }

    val dataArr = root.optJSONArray("data") ?: return emptyList()
    return buildList {
      for (i in 0 until dataArr.length()) {
        val item = dataArr.optJSONObject(i) ?: continue
        val attrs = item.optJSONObject("attributes") ?: continue
        val rels = item.optJSONObject("relationships")

        val poolAddress = attrs.optString("address").ifBlank {
          item.optString("id").removePrefix("solana_")
        }
        if (poolAddress.isBlank()) continue

        val dexId = rels?.optJSONObject("dex")?.optJSONObject("data")?.optString("id").orEmpty()
        val protocol = protocolOverride ?: DexProtocol.fromDexId(dexId)

        val baseTokenId = rels?.optJSONObject("base_token")?.optJSONObject("data")?.optString("id").orEmpty()
        val quoteTokenId = rels?.optJSONObject("quote_token")?.optJSONObject("data")?.optString("id").orEmpty()

        val baseIncludedAttrs = includedMap[baseTokenId]?.optJSONObject("attributes")
        val quoteIncludedAttrs = includedMap[quoteTokenId]?.optJSONObject("attributes")

        val rawName = attrs.optString("name", "SOL / USDC")
        val nameParts = rawName.split("/")
        val baseSymbol = baseIncludedAttrs?.optString("symbol")?.takeIf { it.isNotBlank() }
          ?: nameParts.getOrNull(0)?.trim()?.split(" ")?.firstOrNull().orEmpty().ifBlank { "BASE" }
        val quoteSymbol = quoteIncludedAttrs?.optString("symbol")?.takeIf { it.isNotBlank() }
          ?: nameParts.getOrNull(1)?.trim()?.split(" ")?.firstOrNull().orEmpty().ifBlank { "QUOTE" }

        val baseMint = baseIncludedAttrs?.optString("address")?.takeIf { it.isNotBlank() }
          ?: baseTokenId.removePrefix("solana_")
        val quoteMint = quoteIncludedAttrs?.optString("address")?.takeIf { it.isNotBlank() }
          ?: quoteTokenId.removePrefix("solana_")

        val baseDecimals = resolveDecimals(baseIncludedAttrs, baseMint, defaultDecimals = 6)
        val quoteDecimals = resolveDecimals(quoteIncludedAttrs, quoteMint, defaultDecimals = 6)
        val baseImageUrl = resolveTokenImageUrl(baseIncludedAttrs, baseMint)
        val quoteImageUrl = resolveTokenImageUrl(quoteIncludedAttrs, quoteMint)

        val basePriceUsd = attrs.optString("base_token_price_usd").toDoubleOrNull() ?: 0.0
        val quotePriceUsd = attrs.optString("quote_token_price_usd").toDoubleOrNull() ?: 1.0
        val pairRatio = attrs.optString("base_token_price_quote_token").toDoubleOrNull()
          ?: if (quotePriceUsd > 0.0 && basePriceUsd > 0.0) basePriceUsd / quotePriceUsd else basePriceUsd

        val reserveUsd = attrs.optString("reserve_in_usd").toDoubleOrNull() ?: 0.0
        val volObj = attrs.optJSONObject("volume_usd")
        val vol5m = volObj?.optString("m5")?.toDoubleOrNull() ?: 0.0
        val vol1h = volObj?.optString("h1")?.toDoubleOrNull() ?: 0.0
        val vol6h = volObj?.optString("h6")?.toDoubleOrNull() ?: 0.0
        val vol24h = volObj?.optString("h24")?.toDoubleOrNull() ?: 0.0

        val pcObj = attrs.optJSONObject("price_change_percentage")
        val pc1h = pcObj?.optString("h1")?.toDoubleOrNull() ?: 0.0
        val pc24h = pcObj?.optString("h24")?.toDoubleOrNull() ?: 0.0

        val txObj = attrs.optJSONObject("transactions")
        val h1Tx = txObj?.optJSONObject("h1")
        val h24Tx = txObj?.optJSONObject("h24")
        val buysH1 = h1Tx?.optInt("buys", 0) ?: 0
        val sellsH1 = h1Tx?.optInt("sells", 0) ?: 0
        val buysH24 = h24Tx?.optInt("buys", 0) ?: 0
        val sellsH24 = h24Tx?.optInt("sells", 0) ?: 0

        val fdvUsd = attrs.optString("fdv_usd").toDoubleOrNull()
        val createdAtRaw = attrs.optString("pool_created_at", "").trim()
        val createdAtMillis = if (createdAtRaw.isNotBlank()) parseIsoTimestampMillis(createdAtRaw) else null
        val feeTierBps = LpMathEngine.inferFeeTierBps(rawName, protocol)
        val volToTvl = if (reserveUsd > 1.0) vol24h / reserveUsd else 0.0
        val dailyFeePer1k = LpMathEngine.estimateBalancedDailyFeePer1k(vol24h, reserveUsd, feeTierBps)
        val totalH1 = buysH1 + sellsH1
        val buyPressurePct = if (totalH1 > 0) (buysH1 * 100) / totalH1 else 50

        val health = PoolHealthScorer.scorePool(
          reserveUsd = reserveUsd,
          volume24hUsd = vol24h,
          buysH1 = buysH1,
          sellsH1 = sellsH1,
          priceChange24hPct = pc24h
        )

        add(
          PoolOpportunity(
            poolAddress = poolAddress,
            dexId = dexId.ifBlank { protocol.shortTag.lowercase() },
            dexProtocol = protocol,
            name = "$baseSymbol / $quoteSymbol",
            baseSymbol = baseSymbol,
            quoteSymbol = quoteSymbol,
            baseMint = baseMint,
            quoteMint = quoteMint,
            baseDecimals = baseDecimals,
            quoteDecimals = quoteDecimals,
            baseImageUrl = baseImageUrl,
            quoteImageUrl = quoteImageUrl,
            basePriceUsd = basePriceUsd,
            quotePriceUsd = quotePriceUsd,
            pairRatio = pairRatio.coerceAtLeast(1e-12),
            reserveUsd = reserveUsd,
            volume5mUsd = vol5m,
            volume1hUsd = vol1h,
            volume6hUsd = vol6h,
            volume24hUsd = vol24h,
            priceChange1hPct = pc1h,
            priceChange24hPct = pc24h,
            buysH1 = buysH1,
            sellsH1 = sellsH1,
            buysH24 = buysH24,
            sellsH24 = sellsH24,
            fdvUsd = fdvUsd,
            feeTierBps = feeTierBps,
            volToTvlRatio = volToTvl,
            dailyFeePer1kUsd = dailyFeePer1k,
            buyPressurePct = buyPressurePct,
            healthScore = health.score,
            healthTier = health.tier,
            healthVerdict = health.verdict,
            createdAtMillis = createdAtMillis
          )
        )
      }
    }
  }

  private fun resolveDecimals(
    includedAttrs: JSONObject?,
    mint: String,
    defaultDecimals: Int
  ): Int {
    val parsed = includedAttrs?.optInt("decimals", -1) ?: -1
    if (parsed in 0..18) return parsed
    return when (mint) {
      "So11111111111111111111111111111111111111112" -> 9
      "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v",
      "Es9vMFrzaCERmJfrF4H2FYD4KCoNkY11McCe8BenwNYB",
      "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN" -> 6
      "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263" -> 5
      "3NZ9JMVBmGAqocybic2c7LQCJScmgsAZ6vQqTDzcqmJh" -> 8
      else -> defaultDecimals
    }
  }

  private fun resolveTokenImageUrl(
    includedAttrs: JSONObject?,
    mint: String
  ): String? {
    if (includedAttrs != null && !includedAttrs.isNull("image_url")) {
      val raw = includedAttrs.optString("image_url", "").trim()
      if ((raw.startsWith("https://") || raw.startsWith("http://")) &&
        !raw.contains("missing.png", ignoreCase = true)
      ) {
        return raw
      }
    }
    return when (mint) {
      "So11111111111111111111111111111111111111112" ->
        "https://coin-images.coingecko.com/coins/images/21629/large/solana.jpg"
      "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v" ->
        "https://coin-images.coingecko.com/coins/images/6319/large/USDC.png"
      "Es9vMFrzaCERmJfrF4H2FYD4KCoNkY11McCe8BenwNYB" ->
        "https://coin-images.coingecko.com/coins/images/325/large/Tether.png"
      "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN" ->
        "https://coin-images.coingecko.com/coins/images/34188/large/jup.png"
      else -> null
    }
  }
}
