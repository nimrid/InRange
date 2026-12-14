package com.example.data.coingecko

import com.example.domain.DexProtocol
import com.example.domain.PoolHealthTier
import com.example.domain.PoolOpportunity
import com.example.domain.ScreenerPreset
import com.example.ui.InRangeUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoinGeckoStreamAndParsersTest {

  @Test
  fun mapTimeframeToWsInterval_mapsAllRangeLabTimeframes() {
    assertEquals("15m", CoinGeckoWebSocketClient.mapTimeframeToWsInterval("minute"))
    assertEquals("1h", CoinGeckoWebSocketClient.mapTimeframeToWsInterval("hour"))
    assertEquals("1d", CoinGeckoWebSocketClient.mapTimeframeToWsInterval("day"))
    assertEquals("1h", CoinGeckoWebSocketClient.mapTimeframeToWsInterval("unknown"))
  }

  @Test
  fun parseIsoTimestampMillis_parsesUtcIsoStringsDeterministically() {
    val t1 = CoinGeckoClient.parseIsoTimestampMillis("2026-12-12T10:00:00Z")
    val t2 = CoinGeckoClient.parseIsoTimestampMillis("2026-12-12T10:05:00Z")
    val t3 = CoinGeckoClient.parseIsoTimestampMillis("2026-12-12T10:05:00.500Z")
    assertEquals(5 * 60 * 1000L, t2 - t1)
    assertEquals(500L, t3 - t2)
  }

  @Test
  fun parseWsMessage_returnsNullForBlankInput() {
    assertNull(CoinGeckoWebSocketClient.parseWsMessage(""))
    assertNull(CoinGeckoWebSocketClient.parseWsMessage("   "))
  }

  @Test
  fun screenerPresets_useSolanaCompatibleChecksAndDistinctSorts() {
    assertFalse(ScreenerPreset.ALL_LIVE.isQualityFiltered)
    assertNull(ScreenerPreset.ALL_LIVE.checksParam)

    val megafilterPresets = ScreenerPreset.entries.filter { it != ScreenerPreset.ALL_LIVE }
    assertEquals(4, megafilterPresets.size)
    // All 4 presets must have unique sort parameters and NEVER pass unsupported `no_honeypot` on Solana
    assertEquals(4, megafilterPresets.map { it.sortParam }.toSet().size)
    megafilterPresets.forEach { preset ->
      assertNotEquals("no_honeypot", preset.checksParam)
      assertTrue((preset.minReserveUsd ?: 0.0) >= 10_000.0)
      assertTrue(preset.sortParam.isNotBlank())
    }
    assertTrue(ScreenerPreset.SAFE_YIELD.isQualityFiltered)
    assertEquals("good_gt_score", ScreenerPreset.SAFE_YIELD.checksParam)
  }

  @Test
  fun filteredDiscoverPools_isolatesScreenerPresetAndNeverLeaksTopPools() {
    fun samplePool(addr: String, dex: DexProtocol, dexId: String = dex.defaultSlug) = PoolOpportunity(
      poolAddress = addr,
      dexId = dexId,
      dexProtocol = dex,
      name = "SOL / USDC",
      baseSymbol = "SOL",
      quoteSymbol = "USDC",
      baseMint = "So11111111111111111111111111111111111111112",
      quoteMint = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v",
      basePriceUsd = 150.0,
      quotePriceUsd = 1.0,
      pairRatio = 150.0,
      reserveUsd = 200_000.0,
      volume5mUsd = 5_000.0,
      volume1hUsd = 40_000.0,
      volume6hUsd = 180_000.0,
      volume24hUsd = 600_000.0,
      priceChange1hPct = 1.2,
      priceChange24hPct = 3.5,
      buysH1 = 40,
      sellsH1 = 30,
      buysH24 = 400,
      sellsH24 = 350,
      fdvUsd = null,
      feeTierBps = 25,
      volToTvlRatio = 3.0,
      dailyFeePer1kUsd = 7.5,
      buyPressurePct = 57,
      healthScore = 82,
      healthTier = PoolHealthTier.STRONG,
      healthVerdict = "Strong"
    )

    val topPool = samplePool("top_1", DexProtocol.METEORA)
    val hotPool = samplePool("hot_1", DexProtocol.ORCA)
    val otherDexPool = samplePool("other_1", DexProtocol.ALL, dexId = "lifinity-v2")

    // When Hot 1H is loading (screenerPools empty), must NOT leak topPool from discoverPools
    val loadingHot = InRangeUiState(
      selectedScreenerPreset = ScreenerPreset.TRENDING_1H,
      discoverPools = listOf(topPool),
      screenerPools = emptyList(),
      isLoadingScreener = true
    )
    assertTrue(loadingHot.filteredDiscoverPools.isEmpty())

    // When Hot 1H finishes, shows screenerPools exclusively
    val loadedHot = loadingHot.copy(screenerPools = listOf(hotPool), isLoadingScreener = false)
    assertEquals(listOf("hot_1"), loadedHot.filteredDiscoverPools.map { it.poolAddress })

    // Non-catalog Solana DEXs retain a clean display label instead of "All"
    assertEquals("Lifinity V2", otherDexPool.resolvedDexShortLabel)
  }

  @Test
  fun dexProtocol_supportsLiquidityEventsMatchesCoinGeckoSolanaCoverage() {
    assertTrue(DexProtocol.METEORA_DAMM.supportsLiquidityEvents)
    assertTrue(DexProtocol.PUMPSWAP.supportsLiquidityEvents)
    assertFalse(DexProtocol.METEORA.supportsLiquidityEvents)
    assertFalse(DexProtocol.RAYDIUM.supportsLiquidityEvents)
    assertFalse(DexProtocol.ORCA.supportsLiquidityEvents)
    assertFalse(DexProtocol.PANCAKESWAP.supportsLiquidityEvents)
    assertFalse(DexProtocol.BYREAL.supportsLiquidityEvents)
    assertFalse(DexProtocol.SAROS.supportsLiquidityEvents)
    assertFalse(DexProtocol.RAYDIUM_AMM.supportsLiquidityEvents)
  }

  @Test
  fun friendlyErrorMessages_hideRawPayloadsAndReturnPlainLanguage() {
    val noRoute = com.example.data.jupiter.JupiterSwapClient.friendlyHttpError(
      400,
      """{"errorCode":"NO_ROUTE","error":"Could not find any route"}""",
      isSwapBuild = false
    )
    assertFalse(noRoute.contains("{"))
    assertTrue(noRoute.contains("route", ignoreCase = true))

    val jup429 = com.example.data.jupiter.JupiterSwapClient.friendlyHttpError(429, "<html>Too Many Requests</html>", false)
    assertFalse(jup429.contains("<html"))
    assertTrue(jup429.contains("busy", ignoreCase = true))

    val jup503 = com.example.data.jupiter.JupiterSwapClient.friendlyHttpError(503, """{"error":"upstream failed"}""", true)
    assertFalse(jup503.contains("{"))
    assertTrue(jup503.contains("unavailable", ignoreCase = true))

    val rpc429 = com.example.solana.SolanaRpcClient.friendlyRpcHttpError(429)
    assertTrue(rpc429.contains("rate limit", ignoreCase = true))

    val rpc401 = com.example.solana.SolanaRpcClient.friendlyRpcHttpError(401)
    assertTrue(rpc401.contains("credentials", ignoreCase = true))

    val rpcOffline = com.example.solana.SolanaRpcClient.friendlyRpcException(java.net.UnknownHostException("rpc.example"))
    assertTrue(rpcOffline.contains("internet", ignoreCase = true))
  }

  @Test
  fun base58Validator_rejectsMalformedSolanaMintsAndAcceptsValidKeys() {
    assertTrue(com.example.solana.Base58.isValidSolanaPublicKey("So11111111111111111111111111111111111111112"))
    assertTrue(com.example.solana.Base58.isValidSolanaPublicKey("EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v"))
    assertFalse(com.example.solana.Base58.isValidSolanaPublicKey("not-a-mint&amount=1"))
    assertFalse(com.example.solana.Base58.isValidSolanaPublicKey(""))
  }

  @Test
  fun managedCloudflareProxy_defaultsOutOfTheBoxForRestWsAndSolanaRpc() {
    val expectedBase = "https://inrange-coingecko-proxy.aoki91460.workers.dev"
    assertEquals(expectedBase, CoinGeckoClient.resolveProxyBaseUrl(""))
    assertEquals(expectedBase, CoinGeckoClient.resolveProxyBaseUrl("   "))
    assertEquals(CoinGeckoTransportMode.BACKEND_PROXY, CoinGeckoClient().activeTransportMode(""))
    assertEquals(
      "wss://inrange-coingecko-proxy.aoki91460.workers.dev/ws",
      CoinGeckoWebSocketClient.wsEndpointForProxy("")
    )

    val mainnetSession = com.example.wallet.PersistedWalletSession()
    assertEquals(expectedBase, mainnetSession.effectiveProxyBaseUrl)
    assertEquals("$expectedBase/solana-rpc", mainnetSession.effectiveRpcUrl)

    val devnetSession = mainnetSession.copy(cluster = com.example.solana.SolanaCluster.DEVNET)
    assertEquals(com.example.solana.SolanaCluster.DEVNET.defaultRpcUrl, devnetSession.effectiveRpcUrl)
  }
}

