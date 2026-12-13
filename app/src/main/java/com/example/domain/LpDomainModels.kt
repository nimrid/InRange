package com.example.domain

enum class PoolMechanism(
  val badgeLabel: String,
  val subtitle: String
) {
  DLMM_BINS(
    badgeLabel = "Discrete Bins",
    subtitle = "Allocate liquidity across discrete price bins with Spot, Curve, or Bid-Ask shapes"
  ),
  DAMM_V2(
    badgeLabel = "DAMM v2 NFT",
    subtitle = "Token-2022 Position NFT with dynamic fees and optional concentrated bounds"
  ),
  CLMM_TICKS(
    badgeLabel = "CLMM Ticks",
    subtitle = "Continuous concentrated liquidity between exact lower and upper price ticks"
  ),
  FULL_RANGE_AMM(
    badgeLabel = "Full-Range x·y=k",
    subtitle = "Always 50/50 active across all prices — bounds below trigger custom price alerts"
  )
}

enum class DlmmShape(
  val label: String,
  val tagline: String
) {
  SPOT("Spot", "Uniform across bins"),
  CURVE("Curve", "Focused near spot"),
  BID_ASK("Bid-Ask", "Heavy at range edges")
}

enum class DexProtocol(
  val displayName: String,
  val shortTag: String,
  val defaultFeeBps: Int,
  val defaultSlug: String,
  val isFullRangeAmm: Boolean = false,
  val mechanism: PoolMechanism = PoolMechanism.CLMM_TICKS
) {
  ALL("All DEXs", "All", 25, "", false, PoolMechanism.CLMM_TICKS),
  METEORA("Meteora DLMM", "Meteora", 25, "meteora", false, PoolMechanism.DLMM_BINS),
  METEORA_DAMM("Meteora DAMM v2", "DAMM v2", 25, "meteora-damm-v2", false, PoolMechanism.DAMM_V2),
  RAYDIUM("Raydium CLMM", "Raydium", 25, "raydium-clmm", false, PoolMechanism.CLMM_TICKS),
  ORCA("Orca Whirlpools", "Orca", 30, "orca", false, PoolMechanism.CLMM_TICKS),
  PANCAKESWAP("PancakeSwap V3", "Pancake", 25, "pancakeswap-v3-solana", false, PoolMechanism.CLMM_TICKS),
  BYREAL("Byreal CLMM", "Byreal", 25, "byreal", false, PoolMechanism.CLMM_TICKS),
  SAROS("Saros DLMM", "Saros", 25, "saros-dlmm", false, PoolMechanism.DLMM_BINS),
  PUMPSWAP("PumpSwap AMM", "PumpSwap", 25, "pumpswap", true, PoolMechanism.FULL_RANGE_AMM),
  RAYDIUM_AMM("Raydium AMM", "Ray AMM", 25, "raydium", true, PoolMechanism.FULL_RANGE_AMM);

  /**
   * CoinGecko Onchain `/liquidity_events` currently supports Meteora DAMM v2 and PumpSwap on Solana.
   */
  val supportsLiquidityEvents: Boolean
    get() = this == METEORA_DAMM || this == PUMPSWAP

  fun poolDeepLinkUrl(poolAddress: String): String = when (this) {
    METEORA -> "https://app.meteora.ag/dlmm/$poolAddress"
    METEORA_DAMM -> "https://app.meteora.ag/dammv2/$poolAddress"
    RAYDIUM -> "https://raydium.io/clmm/create-position/?pool_id=$poolAddress"
    RAYDIUM_AMM -> "https://raydium.io/liquidity/increase/?mode=add&pool_id=$poolAddress"
    ORCA -> "https://www.orca.so/pools?poolAddress=$poolAddress"
    PANCAKESWAP -> "https://pancakeswap.finance/liquidity/pools?chain=sol"
    BYREAL -> "https://www.byreal.io/en/pools"
    SAROS -> "https://dex.saros.xyz/pool"
    PUMPSWAP -> "https://swap.pump.fun/deposit?pool=$poolAddress"
    ALL -> "https://www.geckoterminal.com/solana/pools/$poolAddress"
  }

  companion object {
    fun fromDexId(dexId: String): DexProtocol {
      val lower = dexId.trim().lowercase()
      return when {
        lower.contains("damm") -> METEORA_DAMM
        lower.contains("meteora") -> METEORA
        lower == "raydium-clmm" || (lower.contains("raydium") && lower.contains("clmm")) -> RAYDIUM
        lower == "raydium" || (lower.contains("raydium") && !lower.contains("launchlab")) -> RAYDIUM_AMM
        lower.contains("orca") -> ORCA
        lower.contains("pancakeswap") -> PANCAKESWAP
        lower.contains("byreal") -> BYREAL
        lower.contains("saros") -> SAROS
        lower.contains("pumpswap") -> PUMPSWAP
        else -> ALL
      }
    }
  }
}

