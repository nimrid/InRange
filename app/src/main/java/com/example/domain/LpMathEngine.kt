package com.example.domain

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Exact bounded Concentrated Liquidity (CLMM / DLMM) mathematics engine.
 *
 * Unlike naive 50/50 constant-product IL, concentrated positions amplify both
 * fee capture and impermanent loss inside [minRatio, maxRatio], and convert
 * 100% into the depreciating asset once price exits either boundary.
 */
object LpMathEngine {

  private val STABLE_SYMBOLS = setOf(
    "USDC", "USDT", "PYUSD", "USDS", "DAI", "FDUSD", "USDE", "SUSDE", "USDG", "UXD", "USDH", "EURC", "AUSD"
  )
  private val SOL_LST_SYMBOLS = setOf(
    "SOL", "WSOL", "JITOSOL", "MSOL", "BSOL", "INF", "JUPSOL", "DSOL", "VSOL", "HSOL", "BNSOL", "STSOL", "BBSOL", "BONKSOL", "SCNSOL", "EDGE", "PSOL"
  )
  private val BTC_PEGGED_SYMBOLS = setOf("WBTC", "CBBTC", "TBTC", "ZBTC", "SOLVBTC", "LBTC")
  private val ETH_PEGGED_SYMBOLS = setOf("WETH", "ETH", "WSTETH", "STETH", "CBETH", "RETH")

  /**
   * Detects correlated pegged pairs (stablecoin/stablecoin, SOL/LST, BTC/BTC, ETH/ETH)
   * where LPs typically set ultra-tight ranges (±0.2% to ±1.5%).
   */
  fun isStableOrPeggedPair(baseSymbol: String, quoteSymbol: String, pairRatio: Double): Boolean {
    val b = baseSymbol.trim().uppercase()
    val q = quoteSymbol.trim().uppercase()
    if (b.isBlank() || q.isBlank() || !pairRatio.isFinite() || pairRatio <= 0.0) return false
    val samePegFamily = (b in STABLE_SYMBOLS && q in STABLE_SYMBOLS) ||
      (b in SOL_LST_SYMBOLS && q in SOL_LST_SYMBOLS) ||
      (b in BTC_PEGGED_SYMBOLS && q in BTC_PEGGED_SYMBOLS) ||
      (b in ETH_PEGGED_SYMBOLS && q in ETH_PEGGED_SYMBOLS)
    return samePegFamily && pairRatio in 0.65..1.55
  }

  /**
   * Parses fee tier bps from CoinGecko pool names such as "SOL / USDC 0.04%" or "JUP / SOL 0.2%".
   */
  fun inferFeeTierBps(poolName: String, dexProtocol: DexProtocol): Int {
    val match = Regex("""(\d+(?:\.\d+)?)\s*%""").find(poolName)
    if (match != null) {
      val pct = match.groupValues[1].toDoubleOrNull()
      if (pct != null && pct in 0.005..5.0) {
        return (pct * 100.0).roundToInt().coerceIn(1, 500)
      }
    }
    return dexProtocol.defaultFeeBps
  }

  /**
   * Computes realistic daily fee per $1,000 deposited for a balanced range on this pool.
   * Uses post-deposit pool share (1,000 / (reserve + 1,000)) and zeros out sub-$1,000 dust/rug pools
   * that cannot realistically absorb a $1,000 LP deposit.
   */
  fun estimateBalancedDailyFeePer1k(
    volume24hUsd: Double,
    reserveUsd: Double,
    feeTierBps: Int
  ): Double {
    if (!volume24hUsd.isFinite() || !reserveUsd.isFinite()) return 0.0
    if (volume24hUsd <= 0.0 || reserveUsd < 1_000.0) return 0.0
    val feeRate = feeTierBps.coerceIn(1, 1_000) / 10_000.0
    val poolDailyFees = volume24hUsd * feeRate
    val postDepositShare = 1_000.0 / (reserveUsd + 1_000.0)
    // Balanced concentrated range (~±15%) captures ~1.45x passive full-range share, never exceeding total pool fees
    val rawPer1k = poolDailyFees * postDepositShare * 1.45
    return rawPer1k.coerceIn(0.0, min(poolDailyFees, 1_000.0))
  }

