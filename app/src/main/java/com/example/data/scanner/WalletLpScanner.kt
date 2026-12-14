package com.example.data.scanner

import com.example.data.coingecko.CoinGeckoClient
import com.example.domain.DexProtocol
import com.example.domain.PoolOpportunity
import com.example.solana.Base58
import com.example.solana.SolanaPda
import com.example.solana.SolanaRpcClient
import java.math.BigInteger
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

data class DiscoveredLpPosition(
  val positionAddress: String,
  val poolAddress: String,
  val dexProtocol: DexProtocol,
  val dexId: String,
  val pairName: String,
  val baseSymbol: String,
  val quoteSymbol: String,
  val baseMint: String,
  val quoteMint: String,
  val baseDecimals: Int,
  val quoteDecimals: Int,
  val baseImageUrl: String?,
  val quoteImageUrl: String?,
  val currentRatio: Double,
  val minPairRatio: Double,
  val maxPairRatio: Double,
  val estimatedDepositUsd: Double,
  val unclaimedFeesUsd: Double?,
  val feeTierBps: Int,
  val reserveUsd: Double,
  val volume24hUsd: Double,
  val isOutOfRange: Boolean,
  val createdAtMillis: Long,
  val sourceLabel: String
)

data class WalletLpScanResult(
  val walletAddress: String,
  val positions: List<DiscoveredLpPosition>,
  val scannedProtocols: List<String>,
  val warnings: List<String> = emptyList()
)

/**
 * Multi-protocol read-only Solana LP Position scanner.
 *
 * Combines:
 * 1. Meteora DLMM public Data API (`dlmm.datapi.meteora.ag`) — exact bin price bounds & PnL.
 * 2. Meteora DAMM v2 public Data API (`damm-v2.datapi.meteora.ag`) — exact open positions & deposits.
 * 3. Direct on-chain Solana RPC Position NFT discovery for Orca Whirlpools and Raydium CLMM
 *    using PDA derivation (`["position", nftMint]`) + batched `getMultipleAccounts` (no heavy `getProgramAccounts`).
 * 4. CoinGecko live pool enrichment for real-time ratio, TVL, 24h volume, decimals, and token logos.
 */
