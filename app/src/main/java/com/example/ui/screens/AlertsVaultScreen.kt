package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.AlertEventEntity
import com.example.domain.DexProtocol
import com.example.solana.Base58
import com.example.ui.EnrichedPosition
import com.example.ui.InRangeUiState
import com.example.ui.components.LpFormat
import com.example.ui.components.MatteCard
import com.example.ui.components.SignalPill
import com.example.ui.components.dexTintColor
import com.example.ui.components.rangeStatusColors
import com.example.ui.components.rangeStatusLabel
import com.example.ui.theme.BoneWhite
import com.example.ui.theme.GraphiteElevated
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.HairlineSubtle
import com.example.ui.theme.MatteBlack
import com.example.ui.theme.MonoCaptionStyle
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.SignalAmberBg
import com.example.ui.theme.SignalGreen
import com.example.ui.theme.SignalGreenBg
import com.example.ui.theme.SignalRed
import com.example.ui.theme.SignalRedBg
import com.example.ui.theme.ZincMuted
import com.example.ui.theme.ZincSecondary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AlertsVaultScreen(
  uiState: InRangeUiState,
  onRequestNotificationPermission: () -> Unit,
  onCheckNow: () -> Unit,
  onSendTestAlert: () -> Unit,
  onTogglePositionAlert: (Long, Boolean) -> Unit,
  onDeletePosition: (Long) -> Unit,
  onOpenRebalanceForAlert: (AlertEventEntity) -> Unit,
  onClearAlertHistory: () -> Unit,
  onConnectMwa: () -> Unit,
  onSignInSiws: () -> Unit,
  onQuickSolUsdcSwap: () -> Unit,
  modifier: Modifier = Modifier
) {
  val timeFmt = remember { SimpleDateFormat("MMM d · HH:mm", Locale.US) }

  Box(
    modifier = modifier.fillMaxSize(),
    contentAlignment = Alignment.TopCenter
  ) {
    LazyColumn(
      modifier = Modifier
        .fillMaxSize()
        .widthIn(max = 680.dp),
      contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
      item(key = "alerts_header") {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "Alerts & Vault",
                style = MaterialTheme.typography.headlineMedium,
                color = BoneWhite
              )
              Text(
                text = "Background checks every ${uiState.session.pollIntervalMinutes}m",
                style = MaterialTheme.typography.bodySmall,
                color = ZincMuted
              )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              OutlinedButton(
                onClick = onSendTestAlert,
                modifier = Modifier
                  .height(42.dp)
                  .testTag("alerts_test_push_button"),
                shape = CircleShape,
                border = BorderStroke(1.dp, HairlineBorder),
                contentPadding = PaddingValues(horizontal = 12.dp)
              ) {
                Text(
                  text = "Test Push",
                  style = MaterialTheme.typography.labelMedium,
                  color = BoneWhite
                )
              }
              Button(
                onClick = onCheckNow,
                enabled = !uiState.isCheckingAlerts,
                modifier = Modifier
                  .height(42.dp)
                  .testTag("alerts_check_now_button"),
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                  containerColor = BoneWhite,
                  contentColor = MatteBlack
                ),
                contentPadding = PaddingValues(horizontal = 14.dp)
              ) {
                if (uiState.isCheckingAlerts) {
                  CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = MatteBlack
                  )
                } else {
                  Icon(
                    imageVector = Icons.Default.NotificationsActive,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                  )
                  Spacer(Modifier.width(5.dp))
                  Text(stringResource(R.string.action_check_now), fontWeight = FontWeight.SemiBold)
                }
              }
            }
          }
        }
      }

      if (!uiState.hasNotificationPermission) {
        item(key = "notif_permission_card") {
          MatteCard {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically
            ) {
              Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
              ) {
                Text(
                  text = "Turn on push notifications",
                  style = MaterialTheme.typography.titleSmall,
                  color = BoneWhite
                )
                Text(
                  text = "Get woken up the moment price exits your LP range or pool TVL drops.",
                  style = MaterialTheme.typography.bodySmall,
                  color = ZincSecondary
                )
              }
              Spacer(Modifier.width(12.dp))
              Button(
                onClick = onRequestNotificationPermission,
                modifier = Modifier
                  .height(42.dp)
                  .testTag("enable_push_notifications_button"),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                  containerColor = SignalGreen,
                  contentColor = MatteBlack
                )
              ) {
                Text("Allow", fontWeight = FontWeight.Bold)
              }
            }
          }
        }
      }

      // Armed Guards section
      item(key = "armed_guards_title") {
        Text(
          text = "Armed Range Guards (${uiState.enrichedPositions.size})",
          style = MaterialTheme.typography.titleLarge,
          color = BoneWhite
        )
      }

      if (uiState.enrichedPositions.isEmpty()) {
        item(key = "no_guards") {
          MatteCard {
            Row(
              modifier = Modifier.padding(18.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
              Icon(
                imageVector = Icons.Default.NotificationsNone,
                contentDescription = null,
                tint = ZincMuted,
                modifier = Modifier.size(22.dp)
              )
              Text(
                text = "Open any pool on Discover and tap Track & Guard Range to arm background range & liquidity alerts.",
                style = MaterialTheme.typography.bodySmall,
                color = ZincSecondary
              )
            }
          }
        }
      } else {
        items(uiState.enrichedPositions, key = { "guard_${it.entity.id}" }) { pos ->
          ArmedGuardRow(
            position = pos,
            onToggle = { enabled -> onTogglePositionAlert(pos.entity.id, enabled) },
            onDelete = { onDeletePosition(pos.entity.id) }
          )
        }
      }

      // Triggered Alerts Timeline
      item(key = "triggered_header") {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Text(
            text = "Recent Alerts",
            style = MaterialTheme.typography.titleLarge,
            color = BoneWhite
          )
          if (uiState.alertEvents.isNotEmpty()) {
            TextButton(
              onClick = onClearAlertHistory,
              modifier = Modifier.testTag("clear_alerts_button")
            ) {
              Text("Clear", color = ZincMuted)
            }
          }
        }
      }

      if (uiState.alertEvents.isEmpty()) {
        item(key = "no_triggered_alerts") {
          MatteCard {
            Text(
              text = "No breaches detected yet. Triggered range exits, IL spikes, and TVL drain warnings appear here with one-tap Jupiter rebalance.",
              style = MaterialTheme.typography.bodySmall,
              color = ZincMuted,
              modifier = Modifier.padding(18.dp)
            )
          }
        }
      } else {
        items(uiState.alertEvents, key = { it.id }) { event ->
          TriggeredAlertCard(
            event = event,
            timestampLabel = timeFmt.format(Date(event.triggeredAtMillis)),
            onRebalance = { onOpenRebalanceForAlert(event) }
          )
        }
      }

      // MWA Wallet & Quick Rebalance Vault
      item(key = "vault_header") {
        Text(
          text = "Solana Wallet & Swap",
          style = MaterialTheme.typography.titleLarge,
          color = BoneWhite
        )
      }

      item(key = "mwa_vault_card") {
        MwaVaultCard(
          uiState = uiState,
          onConnectMwa = onConnectMwa,
          onSignInSiws = onSignInSiws,
          onQuickSwap = onQuickSolUsdcSwap
        )
      }

      item(key = "alerts_bottom_pad") {
        Spacer(Modifier.height(16.dp))
      }
    }
  }
}