  /**
   * Capital efficiency multiplier of bounded range [minRatio, maxRatio] relative to full-range AMM.
   */
  fun capitalEfficiencyMultiplier(minRatio: Double, maxRatio: Double): Double {
    if (minRatio <= 0.0 || maxRatio <= minRatio) return 1.0
    val ratioSqrt = sqrt(minRatio / maxRatio)
    val denom = (1.0 - ratioSqrt).coerceAtLeast(0.04)
    return (1.0 / denom).coerceIn(1.0, 25.0)
  }

  /**
   * Evaluates a concentrated LP position at [currentRatio] given entry at [entryRatio]
   * and bounds [[minRatio], [maxRatio]].
   */
  fun evaluatePosition(
    entryRatio: Double,
    currentRatio: Double,
    minRatio: Double,
    maxRatio: Double,
    depositUsd: Double,
    volume24hUsd: Double,
    reserveUsd: Double,
    feeTierBps: Int,
    elapsedHours: Double = 24.0,
    nearEdgeBufferPct: Double = 10.0,
    isFullRangeAmm: Boolean = false
  ): RangeEvaluation {
    val safeMin = (if (minRatio.isFinite()) minRatio else 1e-12).coerceAtLeast(1e-12)
    val safeMax = max(if (maxRatio.isFinite()) maxRatio else safeMin * 1.0005, safeMin * 1.0005)
    val safeEntry = (if (entryRatio.isFinite()) entryRatio else safeMin).coerceAtLeast(1e-12)
    val safeCurrent = (if (currentRatio.isFinite()) currentRatio else safeEntry).coerceAtLeast(1e-12)
    val safeDeposit = (if (depositUsd.isFinite()) depositUsd else 1.0).coerceAtLeast(1.0)

    val ilUsd: Double
    val ilPct: Double
    val basePct: Int
    val quotePct: Int

    if (isFullRangeAmm) {
      // Exact constant-product (x * y = k) full-range AMM math: always 50/50 and always active
      val priceRatio = safeCurrent / safeEntry
      val hodlValueNow = safeDeposit * (0.5 * priceRatio + 0.5)
      val lpValueNow = safeDeposit * sqrt(priceRatio)
      ilUsd = max(0.0, hodlValueNow - lpValueNow)
      ilPct = if (hodlValueNow > 1e-12) ((ilUsd / hodlValueNow) * 100.0).coerceIn(0.0, 100.0) else 0.0
      basePct = 50
      quotePct = 50
    } else {
      val sqrtPa = sqrt(safeMin)
      val sqrtPb = sqrt(safeMax)
      val sqrtP0 = sqrt(safeEntry.coerceIn(safeMin, safeMax))
      val sqrtP = sqrt(safeCurrent.coerceIn(safeMin, safeMax))

      // Initial unit-L reserves at entryRatio
      val unitX0 = (1.0 / sqrtP0) - (1.0 / sqrtPb)
      val unitY0 = sqrtP0 - sqrtPa
      val unitV0 = (safeEntry * unitX0) + unitY0
      val liquidityL = if (unitV0 > 1e-18) safeDeposit / unitV0 else 0.0

      val x0 = liquidityL * unitX0
      val y0 = liquidityL * unitY0

      // Current LP reserves at currentRatio
      val xNow = liquidityL * ((1.0 / sqrtP) - (1.0 / sqrtPb))
      val yNow = liquidityL * (sqrtP - sqrtPa)

      val lpValueNow = (safeCurrent * xNow) + yNow
      val hodlValueNow = (safeCurrent * x0) + y0

      ilUsd = max(0.0, hodlValueNow - lpValueNow)
      ilPct = if (hodlValueNow > 1e-12) ((ilUsd / hodlValueNow) * 100.0).coerceIn(0.0, 100.0) else 0.0

      // Asset split inside position
      val baseValueNow = safeCurrent * xNow
      basePct = if (lpValueNow > 1e-12) {
        ((baseValueNow / lpValueNow) * 100.0).toInt().coerceIn(0, 100)
      } else 50
      quotePct = (100 - basePct).coerceIn(0, 100)
    }

    // Logarithmic cursor position inside [minRatio, maxRatio] feels linear for percentage moves
    val spanLog = ln(safeMax / safeMin).coerceAtLeast(1e-9)
    val rawFraction = (ln(safeCurrent / safeMin) / spanLog).toFloat()
    val clampedCursor = rawFraction.coerceIn(0f, 1f)

    val distToLowPct = ((safeCurrent - safeMin) / safeCurrent) * 100.0
    val distToHighPct = ((safeMax - safeCurrent) / safeCurrent) * 100.0
    val nearestEdgePct = min(distToLowPct, distToHighPct)

    val safeBuffer = nearEdgeBufferPct.coerceIn(0.0, 49.0)
    val status = when {
      safeCurrent < safeMin -> RangeStatus.OUT_OF_RANGE_LOW
      safeCurrent > safeMax -> RangeStatus.OUT_OF_RANGE_HIGH
      safeBuffer > 0.0 && (rawFraction <= (safeBuffer / 100.0) || rawFraction >= (1.0 - safeBuffer / 100.0)) ->
        RangeStatus.NEAR_EDGE
      else -> RangeStatus.IN_RANGE
    }

    val capEff = if (isFullRangeAmm) 1.0 else capitalEfficiencyMultiplier(safeMin, safeMax)
    val isInRange = status == RangeStatus.IN_RANGE || status == RangeStatus.NEAR_EDGE
    val isEarningFees = isFullRangeAmm || isInRange

    val safeVolume24h = if (volume24hUsd.isFinite() && volume24hUsd > 0.0) volume24hUsd else 0.0
    val safeReserve = if (reserveUsd.isFinite() && reserveUsd > 0.0) reserveUsd else 0.0
    val feeRate = feeTierBps.coerceIn(1, 1_000) / 10_000.0
    val poolDailyFees = safeVolume24h * feeRate
    val hasViableLiquidity = safeReserve >= 1_000.0 && safeVolume24h > 0.0
    val postDepositShare = if (hasViableLiquidity) safeDeposit / (safeReserve + safeDeposit) else 0.0
    // Concentrated fee share scales smoothly with efficiency without exceeding total pool daily fees
    val effectiveBoost = if (isFullRangeAmm) 1.0 else min(1.0 + (capEff - 1.0) * 0.28, 5.5)
    val projectedDailyWhenActive = if (hasViableLiquidity) {
      (poolDailyFees * postDepositShare * effectiveBoost).coerceAtMost(poolDailyFees)
    } else 0.0
    val activeDailyFeeUsd = if (isEarningFees) projectedDailyWhenActive else 0.0

    // Earned fees accrue over elapsed hours (discounted if concentrated position is out of range)
    val activeHoursFactor = if (isEarningFees) 1.0 else 0.4
    val earnedFeesUsd = projectedDailyWhenActive * (elapsedHours.coerceAtLeast(0.0) / 24.0) * activeHoursFactor

    val netPnlUsd = earnedFeesUsd - ilUsd
    val breakEvenDays = if (ilUsd > 0.01 && projectedDailyWhenActive > 0.01) {
      (ilUsd / projectedDailyWhenActive).coerceAtMost(999.0)
    } else null

    return RangeEvaluation(
      status = status,
      cursorFraction = clampedCursor,
      distanceToNearestEdgePct = abs(nearestEdgePct),
      concentratedIlPct = ilPct,
      concentratedIlUsd = ilUsd,
      estimatedDailyFeeUsd = activeDailyFeeUsd,
      estimatedEarnedFeesUsd = earnedFeesUsd,
      netPnlUsd = netPnlUsd,
      capitalEfficiencyMultiplier = capEff,
      breakEvenDays = breakEvenDays,
      baseAllocationPct = basePct,
      quoteAllocationPct = quotePct
    )
  }