class WalletLpScanner(
  private val rpcClient: SolanaRpcClient,
  private val coinGeckoClient: CoinGeckoClient,
  private val httpClient: OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(12, TimeUnit.SECONDS)
    .readTimeout(15, TimeUnit.SECONDS)
    .build()
) {
  companion object {
    private const val METEORA_DLMM_API = "https://dlmm.datapi.meteora.ag"
    private const val METEORA_DAMM_V2_API = "https://damm-v2.datapi.meteora.ag"
    const val ORCA_WHIRLPOOL_PROGRAM = "whirLbMiicVdio4qvUfM5KAg6Ct8VwpYzGff3uctyCc"
    const val RAYDIUM_CLMM_PROGRAM = "CAMMCzo5YL8w4VFF8KVHrK22GGUsp5VTaW7grrKgrWqK"
    private val POSITION_SEED = "position".toByteArray(Charsets.UTF_8)
  }

  private data class RawCandidate(
    val positionAddress: String,
    val poolAddress: String,
    val dexProtocol: DexProtocol,
    val dexId: String,
    val pairNameHint: String? = null,
    val baseSymbolHint: String? = null,
    val quoteSymbolHint: String? = null,
    val baseMintHint: String? = null,
    val quoteMintHint: String? = null,
    val baseDecimalsHint: Int? = null,
    val quoteDecimalsHint: Int? = null,
    val baseIconHint: String? = null,
    val quoteIconHint: String? = null,
    val feeTierBpsHint: Int? = null,
    val currentRatioHint: Double? = null,
    val minPriceHint: Double? = null,
    val maxPriceHint: Double? = null,
    val tickLower: Int? = null,
    val tickUpper: Int? = null,
    val liquidity: BigInteger? = null,
    val depositUsdHint: Double? = null,
    val unclaimedFeesUsd: Double? = null,
    val outOfRangeHint: Boolean? = null,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val sourceLabel: String
  )

  suspend fun scanWallet(
    walletAddress: String,
    rpcUrl: String,
    proxyBaseUrl: String
  ): Result<WalletLpScanResult> = withContext(Dispatchers.IO) {
    val cleanWallet = walletAddress.trim()
    if (!Base58.isValidSolanaPublicKey(cleanWallet)) {
      return@withContext Result.failure(IllegalArgumentException("Enter a valid Solana wallet address"))
    }

    val warnings = mutableListOf<String>()

    val (dlmmCandidates, dammCandidates, onChainCandidates) = coroutineScope {
      val dlmmDef = async { fetchMeteoraDlmmPositions(cleanWallet) }
      val dammDef = async { fetchMeteoraDammV2Positions(cleanWallet) }
      val onChainDef = async { scanOnChainPositionNfts(cleanWallet, rpcUrl) }

      val dlmm = dlmmDef.await().getOrElse {
        warnings.add("Meteora DLMM API unavailable")
        emptyList()
      }
      val damm = dammDef.await().getOrElse {
        warnings.add("Meteora DAMM v2 API unavailable")
        emptyList()
      }
      val onChain = onChainDef.await().getOrElse { err ->
        val reason = err.message?.takeIf { it.isNotBlank() }
          ?: "On-chain Orca/Raydium NFT scan unavailable on current RPC"
        warnings.add("Orca/Raydium scan skipped: $reason")
        emptyList()
      }
      Triple(dlmm, damm, onChain)
    }

    val allCandidates = dlmmCandidates + dammCandidates + onChainCandidates
    if (allCandidates.isEmpty()) {
      return@withContext Result.success(
        WalletLpScanResult(
          walletAddress = cleanWallet,
          positions = emptyList(),
          scannedProtocols = listOf("Meteora DLMM", "DAMM v2", "Raydium CLMM", "Orca"),
          warnings = warnings
        )
      )
    }

    // Batch-enrich all discovered pool addresses with live CoinGecko Onchain metrics
    val uniquePools = allCandidates.map { it.poolAddress }.distinct()
    val livePoolMap = coinGeckoClient.fetchPoolsByAddresses(
      poolAddresses = uniquePools,
      proxyBaseUrl = proxyBaseUrl,
      forceRefresh = false
    ).getOrDefault(emptyMap())

    val resolved = allCandidates.mapNotNull { cand ->
      resolveCandidate(cand, livePoolMap[cand.poolAddress])
    }.sortedByDescending { it.estimatedDepositUsd }

    Result.success(
      WalletLpScanResult(
        walletAddress = cleanWallet,
        positions = resolved,
        scannedProtocols = listOf("Meteora DLMM", "DAMM v2", "Raydium CLMM", "Orca"),
        warnings = warnings
      )
    )
  }

  private suspend fun fetchMeteoraDlmmPositions(wallet: String): Result<List<RawCandidate>> = coroutineScope {
    val encoded = URLEncoder.encode(wallet, "UTF-8")
    val portfolioJson = getJson("$METEORA_DLMM_API/portfolio/open?user=$encoded&page=1&page_size=20")
      .getOrElse { return@coroutineScope Result.failure(it) }

    val poolsArr = portfolioJson.optJSONArray("pools") ?: return@coroutineScope Result.success(emptyList())
    if (poolsArr.length() == 0) return@coroutineScope Result.success(emptyList())

    val deferreds = (0 until min(poolsArr.length(), 12)).map { idx ->
      async {
        val poolObj = poolsArr.optJSONObject(idx) ?: return@async emptyList<RawCandidate>()
        val poolAddress = poolObj.optString("poolAddress", "")
        if (poolAddress.isBlank()) return@async emptyList<RawCandidate>()

        val symX = poolObj.optString("tokenX", "TOKEN")
        val symY = poolObj.optString("tokenY", "SOL")
        val mintX = poolObj.optString("tokenXMint", "")
        val mintY = poolObj.optString("tokenYMint", "")
        val iconX = poolObj.optString("tokenXIcon", "").ifBlank { null }
        val iconY = poolObj.optString("tokenYIcon", "").ifBlank { null }
        val poolPrice = poolObj.optDouble("poolPrice", 0.0).takeIf { it > 0.0 }
        val balanceUsd = poolObj.optString("balances", "0").toDoubleOrNull()
          ?: poolObj.optString("totalDeposit", "0").toDoubleOrNull()
        val unclaimedUsd = poolObj.optString("unclaimedFees", "").toDoubleOrNull()
        val baseFeePct = poolObj.optDouble("baseFee", 0.25)
        val feeBps = (baseFeePct * 100.0).roundToInt().coerceIn(1, 500)
        val poolOutOfRange = if (poolObj.isNull("outOfRange")) null else poolObj.optBoolean("outOfRange")

        // Fetch per-position exact minPrice / maxPrice via Meteora's position PnL endpoint
        val pnlJson = getJson(
          "$METEORA_DLMM_API/positions/$poolAddress/pnl?user=$encoded&status=open&page=1&page_size=8"
        ).getOrNull()

        val posArr = pnlJson?.optJSONArray("positions")
        val openPositions = if (posArr != null) {
          (0 until posArr.length())
            .mapNotNull { posArr.optJSONObject(it) }
            .filter { !it.optBoolean("isClosed", false) }
        } else emptyList()

        if (openPositions.isNotEmpty()) {
          val openCount = openPositions.size.coerceAtLeast(1)
          openPositions.mapIndexed { pIdx, p ->
            val posAddr = p.optString("positionAddress", "").ifBlank { "${poolAddress}_$pIdx" }
            val minP = parseDoubleField(p, "minPrice")
            val maxP = parseDoubleField(p, "maxPrice")
            val activeP = parseDoubleField(p, "poolActivePrice") ?: poolPrice
            val createdSec = p.optLong("createdAt", 0L)
            val createdMs = if (createdSec > 1_000_000_000_000L) createdSec
              else if (createdSec > 0L) createdSec * 1000L
              else System.currentTimeMillis()
            val isOor = if (p.isNull("isOutOfRange")) poolOutOfRange else p.optBoolean("isOutOfRange")
            val perPosDeposit = balanceUsd?.let { it / openCount }

            RawCandidate(
              positionAddress = posAddr,
              poolAddress = poolAddress,
              dexProtocol = DexProtocol.METEORA,
              dexId = "meteora",
              pairNameHint = "$symX / $symY",
              baseSymbolHint = symX,
              quoteSymbolHint = symY,
              baseMintHint = mintX,
              quoteMintHint = mintY,
              baseIconHint = iconX,
              quoteIconHint = iconY,
              feeTierBpsHint = feeBps,
              currentRatioHint = activeP,
              minPriceHint = minP,
              maxPriceHint = maxP,
              depositUsdHint = perPosDeposit,
              unclaimedFeesUsd = unclaimedUsd?.let { it / openCount },
              outOfRangeHint = isOor,
              createdAtMillis = createdMs,
              sourceLabel = "Meteora DLMM API"
            )
          }
        } else {
          // Fallback to aggregated pool entry if PnL detail endpoint returned empty
          val firstPosAddr = poolObj.optJSONArray("listPositions")?.optString(0)?.takeIf { it.isNotBlank() }
            ?: poolAddress
          listOf(
            RawCandidate(
              positionAddress = firstPosAddr,
              poolAddress = poolAddress,
              dexProtocol = DexProtocol.METEORA,
              dexId = "meteora",
              pairNameHint = "$symX / $symY",
              baseSymbolHint = symX,
              quoteSymbolHint = symY,
              baseMintHint = mintX,
              quoteMintHint = mintY,
              baseIconHint = iconX,
              quoteIconHint = iconY,
              feeTierBpsHint = feeBps,
              currentRatioHint = poolPrice,
              depositUsdHint = balanceUsd,
              unclaimedFeesUsd = unclaimedUsd,
              outOfRangeHint = poolOutOfRange,
              sourceLabel = "Meteora DLMM API"
            )
          )
        }
      }
    }

    Result.success(deferreds.awaitAll().flatten())
  }

  private fun fetchMeteoraDammV2Positions(wallet: String): Result<List<RawCandidate>> {
    val encoded = URLEncoder.encode(wallet, "UTF-8")
    val root = getJson("$METEORA_DAMM_V2_API/wallets/$encoded/open_positions?limit=20")
      .getOrElse { return Result.failure(it) }

    val dataArr = root.optJSONArray("data") ?: return Result.success(emptyList())
    val out = buildList {
      for (i in 0 until dataArr.length()) {
        val item = dataArr.optJSONObject(i) ?: continue
        val poolAddr = item.optString("pool_address", "")
        if (poolAddr.isBlank()) continue
        val posAddr = item.optString("position_address", "").ifBlank { "${poolAddr}_damm_$i" }
        val tokenX = item.optJSONObject("token_x")
        val tokenY = item.optJSONObject("token_y")
        val symX = tokenX?.optString("symbol", "TOKEN").orEmpty().ifBlank { "TOKEN" }
        val symY = tokenY?.optString("symbol", "SOL").orEmpty().ifBlank { "SOL" }
        val poolName = item.optString("pool_name", "$symX / $symY").replace("-", " / ")
        val config = item.optJSONObject("pool_config")
        val minPrice = config?.let { parseDoubleField(it, "min_price") }
        val maxPrice = config?.let { parseDoubleField(it, "max_price") }
        val baseFeePct = config?.optDouble("base_fee_pct", 0.25) ?: 0.25
        val feeBps = (baseFeePct * 100.0).roundToInt().coerceIn(1, 500)
        val poolPrice = parseDoubleField(item, "pool_price")

        val curPos = item.optJSONObject("current_position")
        val curDep = curPos?.optJSONObject("current_deposits")
        val depUsd = ((curDep?.optDouble("amount_x_usd", 0.0) ?: 0.0) +
          (curDep?.optDouble("amount_y_usd", 0.0) ?: 0.0)).takeIf { it > 0.0 }
        val unFees = curPos?.optJSONObject("unclaimed_fees")
        val feesUsd = ((unFees?.optDouble("amount_x_usd", 0.0) ?: 0.0) +
          (unFees?.optDouble("amount_y_usd", 0.0) ?: 0.0)).takeIf { it > 0.0 }

        val createdSec = item.optLong("created_at", 0L)
        val createdMs = if (createdSec > 1_000_000_000_000L) createdSec
          else if (createdSec > 0L) createdSec * 1000L
          else System.currentTimeMillis()

        add(
          RawCandidate(
            positionAddress = posAddr,
            poolAddress = poolAddr,
            dexProtocol = DexProtocol.METEORA_DAMM,
            dexId = "meteora-damm-v2",
            pairNameHint = poolName,
            baseSymbolHint = symX,
            quoteSymbolHint = symY,
            baseMintHint = tokenX?.optString("address", ""),
            quoteMintHint = tokenY?.optString("address", ""),
            baseDecimalsHint = tokenX?.optInt("decimals", 6),
            quoteDecimalsHint = tokenY?.optInt("decimals", 6),
            baseIconHint = tokenX?.optString("icon", "")?.ifBlank { null },
            quoteIconHint = tokenY?.optString("icon", "")?.ifBlank { null },
            feeTierBpsHint = feeBps,
            currentRatioHint = poolPrice,
            minPriceHint = minPrice,
            maxPriceHint = maxPrice,
            depositUsdHint = depUsd,
            unclaimedFeesUsd = feesUsd,
            createdAtMillis = createdMs,
            sourceLabel = "Meteora DAMM v2 API"
          )
        )
      }
    }
    return Result.success(out)
  }

  private suspend fun scanOnChainPositionNfts(wallet: String, rpcUrl: String): Result<List<RawCandidate>> {
    val holdings = rpcClient.getTokenAccountsByOwner(wallet, rpcUrl)
      .getOrElse { return Result.failure(it) }

    // Position NFTs on Orca Whirlpools & Raydium CLMM are SPL / Token-2022 accounts with amount == "1" and decimals == 0
    val nftMints = holdings
      .filter { it.decimals == 0 && it.rawAmount == "1" && it.mintAddress.isNotBlank() }
      .map { it.mintAddress }
      .distinct()
      .take(45)

    if (nftMints.isEmpty()) return Result.success(emptyList())

    val pdaList = mutableListOf<String>()
    for (mint in nftMints) {
      val mintBytes = runCatching { Base58.decode(mint) }.getOrNull() ?: continue
      if (mintBytes.size != 32) continue
      SolanaPda.findProgramAddress(listOf(POSITION_SEED, mintBytes), ORCA_WHIRLPOOL_PROGRAM)
        ?.first?.let { pdaList.add(it) }
      SolanaPda.findProgramAddress(listOf(POSITION_SEED, mintBytes), RAYDIUM_CLMM_PROGRAM)
        ?.first?.let { pdaList.add(it) }
    }

    if (pdaList.isEmpty()) return Result.success(emptyList())

    val accounts = rpcClient.getMultipleAccounts(pdaList, rpcUrl)
      .getOrElse { return Result.failure(it) }

    val decoded = buildList {
      for ((pdaAddress, account) in accounts) {
        when (account.owner) {
          ORCA_WHIRLPOOL_PROGRAM -> {
            // Orca Whirlpool Position layout:
            // [0..7] discriminator | [8..39] whirlpool | [40..71] position_mint |
            // [72..87] liquidity (u128) | [88..91] tick_lower (i32) | [92..95] tick_upper (i32)
            if (account.data.size >= 96) {
              val liquidity = SolanaPda.readUInt128Le(account.data, 72)
              if (liquidity > BigInteger.ZERO) {
                val poolAddr = SolanaPda.readPubkeyBase58(account.data, 8)
                val tickLower = SolanaPda.readInt32Le(account.data, 88)
                val tickUpper = SolanaPda.readInt32Le(account.data, 92)
                add(
                  RawCandidate(
                    positionAddress = pdaAddress,
                    poolAddress = poolAddr,
                    dexProtocol = DexProtocol.ORCA,
                    dexId = "orca",
                    tickLower = tickLower,
                    tickUpper = tickUpper,
                    liquidity = liquidity,
                    sourceLabel = "On-chain Orca NFT"
                  )
                )
              }
            }
          }

          RAYDIUM_CLMM_PROGRAM -> {
            // Raydium CLMM PersonalPositionState layout:
            // [0..7] discriminator | [8] bump | [9..40] nft_mint | [41..72] pool_id |
            // [73..76] tick_lower (i32) | [77..80] tick_upper (i32) | [81..96] liquidity (u128)
            if (account.data.size >= 97) {
              val liquidity = SolanaPda.readUInt128Le(account.data, 81)
              if (liquidity > BigInteger.ZERO) {
                val poolAddr = SolanaPda.readPubkeyBase58(account.data, 41)
                val tickLower = SolanaPda.readInt32Le(account.data, 73)
                val tickUpper = SolanaPda.readInt32Le(account.data, 77)
                add(
                  RawCandidate(
                    positionAddress = pdaAddress,
                    poolAddress = poolAddr,
                    dexProtocol = DexProtocol.RAYDIUM,
                    dexId = "raydium-clmm",
                    tickLower = tickLower,
                    tickUpper = tickUpper,
                    liquidity = liquidity,
                    sourceLabel = "On-chain Raydium NFT"
                  )
                )
              }
            }
          }
        }
      }
    }

    return Result.success(decoded)
  }

  private fun resolveCandidate(cand: RawCandidate, livePool: PoolOpportunity?): DiscoveredLpPosition? {
    val baseSym = livePool?.baseSymbol ?: cand.baseSymbolHint ?: "TOKEN"
    val quoteSym = livePool?.quoteSymbol ?: cand.quoteSymbolHint ?: "SOL"
    val baseMint = livePool?.baseMint ?: cand.baseMintHint.orEmpty()
    val quoteMint = livePool?.quoteMint ?: cand.quoteMintHint.orEmpty()
    val baseDec = livePool?.baseDecimals ?: cand.baseDecimalsHint ?: 9
    val quoteDec = livePool?.quoteDecimals ?: cand.quoteDecimalsHint ?: 6
    val pairName = livePool?.name ?: cand.pairNameHint ?: "$baseSym / $quoteSym"
    val currentRatio = livePool?.pairRatio?.takeIf { it > 0.0 }
      ?: cand.currentRatioHint?.takeIf { it > 0.0 }
      ?: return null

    // Compute exact [minRatio, maxRatio] aligned to CoinGecko's currentRatio orientation
    val (minRatio, maxRatio) = resolveAlignedBounds(
      cand = cand,
      currentRatio = currentRatio,
      baseDec = baseDec,
      quoteDec = quoteDec
    )

    // Estimate USD value for on-chain Orca/Raydium positions if not given by Meteora API
    val depositUsd = cand.depositUsdHint?.takeIf { it > 0.0 }
      ?: estimateClmmDepositUsd(
        liquidity = cand.liquidity,
        tickLower = cand.tickLower,
        tickUpper = cand.tickUpper,
        livePool = livePool
      )
      ?: 500.0

    val outOfRange = cand.outOfRangeHint ?: (currentRatio < minRatio || currentRatio > maxRatio)

    return DiscoveredLpPosition(
      positionAddress = cand.positionAddress,
      poolAddress = cand.poolAddress,
      dexProtocol = livePool?.dexProtocol?.takeIf { it != DexProtocol.ALL } ?: cand.dexProtocol,
      dexId = livePool?.dexId ?: cand.dexId,
      pairName = pairName,
      baseSymbol = baseSym,
      quoteSymbol = quoteSym,
      baseMint = baseMint,
      quoteMint = quoteMint,
      baseDecimals = baseDec,
      quoteDecimals = quoteDec,
      baseImageUrl = livePool?.baseImageUrl ?: cand.baseIconHint,
      quoteImageUrl = livePool?.quoteImageUrl ?: cand.quoteIconHint,
      currentRatio = currentRatio,
      minPairRatio = minRatio,
      maxPairRatio = maxRatio,
      estimatedDepositUsd = depositUsd.coerceIn(1.0, 50_000_000.0),
      unclaimedFeesUsd = cand.unclaimedFeesUsd,
      feeTierBps = livePool?.feeTierBps ?: cand.feeTierBpsHint ?: cand.dexProtocol.defaultFeeBps,
      reserveUsd = livePool?.reserveUsd ?: 0.0,
      volume24hUsd = livePool?.volume24hUsd ?: 0.0,
      isOutOfRange = outOfRange,
      createdAtMillis = cand.createdAtMillis,
      sourceLabel = cand.sourceLabel
    )
  }

  private fun resolveAlignedBounds(
    cand: RawCandidate,
    currentRatio: Double,
    baseDec: Int,
    quoteDec: Int
  ): Pair<Double, Double> {
    // 1. Direct price bounds from Meteora DLMM / DAMM v2 API
    val rawMin = cand.minPriceHint?.takeIf { it.isFinite() && it > 0.0 }
    val rawMax = cand.maxPriceHint?.takeIf { it.isFinite() && it > 0.0 }
    if (rawMin != null && rawMax != null && rawMax > rawMin) {
      return alignOrientation(rawMin, rawMax, currentRatio)
    }

    // 2. Exact on-chain CLMM tick bounds from Orca / Raydium
    if (cand.tickLower != null && cand.tickUpper != null && cand.tickUpper > cand.tickLower) {
      val pLowDirect = SolanaPda.tickToHumanPrice(cand.tickLower, baseDec, quoteDec)
      val pHighDirect = SolanaPda.tickToHumanPrice(cand.tickUpper, baseDec, quoteDec)
      val pLowSwapped = SolanaPda.tickToHumanPrice(cand.tickLower, quoteDec, baseDec)
      val pHighSwapped = SolanaPda.tickToHumanPrice(cand.tickUpper, quoteDec, baseDec)

      val candidates = buildList {
        if (pLowDirect.isFinite() && pHighDirect.isFinite() && pLowDirect > 0.0 && pHighDirect > pLowDirect) {
          add(pLowDirect to pHighDirect)
        }
        if (pLowSwapped.isFinite() && pHighSwapped.isFinite() && pLowSwapped > 0.0 && pHighSwapped > pLowSwapped) {
          val invLow = 1.0 / pHighSwapped
          val invHigh = 1.0 / pLowSwapped
          if (invLow.isFinite() && invHigh.isFinite() && invHigh > invLow) {
            add(invLow to invHigh)
          }
        }
      }
      if (candidates.isNotEmpty()) {
        // Pick the orientation whose geometric midpoint is closest to CoinGecko's live pairRatio
        val best = candidates.minBy { (lo, hi) ->
          val mid = sqrt(lo * hi)
          abs(ln(mid / currentRatio))
        }
        return clampReasonableBounds(best.first, best.second, currentRatio)
      }
    }

    // Fallback: sensible ±15% guard around current ratio (e.g. full-range DAMM v2 pool)
    return (currentRatio * 0.85) to (currentRatio * 1.15)
  }

  private fun alignOrientation(lo: Double, hi: Double, currentRatio: Double): Pair<Double, Double> {
    val midDirect = sqrt(lo * hi)
    val invLo = 1.0 / hi
    val invHi = 1.0 / lo
    val midInv = sqrt(invLo * invHi)
    val chosen = if (abs(ln(midInv / currentRatio)) < abs(ln(midDirect / currentRatio))) {
      invLo to invHi
    } else {
      lo to hi
    }
    return clampReasonableBounds(chosen.first, chosen.second, currentRatio)
  }

  private fun clampReasonableBounds(lo: Double, hi: Double, currentRatio: Double): Pair<Double, Double> {
    // Full-range CLMM / DAMM v2 positions can have astronomical ticks like [1e-18, 1e+18];
    // normalize ultra-wide bounds so charts & range bars remain readable.
    val ratioSpan = hi / lo.coerceAtLeast(1e-18)
    if (!ratioSpan.isFinite() || ratioSpan > 10_000.0) {
      return (currentRatio * 0.5) to (currentRatio * 2.0)
    }
    val safeLo = lo.coerceAtLeast(1e-12)
    val safeHi = max(hi, safeLo * 1.0005)
    return safeLo to safeHi
  }

  private fun estimateClmmDepositUsd(
    liquidity: BigInteger?,
    tickLower: Int?,
    tickUpper: Int?,
    livePool: PoolOpportunity?
  ): Double? {
    if (liquidity == null || liquidity <= BigInteger.ZERO || tickLower == null || tickUpper == null || livePool == null) {
      return null
    }
    val l = liquidity.toDouble()
    if (!l.isFinite() || l <= 0.0) return null
    val sqrtPa = 1.0001.pow(tickLower / 2.0)
    val sqrtPb = 1.0001.pow(tickUpper / 2.0)
    if (!sqrtPa.isFinite() || !sqrtPb.isFinite() || sqrtPb <= sqrtPa) return null

    // Determine whether on-chain tokenA/tokenB matches CoinGecko's base/quote or is inverted
    val midTick = (tickLower + tickUpper) / 2.0
    val midDirect = 1.0001.pow(midTick) * 10.0.pow((livePool.baseDecimals - livePool.quoteDecimals).toDouble())
    val midSwappedRaw = 1.0001.pow(midTick) * 10.0.pow((livePool.quoteDecimals - livePool.baseDecimals).toDouble())
    val midSwappedInv = if (midSwappedRaw > 0.0) 1.0 / midSwappedRaw else Double.NaN

    val directDist = if (midDirect.isFinite() && midDirect > 0.0) abs(ln(midDirect / livePool.pairRatio)) else Double.MAX_VALUE
    val swappedDist = if (midSwappedInv.isFinite() && midSwappedInv > 0.0) abs(ln(midSwappedInv / livePool.pairRatio)) else Double.MAX_VALUE
    val isInverted = swappedDist < directDist

    val decA = if (isInverted) livePool.quoteDecimals else livePool.baseDecimals
    val decB = if (isInverted) livePool.baseDecimals else livePool.quoteDecimals
    val priceUsdA = if (isInverted) livePool.quotePriceUsd else livePool.basePriceUsd
    val priceUsdB = if (isInverted) livePool.basePriceUsd else livePool.quotePriceUsd
    val humanPriceAInB = if (isInverted) 1.0 / livePool.pairRatio.coerceAtLeast(1e-12) else livePool.pairRatio

    val rawPrice = humanPriceAInB / 10.0.pow((decA - decB).toDouble())
    val sqrtP = sqrt(rawPrice.coerceAtLeast(1e-18)).coerceIn(sqrtPa, sqrtPb)

    val rawAmtA = l * ((1.0 / sqrtP) - (1.0 / sqrtPb))
    val rawAmtB = l * (sqrtP - sqrtPa)

    val uiAmtA = rawAmtA / 10.0.pow(decA.toDouble())
    val uiAmtB = rawAmtB / 10.0.pow(decB.toDouble())

    val estUsd = (uiAmtA * priceUsdA) + (uiAmtB * priceUsdB)
    return estUsd.takeIf { it.isFinite() && it in 1.0..100_000_000.0 }
  }

  private fun getJson(url: String): Result<JSONObject> = runCatching {
    val req = Request.Builder()
      .url(url)
      .get()
      .header("Accept", "application/json")
      .header("User-Agent", "InRange-Solana-Seeker/1.0")
      .build()
    httpClient.newCall(req).execute().use { resp ->
      val body = resp.body?.string().orEmpty()
      if (!resp.isSuccessful) error("HTTP ${resp.code}")
      JSONObject(body)
    }
  }

  private fun parseDoubleField(obj: JSONObject, key: String): Double? {
    if (!obj.has(key) || obj.isNull(key)) return null
    val raw = obj.opt(key) ?: return null
    return when (raw) {
      is Number -> raw.toDouble()
      is String -> raw.toDoubleOrNull()
      else -> null
    }?.takeIf { it.isFinite() && it > 0.0 }
  }
}
