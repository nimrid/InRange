package com.example.alerts

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.AlertEventEntity

object LpNotificationManager {
  const val CHANNEL_ID = "inrange_lp_sentinel"
  const val EXTRA_REBALANCE_POOL = "extra_rebalance_pool"
  const val EXTRA_PAIR_NAME = "extra_pair_name"
  const val EXTRA_BASE_MINT = "extra_base_mint"
  const val EXTRA_QUOTE_MINT = "extra_quote_mint"
  const val EXTRA_DEX_ID = "extra_dex_id"

  fun ensureChannel(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val channel = NotificationChannel(
        CHANNEL_ID,
        "LP Range & Liquidity Alerts",
        NotificationManager.IMPORTANCE_HIGH
      ).apply {
        description = "Instant alerts when Solana LP positions near or exit range, suffer IL spikes, or see liquidity drains."
        enableVibration(true)
      }
      val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
      manager.createNotificationChannel(channel)
    }
  }

  fun hasNotificationPermission(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.POST_NOTIFICATIONS
      ) == PackageManager.PERMISSION_GRANTED
    } else {
      true
    }
  }

  fun postAlertNotification(context: Context, event: AlertEventEntity) {
    if (!hasNotificationPermission(context)) return
    ensureChannel(context)

    val intent = Intent(context, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
      putExtra(EXTRA_REBALANCE_POOL, event.poolAddress)
      putExtra(EXTRA_PAIR_NAME, event.pairName)
      putExtra(EXTRA_BASE_MINT, event.baseMint)
      putExtra(EXTRA_QUOTE_MINT, event.quoteMint)
      putExtra(EXTRA_DEX_ID, event.dexId)
    }

    val idSeed = "${event.positionId}:${event.alertType}:${event.poolAddress}"
    val requestCode = (idSeed.hashCode() and 0x7FFFFFFF).coerceAtLeast(1)
    val pendingIntent = PendingIntent.getActivity(
      context,
      requestCode,
      intent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    val isCritical = event.severity == "CRITICAL"
    val priority = if (isCritical) {
      NotificationCompat.PRIORITY_HIGH
    } else {
      NotificationCompat.PRIORITY_DEFAULT
    }
    val category = if (isCritical) {
      NotificationCompat.CATEGORY_ALARM
    } else {
      NotificationCompat.CATEGORY_STATUS
    }

    val notification = NotificationCompat.Builder(context, CHANNEL_ID)
      .setSmallIcon(R.drawable.ic_stat_inrange)
      .setContentTitle(event.headline)
      .setContentText(event.detail)
      .setStyle(NotificationCompat.BigTextStyle().bigText(event.detail))
      .setPriority(priority)
      .setCategory(category)
      .setAutoCancel(true)
      .setContentIntent(pendingIntent)
      .addAction(0, "Rebalance Swap", pendingIntent)
      .build()

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
      ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    ) {
      return
    }
    try {
      NotificationManagerCompat.from(context).notify(requestCode, notification)
    } catch (_: SecurityException) {
      // User revoked notification permission at runtime; ignore safely.
    }
  }
}