@Composable
private fun ArmedGuardRow(
  position: EnrichedPosition,
  onToggle: (Boolean) -> Unit,
  onDelete: () -> Unit
) {
  val entity = position.entity
  val protocol = DexProtocol.fromDexId(entity.dexId)
  val (fg, bg) = rangeStatusColors(position.evaluation.status)

  MatteCard {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 14.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(4.dp)
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
          Text(
            text = entity.pairName,
            style = MaterialTheme.typography.titleSmall,
            color = BoneWhite,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
          )
          Box(
            modifier = Modifier
              .size(6.dp)
              .clip(CircleShape)
              .background(dexTintColor(protocol))
          )
          Text(
            text = protocol.shortTag,
            style = MaterialTheme.typography.labelSmall,
            color = ZincSecondary
          )
          SignalPill(
            text = rangeStatusLabel(position.evaluation.status),
            foreground = fg,
            background = bg
          )
        }
        Text(
          text = "Range ${LpFormat.ratio(entity.minPairRatio)} – ${LpFormat.ratio(entity.maxPairRatio)} · TVL floor ${LpFormat.usdCompact(entity.minLiquidityFloorUsd)}",
          style = MonoCaptionStyle,
          color = ZincMuted,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
      }

      Row(verticalAlignment = Alignment.CenterVertically) {
        Switch(
          checked = entity.alertsEnabled,
          onCheckedChange = onToggle,
          modifier = Modifier.testTag("guard_switch_${entity.id}"),
          colors = SwitchDefaults.colors(
            checkedThumbColor = MatteBlack,
            checkedTrackColor = SignalGreen,
            uncheckedThumbColor = ZincSecondary,
            uncheckedTrackColor = GraphiteElevated
          )
        )
        IconButton(
          onClick = onDelete,
          modifier = Modifier
            .size(48.dp)
            .testTag("delete_guard_${entity.id}")
        ) {
          Icon(
            imageVector = Icons.Default.DeleteOutline,
            contentDescription = stringResource(R.string.cd_delete_position),
            tint = ZincMuted,
            modifier = Modifier.size(20.dp)
          )
        }
      }
    }
  }
}

