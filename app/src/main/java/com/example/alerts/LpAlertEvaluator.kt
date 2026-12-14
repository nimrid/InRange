package com.example.alerts

import android.content.Context
import com.example.data.coingecko.CoinGeckoClient
import com.example.data.local.AlertEventEntity
import com.example.data.local.LpPositionRepository
import com.example.data.local.TrackedPositionEntity
import com.example.domain.DexProtocol
import com.example.domain.LpMathEngine
import com.example.domain.PoolOpportunity
import com.example.domain.RangeStatus
import com.example.ui.components.LpFormat
import java.util.Locale

data class EvaluationSummary(
  val checkedCount: Int,
  val triggeredEvents: List<AlertEventEntity>,
  val updatedPools: Map<String, PoolOpportunity>,
  val errorMessage: String? = null
)

/**
 * Shared LP sentinel evaluator executed by both WorkManager background sweeps
 * and immediate user-initiated checks.
 */
class LpAlertEvaluator(
  private val context: Context,
  private val repository: LpPositionRepository,
  private val coinGeckoClient: CoinGeckoClient
) {
  companion object {
    private const val BACKGROUND_COOLDOWN_MS = 30 * 60 * 1000L
  }

  suspend fun evaluateAll(
    proxyBaseUrl: String,
    ignoreCooldown: Boolean
  ): EvaluationSummary {
    val enabled = repository.getEnabledPositionsOnce().filter { !it.isClosedOnChain }
    if (enabled.isEmpty()) {
      return EvaluationSummary(0, emptyList(), emptyMap())
    }

    val addresses = enabled.map { it.poolAddress }.distinct()
    val fetched = coinGeckoClient.fetchPoolsByAddresses(
      poolAddresses = addresses,
      proxyBaseUrl = proxyBaseUrl,
      forceRefresh = true
    )
    val poolMap = fetched.getOrElse { err ->
      return EvaluationSummary(
        checkedCount = 0,
        triggeredEvents = emptyList(),
        updatedPools = emptyMap(),
        errorMessage = err.localizedMessage ?: "Unable to fetch live pool prices"
      )
    }

    val now = System.currentTimeMillis()
    val fired = mutableListOf<AlertEventEntity>()

    for (pos in enabled) {
      val live = poolMap[pos.poolAddress] ?: continue
      repository.updateObservedMetrics(
        id = pos.id,
        ratio = live.pairRatio,
        reserveUsd = live.reserveUsd,
        volume24h = live.volume24hUsd,
        checkedAtMillis = now
      )

      val cooledDown = ignoreCooldown || (now - pos.lastTriggeredAtMillis) >= BACKGROUND_COOLDOWN_MS
      if (!cooledDown) continue

      val candidate = inspectPosition(pos, live, now)
      if (candidate != null) {
        val insertedId = repository.logAlert(candidate)
        repository.markPositionTriggered(pos.id, now)
        val persisted = candidate.copy(id = insertedId)
        fired.add(persisted)
        LpNotificationManager.postAlertNotification(context, persisted)
      }
    }

    return EvaluationSummary(
      checkedCount = enabled.size,
      triggeredEvents = fired,
      updatedPools = poolMap
    )
  }

  private fun inspectPosition(
    pos: TrackedPositionEntity,
    live: PoolOpportunity,
    now: Long
  ): AlertEventEntity? {
    val elapsedHours = ((now - pos.createdAtMillis).coerceAtLeast(60_000L)) / 3_600_000.0
    val isFullRangeAmm = DexProtocol.fromDexId(pos.dexId).isFullRangeAmm
    val eval = LpMathEngine.evaluatePosition(
      entryRatio = pos.entryPairRatio,
      currentRatio = live.pairRatio,
      minRatio = pos.minPairRatio,
      maxRatio = pos.maxPairRatio,
      depositUsd = pos.depositUsd,
      volume24hUsd = live.volume24hUsd,
      reserveUsd = live.reserveUsd,
      feeTierBps = pos.feeTierBps,
      elapsedHours = elapsedHours,
      nearEdgeBufferPct = pos.nearEdgeBufferPct,
      isFullRangeAmm = isFullRangeAmm
    )

    fun fmtRatio(v: Double): String = LpFormat.ratio(v)
    val watchPrefix = if (pos.isWatchlist) "[Watch] " else ""

    return when {
      eval.status == RangeStatus.OUT_OF_RANGE_HIGH -> AlertEventEntity(
        positionId = pos.id,
        poolAddress = pos.poolAddress,
        pairName = pos.pairName,
        dexId = pos.dexId,
        baseMint = pos.baseMint,
        quoteMint = pos.quoteMint,
        severity = if (pos.isWatchlist) "WARNING" else "CRITICAL",
        alertType = "OUT_OF_RANGE_HIGH",
        headline = "$watchPrefix${if (isFullRangeAmm) "${pos.pairName} crossed upper alert" else "${pos.pairName} exited upper range"}",
        detail = if (isFullRangeAmm) {
          "Live ratio ${fmtRatio(live.pairRatio)} rose above your ${fmtRatio(pos.maxPairRatio)} alert bound. Full-range LP stays 50/50 and keeps earning fees."
        } else {
          "Live ratio ${fmtRatio(live.pairRatio)} broke above ${fmtRatio(pos.maxPairRatio)}. Position is 100% ${pos.quoteSymbol} and earning $0 fees."
        },
        triggeredAtMillis = now
      )

      eval.status == RangeStatus.OUT_OF_RANGE_LOW -> AlertEventEntity(
        positionId = pos.id,
        poolAddress = pos.poolAddress,
        pairName = pos.pairName,
        dexId = pos.dexId,
        baseMint = pos.baseMint,
        quoteMint = pos.quoteMint,
        severity = if (pos.isWatchlist) "WARNING" else "CRITICAL",
        alertType = "OUT_OF_RANGE_LOW",
        headline = "$watchPrefix${if (isFullRangeAmm) "${pos.pairName} crossed lower alert" else "${pos.pairName} dropped below range"}",
        detail = if (isFullRangeAmm) {
          "Live ratio ${fmtRatio(live.pairRatio)} fell below your ${fmtRatio(pos.minPairRatio)} alert bound. Full-range LP stays 50/50 and keeps earning fees."
        } else {
          "Live ratio ${fmtRatio(live.pairRatio)} fell below ${fmtRatio(pos.minPairRatio)}. Position converted to 100% ${pos.baseSymbol}."
        },
        triggeredAtMillis = now
      )

      pos.minLiquidityFloorUsd > 0.0 && live.reserveUsd > 0.0 && live.reserveUsd < pos.minLiquidityFloorUsd -> AlertEventEntity(
        positionId = pos.id,
        poolAddress = pos.poolAddress,
        pairName = pos.pairName,
        dexId = pos.dexId,
        baseMint = pos.baseMint,
        quoteMint = pos.quoteMint,
        severity = "CRITICAL",
        alertType = "LIQUIDITY_DRAIN",
        headline = "$watchPrefix${pos.pairName} liquidity drop detected",
        detail = "Pool TVL fell to $${String.format(Locale.US, "%,.0f", live.reserveUsd)} (below your $${String.format(Locale.US, "%,.0f", pos.minLiquidityFloorUsd)} floor).",
        triggeredAtMillis = now
      )

      pos.maxIlAlertPct > 0.0 && eval.concentratedIlPct >= pos.maxIlAlertPct -> AlertEventEntity(
        positionId = pos.id,
        poolAddress = pos.poolAddress,
        pairName = pos.pairName,
        dexId = pos.dexId,
        baseMint = pos.baseMint,
        quoteMint = pos.quoteMint,
        severity = "WARNING",
        alertType = "IL_BREACH",
        headline = "$watchPrefix${pos.pairName} IL crossed ${String.format(Locale.US, "%.1f", eval.concentratedIlPct)}%",
        detail = "${if (isFullRangeAmm) "Full-range" else "Concentrated"} impermanent loss reached -$${String.format(Locale.US, "%.2f", eval.concentratedIlUsd)} on your $${String.format(Locale.US, "%,.0f", pos.depositUsd)} position.",
        triggeredAtMillis = now
      )

      eval.status == RangeStatus.NEAR_EDGE -> AlertEventEntity(
        positionId = pos.id,
        poolAddress = pos.poolAddress,
        pairName = pos.pairName,
        dexId = pos.dexId,
        baseMint = pos.baseMint,
        quoteMint = pos.quoteMint,
        severity = "WARNING",
        alertType = "NEAR_EDGE",
        headline = "$watchPrefix${if (isFullRangeAmm) "${pos.pairName} near alert bound" else "${pos.pairName} approaching range edge"}",
        detail = if (isFullRangeAmm) {
          "Only ${String.format(Locale.US, "%.1f", eval.distanceToNearestEdgePct)}% buffer left before hitting your custom price alert."
        } else {
          "Only ${String.format(Locale.US, "%.1f", eval.distanceToNearestEdgePct)}% buffer left before going out of range."
        },
        triggeredAtMillis = now
      )

      else -> null
    }
  }
}
