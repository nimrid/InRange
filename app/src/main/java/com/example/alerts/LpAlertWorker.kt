package com.example.alerts

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.coingecko.CoinGeckoClient
import com.example.data.local.InRangeDatabase
import com.example.data.local.LpPositionRepository
import com.example.wallet.WalletSessionStore
import com.example.widget.InRangeWidgetProvider
import java.util.concurrent.TimeUnit

class LpAlertWorker(
  appContext: Context,
  workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

  override suspend fun doWork(): Result {
    val db = InRangeDatabase.getInstance(applicationContext)
    val repo = LpPositionRepository(db.dao())
    val session = WalletSessionStore(applicationContext).getSessionOnce()
    val evaluator = LpAlertEvaluator(
      context = applicationContext,
      repository = repo,
      coinGeckoClient = CoinGeckoClient()
    )

    val summary = evaluator.evaluateAll(
      proxyBaseUrl = session.effectiveProxyBaseUrl,
      ignoreCooldown = false
    )
    runCatching { InRangeWidgetProvider.requestWidgetRefresh(applicationContext) }
    return if (summary.errorMessage != null && summary.checkedCount == 0) {
      Result.retry()
    } else {
      Result.success()
    }
  }

  companion object {
    private const val UNIQUE_WORK_NAME = "inrange_lp_sentinel_periodic"

    fun schedule(context: Context, intervalMinutes: Int) {
      val safeInterval = intervalMinutes.coerceAtLeast(15).toLong()
      val constraints = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()

      val request = PeriodicWorkRequestBuilder<LpAlertWorker>(
        safeInterval,
        TimeUnit.MINUTES
      )
        .setConstraints(constraints)
        .build()

      WorkManager.getInstance(context).enqueueUniquePeriodicWork(
        UNIQUE_WORK_NAME,
        ExistingPeriodicWorkPolicy.UPDATE,
        request
      )
    }
  }
}
