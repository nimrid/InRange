package com.example.domain

import com.example.ui.components.LpFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LpMathAndHealthTest {

  @Test
  fun `evaluatePosition yields zero IL and balanced split at entry ratio`() {
    val eval = LpMathEngine.evaluatePosition(
      entryRatio = 100.0,
      currentRatio = 100.0,
      minRatio = 85.0,
      maxRatio = 115.0,
      depositUsd = 1000.0,
      volume24hUsd = 500_000.0,
      reserveUsd = 250_000.0,
      feeTierBps = 25,
      elapsedHours = 24.0
    )

    assertEquals(RangeStatus.IN_RANGE, eval.status)
    assertEquals(0.0, eval.concentratedIlPct, 0.001)
    assertEquals(0.0, eval.concentratedIlUsd, 0.01)
    assertTrue("Expected positive daily fee run-rate", eval.estimatedDailyFeeUsd > 0.0)
    assertTrue("Expected capital efficiency > 1x", eval.capitalEfficiencyMultiplier > 1.0)
    assertTrue("Expected balanced split near 50/50", eval.baseAllocationPct in 45..55)
  }

  @Test
  fun `evaluatePosition detects out-of-range high with 100 pct quote and zero active daily fees`() {
    val eval = LpMathEngine.evaluatePosition(
      entryRatio = 100.0,
      currentRatio = 130.0,
      minRatio = 85.0,
      maxRatio = 115.0,
      depositUsd = 1000.0,
      volume24hUsd = 500_000.0,
      reserveUsd = 250_000.0,
      feeTierBps = 25,
      elapsedHours = 24.0
    )

    assertEquals(RangeStatus.OUT_OF_RANGE_HIGH, eval.status)
    assertEquals(0, eval.baseAllocationPct)
    assertEquals(100, eval.quoteAllocationPct)
    assertEquals(0.0, eval.estimatedDailyFeeUsd, 0.0001)
    assertTrue("Expected concentrated IL > 0% when price exits high", eval.concentratedIlPct > 0.0)
  }

  @Test
  fun `evaluatePosition detects out-of-range low with 100 pct base allocation`() {
    val eval = LpMathEngine.evaluatePosition(
      entryRatio = 100.0,
      currentRatio = 70.0,
      minRatio = 85.0,
      maxRatio = 115.0,
      depositUsd = 1000.0,
      volume24hUsd = 500_000.0,
      reserveUsd = 250_000.0,
      feeTierBps = 25,
      elapsedHours = 24.0
    )

    assertEquals(RangeStatus.OUT_OF_RANGE_LOW, eval.status)
    assertEquals(100, eval.baseAllocationPct)
    assertEquals(0, eval.quoteAllocationPct)
    assertEquals(0.0, eval.estimatedDailyFeeUsd, 0.0001)
    assertTrue("Expected concentrated IL > 0% when price exits low", eval.concentratedIlPct > 0.0)
  }

  @Test
  fun `poolHealthScorer rewards deep active pool and flags thin liquidity`() {
    val strong = PoolHealthScorer.scorePool(
      reserveUsd = 650_000.0,
      volume24hUsd = 900_000.0,
      buysH1 = 120,
      sellsH1 = 110,
      priceChange24hPct = 4.5
    )
    assertEquals(PoolHealthTier.STRONG, strong.tier)
    assertTrue(strong.score >= 76)

    val thin = PoolHealthScorer.scorePool(
      reserveUsd = 12_000.0,
      volume24hUsd = 10_000.0,
      buysH1 = 8,
      sellsH1 = 42,
      priceChange24hPct = -36.0
    )
    assertEquals(PoolHealthTier.THIN, thin.tier)
    assertTrue(thin.score < 50)

    val whalePenalized = PoolHealthScorer.scorePool(
      reserveUsd = 650_000.0,
      volume24hUsd = 900_000.0,
      buysH1 = 120,
      sellsH1 = 110,
      priceChange24hPct = 4.5,
      analystIntel = TokenAnalystIntel(
        tokenAddress = "TestMint",
        holderGrowth7dPct = -8.0,
        top10ConcentrationPct = 68.0,
        verdictLine = "High whale concentration",
        isAnalystDataLoaded = true
      )
    )
    assertTrue("Expected whale concentration to reduce health score", whalePenalized.score < strong.score)
  }

  @Test
  fun `calculateTimeInRangeBacktest counts in-range and breakout candles accurately`() {
    val candles = listOf(
      OhlcvCandle(1L, 100.0, 102.0, 98.0, 100.0, 1000.0),
      OhlcvCandle(2L, 100.0, 108.0, 99.0, 107.0, 1000.0),
      OhlcvCandle(3L, 107.0, 125.0, 106.0, 122.0, 1000.0), // above 115
      OhlcvCandle(4L, 122.0, 126.0, 118.0, 120.0, 1000.0), // above 115
      OhlcvCandle(5L, 90.0, 95.0, 80.0, 82.0, 1000.0)      // below 85
    )

    val bt = LpMathEngine.calculateTimeInRangeBacktest(candles, minRatio = 85.0, maxRatio = 115.0)
    assertTrue(bt != null)
    assertEquals(40, bt!!.inRangePct)
    assertEquals(2, bt.inRangeCandles)
    assertEquals(2, bt.candlesAbove)
    assertEquals(1, bt.candlesBelow)
    assertEquals("2h above · 1h below", bt.summaryLabel)

    val minTf = LpMathEngine.calculateTimeInRangeBacktest(candles.take(4), minRatio = 85.0, maxRatio = 115.0, timeframe = "minute")
    assertEquals("30m above max", minTf!!.summaryLabel)

    val dayTf = LpMathEngine.calculateTimeInRangeBacktest(listOf(candles[0], candles[4]), minRatio = 85.0, maxRatio = 115.0, timeframe = "day")
    assertEquals("1d below min", dayTf!!.summaryLabel)

    val wickCandles = listOf(
      OhlcvCandle(1L, 100.0, 122.0, 95.0, 104.0, 1000.0), // close inside, high wicks above
      OhlcvCandle(2L, 104.0, 109.0, 79.0, 98.0, 1000.0),  // close inside, low wicks below
      OhlcvCandle(3L, 98.0, 105.0, 94.0, 101.0, 1000.0)   // clean inside
    )
    val wickBt = LpMathEngine.calculateTimeInRangeBacktest(wickCandles, minRatio = 85.0, maxRatio = 115.0)
    assertEquals(100, wickBt!!.inRangePct)
    assertEquals(2, wickBt.wickTestCandles)
    assertEquals("Closes held · 2 wick tests", wickBt.summaryLabel)

    val full = LpMathEngine.calculateTimeInRangeBacktest(candles, minRatio = 50.0, maxRatio = 200.0)
    assertEquals(100, full!!.inRangePct)
    assertEquals(0, full.wickTestCandles)
    assertEquals("Held inside bounds", full.summaryLabel)

    assertEquals(null, LpMathEngine.calculateTimeInRangeBacktest(emptyList(), 85.0, 115.0))
  }

  @Test
  fun `lpFormat ratio formats micro-cap prices with significant-digit subscript zeros`() {
    assertEquals("0.0₅2345", LpFormat.ratio(0.000002345))
    assertEquals("0.0₅1993", LpFormat.ratio(0.000001993))
    assertEquals("0.0₅2697", LpFormat.ratio(0.000002697))
    assertEquals("0.0₉4512", LpFormat.ratio(0.0000000004512))
    assertEquals("0.0₃5123", LpFormat.ratio(0.0005123))
    assertEquals("0.001000", LpFormat.ratio(0.00099999))
    assertEquals("1.2345", LpFormat.ratio(1.2345))
    assertEquals("—", LpFormat.ratio(0.0))
  }

  @Test
  fun `matchPoolsForWallet prioritizes both-sides-held pools and filters unrelated pairs`() {
    val solMint = "So11111111111111111111111111111111111111112"
    val usdcMint = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v"
    val jupMint = "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN"
    val bonkMint = "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263"

    fun samplePool(addr: String, base: String, quote: String, baseSym: String, quoteSym: String) = PoolOpportunity(
      poolAddress = addr,
      dexId = "meteora",
      dexProtocol = DexProtocol.METEORA,
      name = "$baseSym / $quoteSym",
      baseSymbol = baseSym,
      quoteSymbol = quoteSym,
      baseMint = base,
      quoteMint = quote,
      basePriceUsd = 100.0,
      quotePriceUsd = 1.0,
      pairRatio = 100.0,
      reserveUsd = 500_000.0,
      volume5mUsd = 10_000.0,
      volume1hUsd = 80_000.0,
      volume6hUsd = 300_000.0,
      volume24hUsd = 900_000.0,
      priceChange1hPct = 1.0,
      priceChange24hPct = 3.0,
      buysH1 = 50,
      sellsH1 = 40,
      buysH24 = 500,
      sellsH24 = 450,
      fdvUsd = null,
      feeTierBps = 25,
      volToTvlRatio = 1.8,
      dailyFeePer1kUsd = 6.5,
      buyPressurePct = 55,
      healthScore = 82,
      healthTier = PoolHealthTier.STRONG,
      healthVerdict = "Strong"
    )

    val solUsdc = samplePool("pool1", solMint, usdcMint, "SOL", "USDC")
    val jupSol = samplePool("pool2", jupMint, solMint, "JUP", "SOL")
    val bonkUsdt = samplePool("pool3", bonkMint, "Es9vMFrzaCERmJfrF4H2FYD4KCoNkY11McCe8BenwNYB", "BONK", "USDT")

    val matches = LpMathEngine.matchPoolsForWallet(
      pools = listOf(bonkUsdt, jupSol, solUsdc),
      solBalance = 2.5,
      walletTokens = listOf(
        PricedWalletToken(usdcMint, "USDC", 150.0, 1.0, 150.0)
      )
    )

    assertEquals(2, matches.size)
    assertEquals("pool1", matches[0].pool.poolAddress)
    assertTrue(matches[0].matchedBothSides)
    assertEquals(listOf("SOL", "USDC"), matches[0].matchedSymbols)
    assertEquals("pool2", matches[1].pool.poolAddress)
    assertTrue(!matches[1].matchedBothSides)
  }

  @Test
  fun `dexProtocol maps all 9 Solana CoinGecko slugs without collisions`() {
    assertEquals(DexProtocol.METEORA, DexProtocol.fromDexId("meteora"))
    assertEquals(DexProtocol.METEORA_DAMM, DexProtocol.fromDexId("meteora-damm-v2"))
    assertEquals(DexProtocol.RAYDIUM, DexProtocol.fromDexId("raydium-clmm"))
    assertEquals(DexProtocol.RAYDIUM_AMM, DexProtocol.fromDexId("raydium"))
    assertEquals(DexProtocol.ORCA, DexProtocol.fromDexId("orca"))
    assertEquals(DexProtocol.PANCAKESWAP, DexProtocol.fromDexId("pancakeswap-v3-solana"))
    assertEquals(DexProtocol.BYREAL, DexProtocol.fromDexId("byreal"))
    assertEquals(DexProtocol.SAROS, DexProtocol.fromDexId("saros-dlmm"))
    assertEquals(DexProtocol.PUMPSWAP, DexProtocol.fromDexId("pumpswap"))

    assertTrue(!DexProtocol.METEORA_DAMM.isFullRangeAmm)
    assertTrue(!DexProtocol.RAYDIUM.isFullRangeAmm)
    assertTrue(DexProtocol.PUMPSWAP.isFullRangeAmm)
    assertTrue(DexProtocol.RAYDIUM_AMM.isFullRangeAmm)
  }

  @Test
  fun `evaluatePosition for full-range AMM stays 50-50 and earns fees past custom alert bounds`() {
    val eval = LpMathEngine.evaluatePosition(
      entryRatio = 100.0,
      currentRatio = 150.0,
      minRatio = 85.0,
      maxRatio = 115.0,
      depositUsd = 1000.0,
      volume24hUsd = 500_000.0,
      reserveUsd = 250_000.0,
      feeTierBps = 25,
      elapsedHours = 24.0,
      isFullRangeAmm = true
    )

    assertEquals(RangeStatus.OUT_OF_RANGE_HIGH, eval.status)
    assertEquals(50, eval.baseAllocationPct)
    assertEquals(50, eval.quoteAllocationPct)
    assertEquals(1.0, eval.capitalEfficiencyMultiplier, 0.001)
    assertTrue("Full-range AMM should still earn active daily fees", eval.estimatedDailyFeeUsd > 0.0)
    // Constant-product IL for a 1.5x move is 1 - 2*sqrt(1.5)/2.5 ≈ 2.02%
    assertEquals(2.02, eval.concentratedIlPct, 0.1)
  }

  @Test
  fun `calculateDepositPlan adapts split for DLMM shapes, full-range AMM, and wallet deficit`() {
    val solMint = "So11111111111111111111111111111111111111112"
    val usdcMint = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v"

    fun mkPool(proto: DexProtocol) = PoolOpportunity(
      poolAddress = "pool_test",
      dexId = proto.defaultSlug,
      dexProtocol = proto,
      name = "SOL / USDC",
      baseSymbol = "SOL",
      quoteSymbol = "USDC",
      baseMint = solMint,
      quoteMint = usdcMint,
      baseDecimals = 9,
      quoteDecimals = 6,
      basePriceUsd = 100.0,
      quotePriceUsd = 1.0,
      pairRatio = 100.0,
      reserveUsd = 500_000.0,
      volume5mUsd = 10_000.0,
      volume1hUsd = 80_000.0,
      volume6hUsd = 300_000.0,
      volume24hUsd = 900_000.0,
      priceChange1hPct = 1.0,
      priceChange24hPct = 2.5,
      buysH1 = 50,
      sellsH1 = 45,
      buysH24 = 500,
      sellsH24 = 480,
      fdvUsd = null,
      feeTierBps = 20,
      volToTvlRatio = 1.8,
      dailyFeePer1kUsd = 5.0,
      buyPressurePct = 52,
      healthScore = 85,
      healthTier = PoolHealthTier.STRONG,
      healthVerdict = "Strong"
    )

    // Asymmetric DLMM range (-10% to +40%): more bins above spot => higher Base (SOL) allocation
    val dlmmPlan = LpMathEngine.calculateDepositPlan(
      pool = mkPool(DexProtocol.METEORA),
      minRatio = 90.0,
      maxRatio = 140.0,
      depositUsd = 1000.0,
      dlmmShape = DlmmShape.SPOT,
      walletBaseBalance = 12.0, // holds $1200 SOL, 0 USDC -> should recommend swapping SOL -> USDC
      walletQuoteBalance = 0.0
    )
    assertTrue("Expected >60% Base allocation when upside range is much wider", dlmmPlan.basePct > 60)
    assertEquals(100, dlmmPlan.basePct + dlmmPlan.quotePct)
    assertEquals(25, dlmmPlan.binBars.size)
    assertEquals(solMint, dlmmPlan.recommendedSwapInputMint)
    assertEquals(usdcMint, dlmmPlan.recommendedSwapOutputMint)
    assertTrue(!dlmmPlan.walletReadyForBothSides)

    // Curve shape should peak higher at spot than at outer edge
    val curvePlan = LpMathEngine.calculateDepositPlan(
      pool = mkPool(DexProtocol.METEORA),
      minRatio = 85.0,
      maxRatio = 115.0,
      depositUsd = 1000.0,
      dlmmShape = DlmmShape.CURVE
    )
    val spotBar = curvePlan.binBars.first { it.isActiveSpot }
    assertTrue(spotBar.weight > curvePlan.binBars.first().weight)

    // Full-range PumpSwap AMM stays strictly 50/50 even on asymmetric alert bounds
    val pumpPlan = LpMathEngine.calculateDepositPlan(
      pool = mkPool(DexProtocol.PUMPSWAP),
      minRatio = 90.0,
      maxRatio = 140.0,
      depositUsd = 1000.0,
      walletBaseBalance = 6.0,
      walletQuoteBalance = 600.0
    )
    assertEquals(50, pumpPlan.basePct)
    assertEquals(50, pumpPlan.quotePct)
    assertTrue(pumpPlan.walletReadyForBothSides)
  }

  @Test
  fun `estimateBalancedDailyFeePer1k rejects dust pools and caps below total pool daily fees`() {
    // Dead $1.33 TVL rug pool with $21.6k stale volume must return $0/d, never $2,500/d
    val dustFee = LpMathEngine.estimateBalancedDailyFeePer1k(
      volume24hUsd = 21_600.0,
      reserveUsd = 1.33,
      feeTierBps = 25
    )
    assertEquals(0.0, dustFee, 0.0001)

    // Thin $5k pool with $20k vol at 0.25% generates $50/day total pool fees; $1k LP share cannot exceed $50/d
    val thinFee = LpMathEngine.estimateBalancedDailyFeePer1k(
      volume24hUsd = 20_000.0,
      reserveUsd = 5_000.0,
      feeTierBps = 25
    )
    assertTrue("Expected realistic positive yield on $5k pool", thinFee > 5.0 && thinFee <= 50.0)
  }

  @Test
  fun `inferFeeTierBps rounds percentages without float truncation`() {
    assertEquals(29, LpMathEngine.inferFeeTierBps("SOL / USDC 0.29%", DexProtocol.ORCA))
    assertEquals(14, LpMathEngine.inferFeeTierBps("SOL / USDC 0.14%", DexProtocol.METEORA))
    assertEquals(25, LpMathEngine.inferFeeTierBps("SOL / USDC 0.25%", DexProtocol.RAYDIUM))
  }

  @Test
  fun `evaluatePosition zeroes daily fee estimate on sub-1k dust pools`() {
    val eval = LpMathEngine.evaluatePosition(
      entryRatio = 100.0,
      currentRatio = 100.0,
      minRatio = 85.0,
      maxRatio = 115.0,
      depositUsd = 1000.0,
      volume24hUsd = 20_000.0,
      reserveUsd = 450.0,
      feeTierBps = 25,
      elapsedHours = 24.0
    )
    assertEquals(0.0, eval.estimatedDailyFeeUsd, 0.0001)
  }

  @Test
  fun `calculateTimeInRangeBacktest filters out invalid NaN and non-positive candles`() {
    val candles = listOf(
      OhlcvCandle(1L, Double.NaN, 102.0, 98.0, Double.NaN, 1000.0),
      OhlcvCandle(2L, 0.0, 0.0, 0.0, 0.0, 1000.0),
      OhlcvCandle(3L, 100.0, 105.0, 96.0, 102.0, 1000.0),
      OhlcvCandle(4L, 102.0, 130.0, 101.0, 125.0, 1000.0)
    )
    val bt = LpMathEngine.calculateTimeInRangeBacktest(candles, minRatio = 85.0, maxRatio = 115.0)
    assertTrue(bt != null)
    assertEquals(2, bt!!.totalCandles)
    assertEquals(1, bt.inRangeCandles)
    assertEquals(50, bt.inRangePct)
  }

  @Test
  fun `calculateDepositPlan derives basePriceUsd from pairRatio when missing`() {
    val pool = PoolOpportunity(
      poolAddress = "pool_missing_base_usd",
      dexId = "meteora",
      dexProtocol = DexProtocol.METEORA,
      name = "SOL / USDC",
      baseSymbol = "SOL",
      quoteSymbol = "USDC",
      baseMint = "So11111111111111111111111111111111111111112",
      quoteMint = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v",
      basePriceUsd = 0.0, // missing USD feed for base token
      quotePriceUsd = 1.0,
      pairRatio = 150.0,
      reserveUsd = 500_000.0,
      volume5mUsd = 5_000.0,
      volume1hUsd = 50_000.0,
      volume6hUsd = 200_000.0,
      volume24hUsd = 600_000.0,
      priceChange1hPct = 0.5,
      priceChange24hPct = 1.2,
      buysH1 = 40,
      sellsH1 = 35,
      buysH24 = 400,
      sellsH24 = 380,
      fdvUsd = null,
      feeTierBps = 20,
      volToTvlRatio = 1.2,
      dailyFeePer1kUsd = 4.0,
      buyPressurePct = 53,
      healthScore = 82,
      healthTier = PoolHealthTier.STRONG,
      healthVerdict = "Strong"
    )
    val plan = LpMathEngine.calculateDepositPlan(
      pool = pool,
      minRatio = 130.0,
      maxRatio = 170.0,
      depositUsd = 1000.0
    )
    // At ~$150/SOL and ~$500 base leg, baseTokensRequired should be ~3.3 SOL, never ~500 SOL
    assertTrue("Expected derived baseTokensRequired near 3.3 SOL, got ${plan.baseTokensRequired}", plan.baseTokensRequired in 2.0..5.0)
  }

  @Test
  fun `poolHealthScorer penalizes security warnings and caps tier to caution`() {
    val clean = PoolHealthScorer.scorePool(
      reserveUsd = 900_000.0,
      volume24hUsd = 1_200_000.0,
      buysH1 = 150,
      sellsH1 = 140,
      priceChange24hPct = 2.0
    )
    assertEquals(PoolHealthTier.STRONG, clean.tier)

    val flagged = PoolHealthScorer.scorePool(
      reserveUsd = 900_000.0,
      volume24hUsd = 1_200_000.0,
      buysH1 = 150,
      sellsH1 = 140,
      priceChange24hPct = 2.0,
      analystIntel = TokenAnalystIntel(
        tokenAddress = "FlaggedMint",
        hasSecurityWarning = true,
        verdictLine = "Security warning flagged",
        isAnalystDataLoaded = true
      )
    )
    assertTrue("Expected security warning to deduct >= 20 points", clean.score - flagged.score >= 20)
    assertTrue("Expected tier capped at CAUTION or THIN", flagged.tier == PoolHealthTier.CAUTION || flagged.tier == PoolHealthTier.THIN)
    assertTrue("Expected verdict to mention security flag", flagged.verdict.contains("security flag", ignoreCase = true))
  }

  @Test
  fun `lpFormat usdCompact formats zero and sub-cent amounts cleanly`() {
    assertEquals("$0.00", LpFormat.usdCompact(0.0))
    assertEquals("$0.50", LpFormat.usdCompact(0.5))
    assertEquals("$0.0025", LpFormat.usdCompact(0.0025))
    assertEquals("$12.34", LpFormat.usdCompact(12.34))
  }
}