enum class PoolSortOption(val label: String) {
  BEST_YIELD("Best Yield"),
  MOST_ACTIVE("Volume 24h"),
  DEEPEST_TVL("Deepest TVL"),
  TRENDING("Momentum")
}

enum class RangeStatus {
  IN_RANGE,
  NEAR_EDGE,
  OUT_OF_RANGE_LOW,
  OUT_OF_RANGE_HIGH
}

enum class PoolHealthTier(val label: String) {
  STRONG("Strong"),
  BALANCED("Balanced"),
  CAUTION("Caution"),
  THIN("Thin TVL")
}

data class PoolOpportunity(
  val poolAddress: String,
  val dexId: String,
  val dexProtocol: DexProtocol,
  val name: String,
  val baseSymbol: String,
  val quoteSymbol: String,
  val baseMint: String,
  val quoteMint: String,
  val baseDecimals: Int = 9,
  val quoteDecimals: Int = 6,
  val baseImageUrl: String? = null,
  val quoteImageUrl: String? = null,
  val basePriceUsd: Double,
  val quotePriceUsd: Double,
  val pairRatio: Double,
  val reserveUsd: Double,
  val volume5mUsd: Double,
  val volume1hUsd: Double,
  val volume6hUsd: Double,
  val volume24hUsd: Double,
  val priceChange1hPct: Double,
  val priceChange24hPct: Double,
  val buysH1: Int,
  val sellsH1: Int,
  val buysH24: Int,
  val sellsH24: Int,
  val fdvUsd: Double?,
  val feeTierBps: Int,
  val volToTvlRatio: Double,
  val dailyFeePer1kUsd: Double,
  val buyPressurePct: Int,
  val healthScore: Int,
  val healthTier: PoolHealthTier,
  val healthVerdict: String,
  val createdAtMillis: Long? = null
) {
  val resolvedDexShortLabel: String
    get() = if (dexProtocol != DexProtocol.ALL) {
      dexProtocol.shortTag
    } else {
      dexId.split("-", "_")
        .filter { it.isNotBlank() }
        .joinToString(" ") { part -> part.replaceFirstChar { it.uppercase() } }
        .ifBlank { "Solana DEX" }
    }
}

data class OhlcvCandle(
  val timestampSeconds: Long,
  val open: Double,
  val high: Double,
  val low: Double,
  val close: Double,
  val volumeUsd: Double
)

data class TimeInRangeBacktest(
  val inRangePct: Int,
  val inRangeCandles: Int,
  val totalCandles: Int,
  val candlesAbove: Int,
  val candlesBelow: Int,
  val summaryLabel: String,
  val wickTestCandles: Int = 0
)

data class WalletMatchedPool(
  val pool: PoolOpportunity,
  val matchedSymbols: List<String>,
  val matchedBothSides: Boolean
)

data class DlmmBinBar(
  val index: Int,
  val weight: Float,
  val isActiveSpot: Boolean,
  val isQuoteSide: Boolean
)

data class LpDepositPlan(
  val basePct: Int,
  val quotePct: Int,
  val baseUsd: Double,
  val quoteUsd: Double,
  val baseTokensRequired: Double,
  val quoteTokensRequired: Double,
  val estimatedBinCount: Int,
  val binStepBps: Int,
  val binBars: List<DlmmBinBar>,
  val walletBaseBalance: Double?,
  val walletQuoteBalance: Double?,
  val walletReadyForBothSides: Boolean,
  val recommendedSwapInputMint: String,
  val recommendedSwapOutputMint: String,
  val recommendedSwapInputSymbol: String,
  val recommendedSwapOutputSymbol: String,
  val recommendedSwapInputDecimals: Int,
  val recommendedSwapOutputDecimals: Int,
  val recommendedSwapAmountUi: String,
  val recommendedSwapHeadline: String
)