@Composable
private fun TriggeredAlertCard(
  event: AlertEventEntity,
  timestampLabel: String,
  onRebalance: () -> Unit
) {
  val isCritical = event.severity == "CRITICAL"
  val accent = if (isCritical) SignalRed else SignalAmber
  val accentBg = if (isCritical) SignalRedBg else SignalAmberBg

  MatteCard {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        SignalPill(
          text = if (isCritical) "Action Needed" else "Watch Closely",
          foreground = accent,
          background = accentBg,
          showDot = true
        )
        Text(
          text = timestampLabel,
          style = MaterialTheme.typography.labelSmall,
          color = ZincMuted
        )
      }

      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
          text = event.headline,
          style = MaterialTheme.typography.titleMedium,
          color = BoneWhite
        )
        Text(
          text = event.detail,
          style = MaterialTheme.typography.bodySmall,
          color = ZincSecondary
        )
      }

      Button(
        onClick = onRebalance,
        modifier = Modifier
          .fillMaxWidth()
          .height(44.dp)
          .testTag("alert_rebalance_${event.id}"),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
          containerColor = BoneWhite,
          contentColor = MatteBlack
        )
      ) {
        Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text("Rebalance ${event.pairName} via Jupiter", fontWeight = FontWeight.SemiBold)
      }
    }
  }
}

@Composable
private fun MwaVaultCard(
  uiState: InRangeUiState,
  onConnectMwa: () -> Unit,
  onSignInSiws: () -> Unit,
  onQuickSwap: () -> Unit
) {
  MatteCard {
    Column(
      modifier = Modifier.padding(18.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
      if (!uiState.isMwaConnected) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(
            text = "Connect Solana Mobile Wallet",
            style = MaterialTheme.typography.titleMedium,
            color = BoneWhite
          )
          Text(
            text = "Link Phantom, Solflare, Jupiter Mobile, or Seeker Seed Vault via MWA 2.0 to track USD balances and execute one-tap Jupiter rebalances.",
            style = MaterialTheme.typography.bodySmall,
            color = ZincSecondary
          )
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          Button(
            onClick = onConnectMwa,
            modifier = Modifier
              .weight(1f)
              .height(48.dp)
              .testTag("vault_connect_mwa_button"),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(
              containerColor = BoneWhite,
              contentColor = MatteBlack
            )
          ) {
            Icon(
              imageVector = Icons.Default.AccountBalanceWallet,
              contentDescription = null,
              modifier = Modifier.size(17.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text("Connect", fontWeight = FontWeight.Bold)
          }
          OutlinedButton(
            onClick = onSignInSiws,
            modifier = Modifier
              .weight(1f)
              .height(48.dp)
              .testTag("vault_siws_button"),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, HairlineBorder)
          ) {
            Icon(
              imageVector = Icons.Default.VerifiedUser,
              contentDescription = null,
              tint = BoneWhite,
              modifier = Modifier.size(17.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text("SIWS", color = BoneWhite)
          }
        }
      } else {
        val address = uiState.session.publicKeyBase58.orEmpty()
        val solUsd = if (uiState.solBalance != null && uiState.solPriceUsd != null) {
          uiState.solBalance * uiState.solPriceUsd
        } else null
        val totalPortfolioUsd = (solUsd ?: 0.0) + uiState.walletTokens.sumOf { it.valueUsd ?: 0.0 }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Column {
            Text(
              text = uiState.session.accountLabel?.takeIf { it.isNotBlank() } ?: "Connected Wallet",
              style = MaterialTheme.typography.titleMedium,
              color = BoneWhite
            )
            Text(
              text = Base58.shortenAddress(address, 6, 6),
              style = MonoCaptionStyle,
              color = ZincMuted
            )
          }
          if (totalPortfolioUsd > 0.0) {
            Text(
              text = LpFormat.usdCompact(totalPortfolioUsd),
              style = MaterialTheme.typography.titleLarge,
              color = BoneWhite
            )
          }
        }

        HorizontalDivider(color = HairlineSubtle)

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Text("SOL", style = MaterialTheme.typography.titleSmall, color = BoneWhite)
          Text(
            text = uiState.solBalance?.let {
              "${String.format(Locale.US, "%.4f", it)} SOL" +
                (solUsd?.let { u -> " · ${LpFormat.usdCompact(u)}" } ?: "")
            } ?: "Syncing...",
            style = MaterialTheme.typography.labelMedium,
            color = ZincSecondary
          )
        }

        uiState.walletTokens.take(5).forEach { token ->
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Text(
              text = token.symbol,
              style = MaterialTheme.typography.bodyMedium,
              color = BoneWhite
            )
            Text(
              text = "${String.format(Locale.US, "%.3f", token.uiBalance)}" +
                (token.valueUsd?.let { " · ${LpFormat.usdCompact(it)}" } ?: ""),
              style = MaterialTheme.typography.labelSmall,
              color = ZincSecondary
            )
          }
        }

        Button(
          onClick = onQuickSwap,
          modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .testTag("vault_jupiter_swap_button"),
          shape = RoundedCornerShape(12.dp),
          colors = ButtonDefaults.buttonColors(
            containerColor = BoneWhite,
            contentColor = MatteBlack
          )
        ) {
          Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(8.dp))
          Text("Swap SOL / USDC via Jupiter", fontWeight = FontWeight.Bold)
        }
      }
    }
  }
}