  /**
   * Computes worst-case IL% at the upper and lower bounds for the interactive Range Lab preview.
   */
  fun worstCaseBoundIlPct(
    entryRatio: Double,
    minRatio: Double,
    maxRatio: Double,
    isFullRangeAmm: Boolean = false
  ): Double {
    val lowEval = evaluatePosition(
      entryRatio = entryRatio,
      currentRatio = minRatio,
      minRatio = minRatio,
      maxRatio = maxRatio,
      depositUsd = 1_000.0,
      volume24hUsd = 0.0,
      reserveUsd = 100_000.0,
      feeTierBps = 25,
      isFullRangeAmm = isFullRangeAmm
    )
    val highEval = evaluatePosition(
      entryRatio = entryRatio,
      currentRatio = maxRatio,
      minRatio = minRatio,
      maxRatio = maxRatio,
      depositUsd = 1_000.0,
      volume24hUsd = 0.0,
      reserveUsd = 100_000.0,
      feeTierBps = 25,
      isFullRangeAmm = isFullRangeAmm
    )
    return max(lowEval.concentratedIlPct, highEval.concentratedIlPct)
  }

  /**
   * Computes historical Time-In-Range % over CoinGecko OHLCV candles for a candidate [minRatio, maxRatio],
   * including intra-candle wick tests and timeframe-accurate duration labels.
   */
  fun calculateTimeInRangeBacktest(
    candles: List<OhlcvCandle>,
    minRatio: Double,
    maxRatio: Double,
    timeframe: String = "hour"
  ): TimeInRangeBacktest? {
    if (candles.isEmpty() || !minRatio.isFinite() || !maxRatio.isFinite() || minRatio <= 0.0 || maxRatio <= minRatio) return null
    val validCandles = candles.filter { it.close.isFinite() && it.close > 0.0 }
    if (validCandles.isEmpty()) return null
    var inCount = 0
    var aboveCount = 0
    var belowCount = 0
    var wickTestCount = 0
    for (c in validCandles) {
      when {
        c.close < minRatio -> belowCount++
        c.close > maxRatio -> aboveCount++
        else -> {
          inCount++
          val highValid = c.high.isFinite() && c.high > maxRatio
          val lowValid = c.low.isFinite() && c.low > 0.0 && c.low < minRatio
          if (highValid || lowValid) {
            wickTestCount++
          }
        }
      }
    }
    val pct = ((inCount.toDouble() / validCandles.size) * 100.0).roundToInt().coerceIn(0, 100)

    fun formatDuration(count: Int): String = when (timeframe) {
      "minute" -> {
        val mins = count * 15
        if (mins >= 60 && mins % 60 == 0) "${mins / 60}h" else "${mins}m"
      }
      "day" -> "${count}d"
      else -> "${count}h"
    }

    val summary = when {
      pct == 100 && wickTestCount > 0 -> "Closes held · $wickTestCount wick test${if (wickTestCount == 1) "" else "s"}"
      pct == 100 -> "Held inside bounds"
      aboveCount > 0 && belowCount > 0 -> "${formatDuration(aboveCount)} above · ${formatDuration(belowCount)} below"
      aboveCount > 0 -> "${formatDuration(aboveCount)} above max"
      belowCount > 0 -> "${formatDuration(belowCount)} below min"
      else -> "Held inside bounds"
    }
    return TimeInRangeBacktest(
      inRangePct = pct,
      inRangeCandles = inCount,
      totalCandles = validCandles.size,
      candlesAbove = aboveCount,
      candlesBelow = belowCount,
      summaryLabel = summary,
      wickTestCandles = wickTestCount
    )
  }

