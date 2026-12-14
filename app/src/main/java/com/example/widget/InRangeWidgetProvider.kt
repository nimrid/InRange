package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import androidx.core.graphics.toColorInt
import com.example.MainActivity
import com.example.R
import com.example.alerts.LpNotificationManager
import com.example.data.coingecko.CoinGeckoClient
import com.example.data.local.InRangeDatabase
import com.example.data.local.LpPositionRepository
import com.example.domain.LpMathEngine
import com.example.domain.RangeStatus
import com.example.ui.components.LpFormat
import com.example.wallet.WalletSessionStore
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Native Android Home Screen Widget displaying the user's highest-priority tracked
 * Solana concentrated LP range with live CoinGecko price ratio, fee velocity, and
 * 1-tap Jupiter MWA rebalance deep-link.
 */
class InRangeWidgetProvider : AppWidgetProvider() {

  companion object {
    const val ACTION_REFRESH_WIDGET = "com.example.widget.ACTION_REFRESH_WIDGET"

    fun requestWidgetRefresh(context: Context) {
      val manager = AppWidgetManager.getInstance(context)
      val component = ComponentName(context, InRangeWidgetProvider::class.java)
      val ids = manager.getAppWidgetIds(component)
      if (ids.isEmpty()) return
      val intent = Intent(context, InRangeWidgetProvider::class.java).apply {
        action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
        putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
      }
      context.sendBroadcast(intent)
    }
  }

  override fun onUpdate(
    context: Context,
    appWidgetManager: AppWidgetManager,
    appWidgetIds: IntArray
  ) {
    refreshAllAsync(context, appWidgetManager, appWidgetIds)
  }

  override fun onReceive(context: Context, intent: Intent) {
    super.onReceive(context, intent)
    if (intent.action == ACTION_REFRESH_WIDGET) {
      val manager = AppWidgetManager.getInstance(context)
      val ids = manager.getAppWidgetIds(ComponentName(context, InRangeWidgetProvider::class.java))
      if (ids.isNotEmpty()) {
        refreshAllAsync(context, manager, ids)
      }
    }
  }