data class TokenAnalystIntel(
  val tokenAddress: String,
  val holderCountLatest: Long? = null,
  val holderGrowth7dPct: Double? = null,
  val top10ConcentrationPct: Double? = null,
  val topTradersCount: Int = 0,
  val topTradersNetBullishCount: Int = 0,
  val gtScore: Double? = null,
  val gtVerified: Boolean = false,
  val hasSecurityWarning: Boolean = false,
  val verdictLine: String,
  val isAnalystDataLoaded: Boolean = false
)

data class RangeEvaluation(
  val status: RangeStatus,
  val cursorFraction: Float,
  val distanceToNearestEdgePct: Double,
  val concentratedIlPct: Double,
  val concentratedIlUsd: Double,
  val estimatedDailyFeeUsd: Double,
  val estimatedEarnedFeesUsd: Double,
  val netPnlUsd: Double,
  val capitalEfficiencyMultiplier: Double,
  val breakEvenDays: Double?,
  val baseAllocationPct: Int,
  val quoteAllocationPct: Int
)

data class PricedWalletToken(
  val mintAddress: String,
  val symbol: String,
  val uiBalance: Double,
  val priceUsd: Double?,
  val valueUsd: Double?
)

enum class ScreenerPreset(
  val label: String,
  val sortParam: String,
  val checksParam: String?,
  val minReserveUsd: Double?,
  val sortSummaryLabel: String,
  val isQualityFiltered: Boolean = false
) {
  ALL_LIVE(
    label = "All Live",
    sortParam = "",
    checksParam = null,
    minReserveUsd = null,
    sortSummaryLabel = "Best Yield",
    isQualityFiltered = false
  ),
  SAFE_YIELD(
    label = "Safe Yield",
    sortParam = "h24_volume_usd_desc",
    // CoinGecko `no_honeypot` is unsupported for Solana (returns 0 pools); `good_gt_score` (GT >= 75) is Solana-native.
    checksParam = "good_gt_score",
    minReserveUsd = 50_000.0,
    sortSummaryLabel = "GT 75+ · Vol",
    isQualityFiltered = true
  ),
  TRENDING_1H(
    label = "Hot 1H",
    sortParam = "h1_trending",
    checksParam = null,
    minReserveUsd = 20_000.0,
    sortSummaryLabel = "1H Trending",
    isQualityFiltered = false
  ),
  FRESH_LAUNCHES(
    label = "Fresh LPs",
    sortParam = "pool_created_at_desc",
    checksParam = null,
    minReserveUsd = 10_000.0,
    sortSummaryLabel = "Newest First",
    isQualityFiltered = false
  ),
  MOST_SWAPS(
    label = "Most Swaps",
    sortParam = "h24_tx_count_desc",
    checksParam = null,
    minReserveUsd = 25_000.0,
    sortSummaryLabel = "24h Swaps",
    isQualityFiltered = false
  )
}

enum class StreamConnectionState(val label: String) {
  IDLE("REST"),
  CONNECTING("Connecting"),
  LIVE("WS Live"),
  RECONNECTING("Reconnecting"),
  UNAVAILABLE("REST")
}

data class PoolTradeEvent(
  val id: String,
  val poolAddress: String,
  val txHash: String,
  val txFromAddress: String,
  val isBuy: Boolean,
  val volumeUsd: Double,
  val priceQuote: Double,
  val priceUsd: Double,
  val baseAmount: Double,
  val quoteAmount: Double,
  val timestampMillis: Long,
  val isAnomalous: Boolean = false,
  val isFromWebSocket: Boolean = false
)

data class PoolLiquidityEvent(
  val id: String,
  val poolAddress: String,
  val txHash: String,
  val senderAddress: String,
  val isAdd: Boolean,
  val volumeUsd: Double,
  val baseAmount: Double,
  val quoteAmount: Double,
  val blockNumber: Long
)

data class LivePoolStatsSnapshot(
  val poolAddress: String,
  val buys5m: Int,
  val sells5m: Int,
  val buyVol5mUsd: Double,
  val sellVol5mUsd: Double,
  val buys1h: Int,
  val sells1h: Int,
  val buyVol1hUsd: Double,
  val sellVol1hUsd: Double,
  val buys24h: Int,
  val sells24h: Int,
  val buyVol24hUsd: Double,
  val sellVol24hUsd: Double,
  val updatedAtMillis: Long
)