  /**
   * Matches live Solana LP pools against tokens actually held in the user's connected wallet.
   * Prioritizes pools where both tokens are held, then healthy yield & liquidity.
   */
  fun matchPoolsForWallet(
    pools: List<PoolOpportunity>,
    solBalance: Double?,
    walletTokens: List<PricedWalletToken>
  ): List<WalletMatchedPool> {
    val heldMints = HashSet<String>()
    if ((solBalance ?: 0.0) > 0.001) {
      heldMints.add("So11111111111111111111111111111111111111112")
    }
    walletTokens.forEach { token ->
      if (token.uiBalance > 0.0 && token.mintAddress.isNotBlank()) {
        heldMints.add(token.mintAddress)
      }
    }
    if (heldMints.isEmpty()) return emptyList()

    return pools.mapNotNull { pool ->
      val hasBase = pool.baseMint in heldMints
      val hasQuote = pool.quoteMint in heldMints
      if (!hasBase && !hasQuote) return@mapNotNull null
      val symbols = buildList {
        if (hasBase) add(pool.baseSymbol)
        if (hasQuote && pool.quoteSymbol != pool.baseSymbol) add(pool.quoteSymbol)
      }
      WalletMatchedPool(
        pool = pool,
        matchedSymbols = symbols,
        matchedBothSides = hasBase && hasQuote
      )
    }.sortedWith(
      compareByDescending<WalletMatchedPool> { it.matchedBothSides }
        .thenByDescending { it.pool.reserveUsd >= 20_000.0 }
        .thenByDescending { it.pool.healthScore * 0.6 + it.pool.dailyFeePer1kUsd.coerceAtMost(80.0) * 0.7 }
    )
  }

