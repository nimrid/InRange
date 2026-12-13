package com.example.domain

/**
 * Distills CoinGecko pool-level and Analyst token metrics into a transparent 0-100
 * consumer health score and a plain-English verdict.
 */
object PoolHealthScorer {

  data class HealthAssessment(
    val score: Int,
    val tier: PoolHealthTier,
    val verdict: String
  )

  fun scorePool(
    reserveUsd: Double,
    volume24hUsd: Double,
    buysH1: Int,
    sellsH1: Int,
    priceChange24hPct: Double,
    analystIntel: TokenAnalystIntel? = null
  ): HealthAssessment {
    val safeReserve = if (reserveUsd.isFinite() && reserveUsd > 0.0) reserveUsd else 0.0
    val safeVolume = if (volume24hUsd.isFinite() && volume24hUsd > 0.0) volume24hUsd else 0.0
    val safePriceChange = if (priceChange24hPct.isFinite()) priceChange24hPct else 0.0
    var score = 0

    // 1. Liquidity depth (max 40 pts)
    score += when {
      safeReserve >= 1_000_000 -> 40
      safeReserve >= 250_000 -> 34
      safeReserve >= 75_000 -> 26
      safeReserve >= 25_000 -> 16
      else -> 6
    }

    // 2. Volume / TVL efficiency (max 30 pts)
    val volToTvl = if (safeReserve > 1.0) safeVolume / safeReserve else 0.0
    score += when {
      volToTvl in 0.6..6.0 -> 30
      volToTvl > 6.0 -> 24 // very hot, higher IL velocity
      volToTvl >= 0.25 -> 20
      volToTvl >= 0.08 -> 12
      else -> 4
    }

    // 3. Organic buy/sell balance (max 20 pts)
    val safeBuys = buysH1.coerceAtLeast(0)
    val safeSells = sellsH1.coerceAtLeast(0)
    val totalTx = safeBuys + safeSells
    val buyPct = if (totalTx > 0) (safeBuys * 100) / totalTx else 50
    score += when {
      totalTx < 5 -> 8
      buyPct in 40..65 -> 20
      buyPct in 28..76 -> 14
      else -> 6
    }

    // 4. Volatility survivability for LPs (max 10 pts)
    val absMove = kotlin.math.abs(safePriceChange)
    score += when {
      absMove <= 12.0 -> 10
      absMove <= 30.0 -> 7
      absMove <= 60.0 -> 4
      else -> 1
    }

    // Optional CoinGecko Analyst adjustment
    val hasSecurityWarning = analystIntel?.hasSecurityWarning == true
    if (analystIntel != null && analystIntel.isAnalystDataLoaded) {
      analystIntel.holderGrowth7dPct?.takeIf { it.isFinite() }?.let { growth ->
        if (growth > 2.0) score += 5 else if (growth < -5.0) score -= 6
      }
      analystIntel.top10ConcentrationPct?.takeIf { it.isFinite() }?.let { top10 ->
        if (top10 > 55.0) score -= 12 else if (top10 < 25.0) score += 4
      }
      analystIntel.gtScore?.takeIf { it.isFinite() }?.let { gt ->
        if (gt >= 75.0) score += 4 else if (gt < 35.0) score -= 8
      }
      if (hasSecurityWarning) {
        score -= 25
      }
    }

    val finalScore = score.coerceIn(5, 100)
    val tier = when {
      safeReserve < 25_000 -> PoolHealthTier.THIN
      hasSecurityWarning -> PoolHealthTier.CAUTION
      finalScore >= 76 -> PoolHealthTier.STRONG
      finalScore >= 54 -> PoolHealthTier.BALANCED
      else -> PoolHealthTier.CAUTION
    }

    val depthLabel = when {
      safeReserve >= 500_000 -> "Deep liquidity"
      safeReserve >= 100_000 -> "Healthy depth"
      safeReserve >= 25_000 -> "Mid liquidity"
      else -> "Thin liquidity"
    }

    val flowLabel = when {
      totalTx < 5 -> "quiet 1h flow"
      buyPct >= 58 -> "${buyPct}% buy flow"
      buyPct <= 42 -> "${100 - buyPct}% sell pressure"
      else -> "balanced flow"
    }

    val efficiencyLabel = when {
      volToTvl >= 2.0 -> "high fee velocity"
      volToTvl >= 0.5 -> "steady fee turnover"
      else -> "low turnover"
    }

    val verdict = buildString {
      append("$depthLabel · $flowLabel · $efficiencyLabel")
      if (hasSecurityWarning) append(" · security flag")
    }
    return HealthAssessment(score = finalScore, tier = tier, verdict = verdict)
  }
}