  private fun refreshAllAsync(
    context: Context,
    appWidgetManager: AppWidgetManager,
    appWidgetIds: IntArray
  ) {
    val pendingResult = goAsync()
    CoroutineScope(Dispatchers.IO).launch {
      try {
        val db = InRangeDatabase.getInstance(context)
        val repo = LpPositionRepository(db.dao())
        val allPositions = repo.getAllPositionsOnce()
        val positions = allPositions
          .filter { !it.isWatchlist && !it.isClosedOnChain }
          .ifEmpty { allPositions.filter { !it.isClosedOnChain } }
        val session = WalletSessionStore(context).getSessionOnce()
        val cgClient = CoinGeckoClient()

        val livePools = if (positions.isNotEmpty()) {
          cgClient.fetchPoolsByAddresses(
            poolAddresses = positions.map { it.poolAddress },
            proxyBaseUrl = session.effectiveProxyBaseUrl,
            forceRefresh = true
          ).getOrDefault(emptyMap())
        } else emptyMap()

        val now = System.currentTimeMillis()
        val evaluated = positions.map { entity ->
          val live = livePools[entity.poolAddress]
          val ratio = live?.pairRatio ?: entity.lastObservedRatio
          val reserve = live?.reserveUsd ?: entity.lastObservedReserveUsd
          val vol24h = live?.volume24hUsd ?: entity.lastObservedVolume24h
          val elapsedHrs = ((now - entity.createdAtMillis).coerceAtLeast(600_000L)) / 3_600_000.0
          val eval = LpMathEngine.evaluatePosition(
            entryRatio = entity.entryPairRatio,
            currentRatio = ratio,
            minRatio = entity.minPairRatio,
            maxRatio = entity.maxPairRatio,
            depositUsd = entity.depositUsd,
            volume24hUsd = vol24h,
            reserveUsd = reserve,
            feeTierBps = entity.feeTierBps,
            elapsedHours = elapsedHrs,
            nearEdgeBufferPct = entity.nearEdgeBufferPct,
            isFullRangeAmm = com.example.domain.DexProtocol.fromDexId(entity.dexId).isFullRangeAmm
          )
          Triple(entity, eval, ratio)
        }

        // Prioritize Out-of-Range > Near Edge > largest deposit
        val featured = evaluated.sortedWith(
          compareByDescending<Triple<com.example.data.local.TrackedPositionEntity, com.example.domain.RangeEvaluation, Double>> {
            when (it.second.status) {
              RangeStatus.OUT_OF_RANGE_HIGH, RangeStatus.OUT_OF_RANGE_LOW -> 3
              RangeStatus.NEAR_EDGE -> 2
              RangeStatus.IN_RANGE -> 1
            }
          }.thenByDescending { it.first.depositUsd }
        ).firstOrNull()

        val views = RemoteViews(context.packageName, R.layout.widget_inrange_heartbeat)

        // Open app intent
        val openIntent = Intent(context, MainActivity::class.java).apply {
          flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
          context,
          1001,
          openIntent,
          PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.widget_root, openPending)

        // Refresh broadcast intent
        val refreshIntent = Intent(context, InRangeWidgetProvider::class.java).apply {
          action = ACTION_REFRESH_WIDGET
        }
        val refreshPending = PendingIntent.getBroadcast(
          context,
          1002,
          refreshIntent,
          PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.widget_refresh_btn, refreshPending)

        if (featured == null) {
          views.setTextViewText(R.id.widget_status_pill, "READY")
          views.setTextColor(R.id.widget_status_pill, "#A0A7B8".toColorInt())
          views.setTextViewText(R.id.widget_pair_title, "Track a Solana LP range")
          views.setTextViewText(R.id.widget_subtitle, "9 Solana DEXs · Live LP Ranges")
          views.setTextViewText(R.id.widget_daily_fee, "—")
          views.setProgressBar(R.id.widget_range_progress, 100, 50, false)
          views.setTextViewText(R.id.widget_bounds_line, "Open InRange to arm your first pool")
          views.setTextViewText(R.id.widget_rebalance_btn, "Open")
          views.setOnClickPendingIntent(R.id.widget_rebalance_btn, openPending)
        } else {
          val (entity, eval, ratio) = featured
          val (statusLabel, statusHex) = when (eval.status) {
            RangeStatus.IN_RANGE -> "● IN RANGE" to "#00D67D"
            RangeStatus.NEAR_EDGE -> "● NEAR EDGE" to "#F5A524"
            RangeStatus.OUT_OF_RANGE_LOW -> "● OUT LOW" to "#F04438"
            RangeStatus.OUT_OF_RANGE_HIGH -> "● OUT HIGH" to "#F04438"
          }
          val progress = when (eval.status) {
            RangeStatus.OUT_OF_RANGE_LOW -> 3
            RangeStatus.OUT_OF_RANGE_HIGH -> 97
            else -> (eval.cursorFraction * 100f).toInt().coerceIn(5, 95)
          }

          val feeLabel = if (eval.estimatedDailyFeeUsd > 0.0) {
            "+$${String.format(Locale.US, "%.2f", eval.estimatedDailyFeeUsd)}/d"
          } else "$0.00/d"

          val countSuffix = if (evaluated.size > 1) " · +${evaluated.size - 1} more" else ""

          views.setTextViewText(R.id.widget_status_pill, statusLabel)
          views.setTextColor(R.id.widget_status_pill, statusHex.toColorInt())
          views.setTextViewText(R.id.widget_pair_title, entity.pairName)
          views.setTextViewText(
            R.id.widget_subtitle,
            "${entity.dexDisplayName} · ${eval.baseAllocationPct}/${eval.quoteAllocationPct} split$countSuffix"
          )
          views.setTextViewText(R.id.widget_daily_fee, feeLabel)
          views.setTextColor(
            R.id.widget_daily_fee,
            (if (eval.estimatedDailyFeeUsd > 0.0) "#00D67D" else "#F04438").toColorInt()
          )
          views.setProgressBar(R.id.widget_range_progress, 100, progress, false)
          views.setTextViewText(
            R.id.widget_bounds_line,
            "${fmtRatio(entity.minPairRatio)}  ·  Live ${fmtRatio(ratio)}  ·  ${fmtRatio(entity.maxPairRatio)}"
          )
          views.setTextViewText(R.id.widget_rebalance_btn, "Swap")

          val rebalanceIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(LpNotificationManager.EXTRA_REBALANCE_POOL, entity.poolAddress)
            putExtra(LpNotificationManager.EXTRA_PAIR_NAME, entity.pairName)
            putExtra(LpNotificationManager.EXTRA_BASE_MINT, entity.baseMint)
            putExtra(LpNotificationManager.EXTRA_QUOTE_MINT, entity.quoteMint)
            putExtra(LpNotificationManager.EXTRA_DEX_ID, entity.dexId)
          }
          val rebalancePending = PendingIntent.getActivity(
            context,
            (entity.poolAddress.hashCode() and 0x7FFFFFFF),
            rebalanceIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
          )
          views.setOnClickPendingIntent(R.id.widget_rebalance_btn, rebalancePending)
        }

        appWidgetIds.forEach { id ->
          appWidgetManager.updateAppWidget(id, views)
        }
      } catch (_: Exception) {
        // Degrade silently on widget refresh errors so the launcher widget never crashes.
      } finally {
        pendingResult.finish()
      }
    }
  }

  private fun fmtRatio(v: Double): String = LpFormat.ratio(v)
}