  /**
   * Computes the exact protocol-aware LP deposit split, DLMM bin shape weights, and pre-filled
   * Jupiter Ratio Prep Swap parameters for a candidate position in Range Lab.
   */
  fun calculateDepositPlan(
    pool: PoolOpportunity,
    minRatio: Double,
    maxRatio: Double,
    depositUsd: Double,
    dlmmShape: DlmmShape = DlmmShape.SPOT,
    walletBaseBalance: Double? = null,
    walletQuoteBalance: Double? = null
  ): LpDepositPlan {
    val safeDeposit = depositUsd.coerceAtLeast(10.0)
    val safeMin = minRatio.coerceAtLeast(1e-12)
    val safeMax = max(maxRatio, safeMin * 1.0005)
    val liveSpot = pool.pairRatio.takeIf { it.isFinite() && it > 0.0 } ?: safeMin
    val isSingleSidedAboveSpot = !pool.dexProtocol.isFullRangeAmm && liveSpot < safeMin
    val isSingleSidedBelowSpot = !pool.dexProtocol.isFullRangeAmm && liveSpot > safeMax
    val spot = liveSpot.coerceIn(safeMin, safeMax)

    // Estimate bin step from fee tier (Meteora/Saros typically pair 0.04% -> 4-10 bps, 0.2% -> 20 bps, 1% -> 80-100 bps)
    val binStepBps = when {
      pool.feeTierBps <= 5 -> 5
      pool.feeTierBps <= 15 -> 10
      pool.feeTierBps <= 30 -> 20
      pool.feeTierBps <= 100 -> 50
      else -> 100
    }
    val spanLog = ln(safeMax / safeMin).coerceAtLeast(1e-6)
    val stepLog = ln(1.0 + binStepBps / 10_000.0).coerceAtLeast(1e-6)
    val estimatedBins = (spanLog / stepLog).toInt().coerceIn(3, 69)

    // Build 25-bar visual bin distribution centered at the spot fraction (or anchored to edge for single-sided ranges)
    val barCount = 25
    val spotFrac = (ln(spot / safeMin) / spanLog).toFloat().coerceIn(0f, 1f)
    val anchorIdx = when {
      isSingleSidedAboveSpot -> 0
      isSingleSidedBelowSpot -> barCount - 1
      else -> (spotFrac * (barCount - 1)).toInt().coerceIn(1, barCount - 2)
    }

    val rawWeights = FloatArray(barCount) { i ->
      val distNorm = abs(i - anchorIdx).toFloat() / max(anchorIdx, barCount - 1 - anchorIdx).coerceAtLeast(1).toFloat()
      when (dlmmShape) {
        DlmmShape.SPOT -> 0.78f
        DlmmShape.CURVE -> {
          // Gaussian bell peaked around active bin (or entry edge for single-sided)
          val g = kotlin.math.exp(-3.4 * distNorm * distNorm).toFloat()
          (0.16f + 0.84f * g).coerceIn(0.16f, 1f)
        }
        DlmmShape.BID_ASK -> {
          // Inverted U — heavier near range edges to capture directional swings
          (0.22f + 0.78f * (distNorm * distNorm)).coerceIn(0.22f, 1f)
        }
      }
    }

    val binBars = (0 until barCount).map { i ->
      DlmmBinBar(
        index = i,
        weight = rawWeights[i],
        isActiveSpot = !isSingleSidedAboveSpot && !isSingleSidedBelowSpot && i == anchorIdx,
        isQuoteSide = when {
          isSingleSidedAboveSpot -> false
          isSingleSidedBelowSpot -> true
          else -> i < anchorIdx
        }
      )
    }

    // Compute exact Base / Quote USD split according to pool mechanism
    val (basePct, quotePct) = when {
      pool.dexProtocol.mechanism == PoolMechanism.FULL_RANGE_AMM -> 50 to 50
      isSingleSidedAboveSpot -> 100 to 0
      isSingleSidedBelowSpot -> 0 to 100
      pool.dexProtocol.mechanism == PoolMechanism.DLMM_BINS -> {
        var quoteSum = 0.0
        var baseSum = 0.0
        binBars.forEach { bar ->
          when {
            bar.isActiveSpot -> {
              quoteSum += bar.weight * 0.5
              baseSum += bar.weight * 0.5
            }
            bar.isQuoteSide -> quoteSum += bar.weight
            else -> baseSum += bar.weight
          }
        }
        val total = (quoteSum + baseSum).coerceAtLeast(1e-6)
        val bPct = ((baseSum / total) * 100.0).toInt().coerceIn(1, 99)
        bPct to (100 - bPct)
      }
      else -> {
        val eval = evaluatePosition(
          entryRatio = liveSpot,
          currentRatio = liveSpot,
          minRatio = safeMin,
          maxRatio = safeMax,
          depositUsd = safeDeposit,
          volume24hUsd = pool.volume24hUsd,
          reserveUsd = pool.reserveUsd,
          feeTierBps = pool.feeTierBps,
          isFullRangeAmm = false
        )
        eval.baseAllocationPct to eval.quoteAllocationPct
      }
    }

    val baseUsd = safeDeposit * (basePct / 100.0)
    val quoteUsd = safeDeposit * (quotePct / 100.0)
    val safeQuotePrice = pool.quotePriceUsd.takeIf { it.isFinite() && it > 1e-12 } ?: 1.0
    val derivedBasePrice = (liveSpot * safeQuotePrice).takeIf { it.isFinite() && it > 1e-12 }
    val safeBasePrice = pool.basePriceUsd.takeIf { it.isFinite() && it > 1e-12 } ?: derivedBasePrice ?: 1.0
    val baseTokensRequired = baseUsd / safeBasePrice
    val quoteTokensRequired = quoteUsd / safeQuotePrice

    val hasWallet = walletBaseBalance != null || walletQuoteBalance != null
    val heldBase = walletBaseBalance ?: 0.0
    val heldQuote = walletQuoteBalance ?: 0.0
    val baseDeficit = max(0.0, baseTokensRequired - heldBase)
    val quoteDeficit = max(0.0, quoteTokensRequired - heldQuote)
    val walletReady = hasWallet && baseDeficit <= baseTokensRequired * 0.03 && quoteDeficit <= quoteTokensRequired * 0.03

    // Decide optimal Jupiter prep swap direction + exact input amount
    val swapFromQuoteToBase: Boolean
    val swapAmountInputUnits: Double
    val swapHeadline: String

    if (hasWallet && !walletReady) {
      val baseDeficitUsd = baseDeficit * safeBasePrice
      val quoteDeficitUsd = quoteDeficit * safeQuotePrice
      if (baseDeficitUsd >= quoteDeficitUsd && baseDeficitUsd > 0.5) {
        // Need more base token -> swap quote into base
        swapFromQuoteToBase = true
        swapAmountInputUnits = (baseDeficitUsd / safeQuotePrice).coerceAtLeast(0.0001)
        swapHeadline = "Swap ${formatTokenUnits(swapAmountInputUnits)} ${pool.quoteSymbol} → ${pool.baseSymbol} to cover deficit"
      } else if (quoteDeficitUsd > 0.5) {
        // Need more quote token -> swap base into quote
        swapFromQuoteToBase = false
        swapAmountInputUnits = (quoteDeficitUsd / safeBasePrice).coerceAtLeast(0.0001)
        swapHeadline = "Swap ${formatTokenUnits(swapAmountInputUnits)} ${pool.baseSymbol} → ${pool.quoteSymbol} to cover deficit"
      } else {
        swapFromQuoteToBase = basePct > 0
        swapAmountInputUnits = if (swapFromQuoteToBase) {
          (baseUsd / safeQuotePrice).coerceAtLeast(0.0001)
        } else {
          (quoteUsd / safeBasePrice).coerceAtLeast(0.0001)
        }
        swapHeadline = if (swapFromQuoteToBase) {
          "Prep ${basePct}% ${pool.baseSymbol} side (${formatTokenUnits(swapAmountInputUnits)} ${pool.quoteSymbol} → ${pool.baseSymbol})"
        } else {
          "Prep ${quotePct}% ${pool.quoteSymbol} side (${formatTokenUnits(swapAmountInputUnits)} ${pool.baseSymbol} → ${pool.quoteSymbol})"
        }
      }
    } else if (basePct == 0) {
      // Single-sided 100% Quote range: swap Base -> Quote if prepping
      swapFromQuoteToBase = false
      swapAmountInputUnits = (quoteUsd / safeBasePrice).coerceAtLeast(0.0001)
      swapHeadline = if (walletReady) {
        "Wallet covers this 100% ${pool.quoteSymbol} single-sided range"
      } else {
        "Single-sided: prep 100% ${pool.quoteSymbol} (${formatTokenUnits(swapAmountInputUnits)} ${pool.baseSymbol} → ${pool.quoteSymbol})"
      }
    } else {
      // Wallet not connected (or already balanced): pre-fill swapping Quote -> Base for the exact Base side
      swapFromQuoteToBase = true
      swapAmountInputUnits = (baseUsd / safeQuotePrice).coerceAtLeast(0.0001)
      swapHeadline = when {
        walletReady && quotePct == 0 -> "Wallet covers this 100% ${pool.baseSymbol} single-sided range"
        walletReady -> "Wallet already covers this ${basePct}/${quotePct} split"
        quotePct == 0 -> "Single-sided: prep 100% ${pool.baseSymbol} (${formatTokenUnits(swapAmountInputUnits)} ${pool.quoteSymbol} → ${pool.baseSymbol})"
        else -> "Prep ${basePct}% ${pool.baseSymbol} side (${formatTokenUnits(swapAmountInputUnits)} ${pool.quoteSymbol} → ${pool.baseSymbol})"
      }
    }

    val inMint = if (swapFromQuoteToBase) pool.quoteMint else pool.baseMint
    val outMint = if (swapFromQuoteToBase) pool.baseMint else pool.quoteMint
    val inSym = if (swapFromQuoteToBase) pool.quoteSymbol else pool.baseSymbol
    val outSym = if (swapFromQuoteToBase) pool.baseSymbol else pool.quoteSymbol
    val inDec = if (swapFromQuoteToBase) pool.quoteDecimals else pool.baseDecimals
    val outDec = if (swapFromQuoteToBase) pool.baseDecimals else pool.quoteDecimals

    return LpDepositPlan(
      basePct = basePct,
      quotePct = quotePct,
      baseUsd = baseUsd,
      quoteUsd = quoteUsd,
      baseTokensRequired = baseTokensRequired,
      quoteTokensRequired = quoteTokensRequired,
      estimatedBinCount = estimatedBins,
      binStepBps = binStepBps,
      binBars = binBars,
      walletBaseBalance = walletBaseBalance,
      walletQuoteBalance = walletQuoteBalance,
      walletReadyForBothSides = walletReady,
      recommendedSwapInputMint = inMint,
      recommendedSwapOutputMint = outMint,
      recommendedSwapInputSymbol = inSym,
      recommendedSwapOutputSymbol = outSym,
      recommendedSwapInputDecimals = inDec,
      recommendedSwapOutputDecimals = outDec,
      recommendedSwapAmountUi = formatTokenUnits(swapAmountInputUnits),
      recommendedSwapHeadline = swapHeadline
    )
  }

  private fun formatTokenUnits(amount: Double): String {
    if (!amount.isFinite() || amount <= 0.0) return "0.01"
    val scale = when {
      amount >= 1_000.0 -> 2
      amount >= 10.0 -> 3
      amount >= 0.1 -> 4
      else -> 6
    }
    return java.math.BigDecimal.valueOf(amount)
      .setScale(scale, java.math.RoundingMode.DOWN)
      .stripTrailingZeros()
      .toPlainString()
  }
}
