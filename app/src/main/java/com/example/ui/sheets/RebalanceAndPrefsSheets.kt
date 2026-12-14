package com.example.ui.sheets

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.jupiter.JupiterSwapClient
import com.example.domain.DexProtocol
import com.example.solana.Base58
import com.example.ui.InRangeUiState
import com.example.ui.RebalanceSheetState
import com.example.ui.components.LpFormat
import com.example.ui.components.SignalPill
import com.example.ui.components.dexTintColor
import com.example.ui.theme.BoneWhite
import com.example.ui.theme.GraphiteElevated
import com.example.ui.theme.GraphiteSurface
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.HairlineSubtle
import com.example.ui.theme.MatteBlack
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.SignalAmberBg
import com.example.ui.theme.SignalGreen
import com.example.ui.theme.SignalGreenBg
import com.example.ui.theme.SignalRed
import com.example.ui.theme.SignalRedBg
import com.example.ui.theme.ZincMuted
import com.example.ui.theme.ZincSecondary
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RebalanceSwapSheet(
  state: RebalanceSheetState,
  isBusyMwa: Boolean,
  cluster: com.example.solana.SolanaCluster,
  onDismiss: () -> Unit,
  onAmountChange: (String) -> Unit,
  onApplyBalanceFraction: (Double) -> Unit,
  onFlipDirection: () -> Unit,
  onSlippageChange: (Int) -> Unit,
  onRefreshQuote: () -> Unit,
  onExecuteSwap: () -> Unit,
  onSwitchToMainnet: () -> Unit,
  onOpenExternalUrl: (String) -> Unit
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val protocol = DexProtocol.fromDexId(state.dexId)
  val outDecimals = state.outputDecimals

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = GraphiteSurface,
    contentColor = BoneWhite,
    dragHandle = {
      Box(
        modifier = Modifier
          .padding(top = 12.dp, bottom = 6.dp)
          .width(38.dp)
          .height(4.dp)
          .clip(CircleShape)
          .background(HairlineBorder)
      )
    }
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .verticalScroll(rememberScrollState())
        .navigationBarsPadding()
        .padding(horizontal = 20.dp)
        .padding(bottom = 24.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
      // Header
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "Token Swap · Jupiter",
            style = MaterialTheme.typography.headlineSmall,
            color = BoneWhite
          )
          Spacer(Modifier.height(2.dp))
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            Text(
              text = state.pairName,
              style = MaterialTheme.typography.labelMedium,
              color = ZincSecondary
            )
            if (state.poolAddress.isNotBlank()) {
              SignalPill(
                text = protocol.shortTag,
                foreground = dexTintColor(protocol),
                background = GraphiteElevated
              )
            }
            SignalPill(
              text = "Wallet Spot",
              foreground = ZincSecondary,
              background = GraphiteElevated
            )
          }
        }
        IconButton(
          onClick = onDismiss,
          modifier = Modifier
            .size(48.dp)
            .testTag("rebalance_close_button")
        ) {
          Icon(
            imageVector = Icons.Default.Close,
            contentDescription = "Close Rebalance",
            tint = ZincSecondary
          )
        }
      }

      // Concise LP vs. Spot Swap clarification strip
      Surface(
        shape = RoundedCornerShape(12.dp),
        color = MatteBlack,
        border = BorderStroke(0.8.dp, HairlineSubtle),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("rebalance_workflow_note")
      ) {
        Text(
          text = if (state.poolAddress.isNotBlank()) {
            "Swaps spot tokens in your wallet to match your target split — does not deposit into the pool. Deposit or withdraw liquidity on ${protocol.shortTag} next."
          } else {
            "Executes a spot token swap via Jupiter directly inside your connected Solana wallet."
          },
          style = MaterialTheme.typography.labelSmall,
          color = ZincSecondary,
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
        )
      }

      // You Pay card
      Surface(
        shape = RoundedCornerShape(16.dp),
        color = MatteBlack,
        border = BorderStroke(1.dp, HairlineBorder),
        modifier = Modifier.fillMaxWidth()
      ) {
        Column(
          modifier = Modifier.padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Text(
              text = "You Pay",
              style = MaterialTheme.typography.labelSmall,
              color = ZincMuted
            )
            SignalPill(
              text = state.inputSymbol,
              foreground = BoneWhite,
              background = GraphiteElevated
            )
          }
          OutlinedTextField(
            value = state.amountInput,
            onValueChange = onAmountChange,
            singleLine = true,
            placeholder = { Text("0.00", color = ZincMuted) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            textStyle = MaterialTheme.typography.titleLarge.copy(color = BoneWhite),
            colors = OutlinedTextFieldDefaults.colors(
              focusedBorderColor = BoneWhite,
              unfocusedBorderColor = HairlineBorder,
              focusedContainerColor = GraphiteSurface,
              unfocusedContainerColor = GraphiteSurface,
              cursorColor = BoneWhite
            ),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
              .fillMaxWidth()
              .testTag("rebalance_amount_input")
          )
          state.inputWalletBalance?.let { bal ->
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically
            ) {
              Text(
                text = "Wallet: ${String.format(Locale.US, "%.4f", bal)} ${state.inputSymbol}",
                style = MaterialTheme.typography.labelSmall,
                color = ZincSecondary
              )
              if (bal > 0.0) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                  listOf("25%" to 0.25, "50%" to 0.50, "Max" to 1.0).forEach { (lbl, frac) ->
                    Surface(
                      shape = CircleShape,
                      color = GraphiteElevated,
                      border = BorderStroke(1.dp, HairlineBorder),
                      modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .height(34.dp)
                        .clip(CircleShape)
                        .clickable { onApplyBalanceFraction(frac) }
                    ) {
                      Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 11.dp)
                      ) {
                        Text(
                          text = lbl,
                          style = MaterialTheme.typography.labelSmall,
                          color = BoneWhite
                        )
                      }
                    }
                  }
                }
              }
            }
          }
        }
      }

      // Flip + Refresh Quote row
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        OutlinedButton(
          onClick = onFlipDirection,
          border = BorderStroke(1.dp, HairlineBorder),
          shape = CircleShape,
          modifier = Modifier
            .height(48.dp)
            .testTag("rebalance_flip_button")
        ) {
          Icon(
            imageVector = Icons.Default.SwapVert,
            contentDescription = "Flip pair",
            tint = BoneWhite,
            modifier = Modifier.size(17.dp)
          )
          Spacer(Modifier.width(6.dp))
          Text(
            text = "Flip",
            style = MaterialTheme.typography.labelMedium,
            color = BoneWhite
          )
        }

        OutlinedButton(
          onClick = onRefreshQuote,
          enabled = !state.isQuoting,
          border = BorderStroke(1.dp, HairlineBorder),
          shape = CircleShape,
          modifier = Modifier
            .height(48.dp)
            .testTag("rebalance_refresh_quote_button")
        ) {
          if (state.isQuoting) {
            CircularProgressIndicator(
              color = BoneWhite,
              strokeWidth = 1.8.dp,
              modifier = Modifier.size(14.dp)
            )
          } else {
            Icon(
              imageVector = Icons.Default.Refresh,
              contentDescription = "Refresh quote",
              tint = BoneWhite,
              modifier = Modifier.size(16.dp)
            )
          }
          Spacer(Modifier.width(6.dp))
          Text(
            text = if (state.isQuoting) "Quoting..." else "Get Quote",
            style = MaterialTheme.typography.labelMedium,
            color = BoneWhite
          )
        }
      }

      // You Receive card
      Surface(
        shape = RoundedCornerShape(16.dp),
        color = MatteBlack,
        border = BorderStroke(1.dp, HairlineBorder),
        modifier = Modifier.fillMaxWidth()
      ) {
        Column(
          modifier = Modifier.padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Text(
              text = "Estimated Receive",
              style = MaterialTheme.typography.labelSmall,
              color = ZincMuted
            )
            SignalPill(
              text = state.outputSymbol,
              foreground = SignalGreen,
              background = SignalGreenBg
            )
          }

          val formattedOut = state.quote?.let { q ->
            formatAtomicUnits(q.outAmountAtomic, outDecimals)
          } ?: "—"

          Text(
            text = "$formattedOut ${state.outputSymbol}",
            style = MaterialTheme.typography.headlineSmall,
            color = BoneWhite
          )

          state.quote?.let { q ->
            HorizontalDivider(color = HairlineSubtle)
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween
            ) {
              Text(
                text = "Route",
                style = MaterialTheme.typography.labelSmall,
                color = ZincMuted
              )
              Text(
                text = q.routeLabels.ifEmpty { listOf("Jupiter Auto") }.take(3).joinToString(" → "),
                style = MaterialTheme.typography.labelSmall,
                color = ZincSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
              )
            }
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween
            ) {
              Text(
                text = "Price Impact",
                style = MaterialTheme.typography.labelSmall,
                color = ZincMuted
              )
              val impactPct = q.priceImpactPct * 100.0
              Text(
                text = String.format(Locale.US, "%.2f%%", impactPct),
                style = MaterialTheme.typography.labelSmall,
                color = if (impactPct > 1.0) SignalAmber else SignalGreen
              )
            }
          }
        }
      }

      // Slippage pills
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text(
          text = "Max Slippage",
          style = MaterialTheme.typography.labelMedium,
          color = ZincSecondary
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          listOf(30 to "0.3%", 50 to "0.5%", 100 to "1.0%").forEach { (bps, label) ->
            val selected = state.slippageBps == bps
            Surface(
              shape = CircleShape,
              color = if (selected) BoneWhite else GraphiteElevated,
              border = if (selected) null else BorderStroke(1.dp, HairlineBorder),
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .height(36.dp)
                .clip(CircleShape)
                .clickable { onSlippageChange(bps) }
            ) {
              Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.padding(horizontal = 13.dp)
              ) {
                Text(
                  text = label,
                  style = MaterialTheme.typography.labelSmall,
                  color = if (selected) MatteBlack else ZincSecondary
                )
              }
            }
          }
        }
      }

      // Error callout
      state.quoteError?.let { err ->
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = SignalRedBg,
          border = BorderStroke(1.dp, SignalRed.copy(alpha = 0.45f)),
          modifier = Modifier.fillMaxWidth()
        ) {
          Text(
            text = err,
            style = MaterialTheme.typography.bodySmall,
            color = SignalRed,
            modifier = Modifier.padding(12.dp)
          )
        }
      }

      // Submitted tx confirmation + live RPC status
      state.lastTxSignature?.let { sig ->
        val failed = state.txConfirmationStatus?.contains("Failed", ignoreCase = true) == true
        val explorerSuffix = cluster.explorerClusterParam?.let { "?cluster=$it" }.orEmpty()
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = if (failed) SignalRedBg else SignalGreenBg,
          border = BorderStroke(1.dp, if (failed) SignalRed.copy(alpha = 0.45f) else SignalGreen.copy(alpha = 0.45f)),
          modifier = Modifier.fillMaxWidth()
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Row(
              modifier = Modifier.weight(1f),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = null,
                tint = if (failed) SignalRed else SignalGreen,
                modifier = Modifier.size(18.dp)
              )
              Column {
                Text(
                  text = state.txConfirmationStatus ?: "Sent ${Base58.shortenAddress(sig, 5, 5)}",
                  style = MaterialTheme.typography.labelMedium,
                  color = BoneWhite
                )
                Text(
                  text = Base58.shortenAddress(sig, 6, 6),
                  style = MaterialTheme.typography.labelSmall,
                  color = ZincSecondary
                )
              }
            }
            TextButton(onClick = { onOpenExternalUrl("https://solscan.io/tx/$sig$explorerSuffix") }) {
              Text(
                text = "Solscan",
                style = MaterialTheme.typography.labelMedium,
                color = if (failed) SignalRed else SignalGreen
              )
            }
          }
        }
      }

      // Devnet guard: Jupiter Lite API routes Solana Mainnet liquidity only
      val isMainnet = cluster == com.example.solana.SolanaCluster.MAINNET
      if (!isMainnet) {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = GraphiteElevated,
          border = BorderStroke(1.dp, SignalAmber.copy(alpha = 0.55f)),
          modifier = Modifier.fillMaxWidth()
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Text(
              text = "Jupiter swaps execute on Mainnet only.",
              style = MaterialTheme.typography.bodySmall,
              color = SignalAmber,
              modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onSwitchToMainnet) {
              Text(
                text = "Switch to Mainnet",
                style = MaterialTheme.typography.labelMedium,
                color = BoneWhite
              )
            }
          }
        }
      }

      // Primary MWA Spot Swap CTA
      Button(
        onClick = onExecuteSwap,
        enabled = isMainnet && !isBusyMwa && !state.isQuoting && state.quote != null,
        colors = ButtonDefaults.buttonColors(
          containerColor = BoneWhite,
          contentColor = MatteBlack,
          disabledContainerColor = GraphiteElevated,
          disabledContentColor = ZincMuted
        ),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
          .fillMaxWidth()
          .height(52.dp)
          .testTag("execute_jupiter_swap_button")
      ) {
        Text(
          text = when {
            !isMainnet -> "Switch to Mainnet to Swap"
            isBusyMwa -> "Awaiting Wallet Signature..."
            else -> "Swap ${state.inputSymbol} → ${state.outputSymbol} in Wallet"
          },
          style = MaterialTheme.typography.labelLarge,
          fontWeight = FontWeight.SemiBold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
      }

      // Step 2: Deep-link directly to pool on DEX to deposit, withdraw, or re-open LP
      if (state.poolAddress.isNotBlank()) {
        OutlinedButton(
          onClick = { onOpenExternalUrl(protocol.poolDeepLinkUrl(state.poolAddress)) },
          border = BorderStroke(1.dp, HairlineBorder),
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .testTag("rebalance_open_dex_button")
        ) {
          Text(
            text = "Next · Manage LP on ${protocol.shortTag}",
            style = MaterialTheme.typography.labelLarge,
            color = BoneWhite,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
          )
          Spacer(Modifier.width(6.dp))
          Icon(
            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
            contentDescription = null,
            tint = ZincSecondary,
            modifier = Modifier.size(15.dp)
          )
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PreferencesSheet(
  uiState: InRangeUiState,
  onDismiss: () -> Unit,
  onSaveCluster: (com.example.solana.SolanaCluster) -> Unit,
  onSavePollInterval: (Int) -> Unit,
  onSaveDefaultDeposit: (Double) -> Unit,
  onRunDiagnostic: () -> Unit,
  onPinWidget: () -> Unit,
  onDisconnectWallet: () -> Unit
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val isDevnet = uiState.session.cluster == com.example.solana.SolanaCluster.DEVNET
  var showAdvancedNetwork by remember(isDevnet) { mutableStateOf(isDevnet) }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = GraphiteSurface,
    contentColor = BoneWhite,
    dragHandle = {
      Box(
        modifier = Modifier
          .padding(top = 12.dp, bottom = 6.dp)
          .width(38.dp)
          .height(4.dp)
          .clip(CircleShape)
          .background(HairlineBorder)
      )
    }
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .verticalScroll(rememberScrollState())
        .navigationBarsPadding()
        .padding(horizontal = 20.dp)
        .padding(bottom = 26.dp),
      verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text(
          text = "Preferences",
          style = MaterialTheme.typography.headlineSmall,
          color = BoneWhite
        )
        IconButton(
          onClick = onDismiss,
          modifier = Modifier
            .size(48.dp)
            .testTag("prefs_close_button")
        ) {
          Icon(
            imageVector = Icons.Default.Close,
            contentDescription = "Close Preferences",
            tint = ZincSecondary
          )
        }
      }

      // Background Alert Checks
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = "Alert Checks",
          style = MaterialTheme.typography.labelLarge,
          color = BoneWhite
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          listOf(15, 30, 60).forEach { mins ->
            val selected = uiState.session.pollIntervalMinutes == mins
            PrefChoicePill(
              label = "${mins}m",
              selected = selected,
              onClick = { onSavePollInterval(mins) },
              modifier = Modifier
                .weight(1f)
                .testTag("pref_poll_${mins}m")
            )
          }
        }
      }

      // Default Deposit Size (consistent crisp currency labels)
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = "Default Deposit",
          style = MaterialTheme.typography.labelLarge,
          color = BoneWhite
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          listOf(
            250.0 to "$250",
            500.0 to "$500",
            1000.0 to "$1K",
            5000.0 to "$5K"
          ).forEach { (amount, label) ->
            val selected = uiState.session.defaultDepositUsd.roundToInt() == amount.roundToInt()
            PrefChoicePill(
              label = label,
              selected = selected,
              onClick = { onSaveDefaultDeposit(amount) },
              modifier = Modifier
                .weight(1f)
                .testTag("pref_deposit_${amount.roundToInt()}")
            )
          }
        }
      }

      HorizontalDivider(color = HairlineSubtle)

      // Home Screen Widget & Quick Share (works on any Android phone)
      Surface(
        shape = RoundedCornerShape(14.dp),
        color = MatteBlack,
        border = BorderStroke(1.dp, HairlineBorder),
        modifier = Modifier.fillMaxWidth()
      ) {
        Column(
          modifier = Modifier.padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Column(
              modifier = Modifier
                .weight(1f)
                .padding(end = 10.dp),
              verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
              Text(
                text = "Home Widget & Quick Share",
                style = MaterialTheme.typography.labelLarge,
                color = BoneWhite
              )
              Text(
                text = "Track your top LP range right on your home screen.",
                style = MaterialTheme.typography.bodySmall,
                color = ZincSecondary
              )
            }
            OutlinedButton(
              onClick = onPinWidget,
              border = BorderStroke(1.dp, HairlineBorder),
              shape = RoundedCornerShape(12.dp),
              contentPadding = PaddingValues(horizontal = 12.dp),
              modifier = Modifier
                .height(48.dp)
                .testTag("prefs_pin_widget_button")
            ) {
              Icon(
                imageVector = Icons.Default.Widgets,
                contentDescription = null,
                tint = BoneWhite,
                modifier = Modifier.size(16.dp)
              )
              Spacer(Modifier.width(6.dp))
              Text(
                text = "Pin Widget",
                style = MaterialTheme.typography.labelMedium,
                color = BoneWhite,
                maxLines = 1
              )
            }
          }
          Text(
            text = "Tip: Share any Solana mint or DEX link from X or Telegram directly to InRange.",
            style = MaterialTheme.typography.labelSmall,
            color = ZincMuted
          )
        }
      }

      // Compact Data Feed status row + on-demand diagnostics
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Column(
            modifier = Modifier
              .weight(1f)
              .padding(end = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              Text(
                text = "Data Feed",
                style = MaterialTheme.typography.labelLarge,
                color = BoneWhite
              )
              SignalPill(
                text = "Live",
                foreground = SignalGreen,
                background = SignalGreenBg,
                showDot = true
              )
            }
            Text(
              text = stringResource(R.string.prefs_powered_by_coingecko),
              style = MaterialTheme.typography.labelSmall,
              color = ZincMuted,
              modifier = Modifier.testTag("prefs_coingecko_attribution")
            )
          }
          OutlinedButton(
            onClick = onRunDiagnostic,
            enabled = !uiState.isRunningDiagnostic,
            border = BorderStroke(1.dp, HairlineBorder),
            shape = RoundedCornerShape(12.dp),
            contentPadding = PaddingValues(horizontal = 14.dp),
            modifier = Modifier
              .height(48.dp)
              .testTag("test_coingecko_connection_button")
          ) {
            if (uiState.isRunningDiagnostic) {
              CircularProgressIndicator(
                color = BoneWhite,
                strokeWidth = 1.8.dp,
                modifier = Modifier.size(16.dp)
              )
            } else {
              Text(
                text = "Test",
                style = MaterialTheme.typography.labelMedium,
                color = BoneWhite
              )
            }
          }
        }

        uiState.diagnosticResult?.let { diag ->
          val allOk = diag.endpointChecks.isNotEmpty() && diag.endpointChecks.all { it.ok }
          val anyOk = diag.httpStatus in 200..299 || diag.endpointChecks.any { it.ok }
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = MatteBlack,
            border = BorderStroke(
              1.dp,
              if (allOk) SignalGreen.copy(alpha = 0.45f)
              else if (anyOk) SignalAmber.copy(alpha = 0.45f)
              else SignalRed.copy(alpha = 0.45f)
            ),
            modifier = Modifier.fillMaxWidth()
          ) {
            Column(
              modifier = Modifier.padding(12.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
              Text(
                text = diag.message,
                style = MaterialTheme.typography.labelMedium,
                color = if (allOk) SignalGreen else if (anyOk) SignalAmber else SignalRed
              )
              diag.endpointChecks.forEach { check ->
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically
                ) {
                  Text(
                    text = "${if (check.ok) "✓" else "✕"} ${check.name}",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (check.ok) BoneWhite else SignalRed
                  )
                  Text(
                    text = "HTTP ${check.httpStatus} · ${check.detail}",
                    style = MaterialTheme.typography.labelSmall,
                    color = ZincMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 8.dp)
                  )
                }
              }
            }
          }
        }
      }

      // Collapsible Advanced Network section (keeps Devnet out of accidental reach)
      Surface(
        shape = RoundedCornerShape(14.dp),
        color = MatteBlack,
        border = BorderStroke(1.dp, if (isDevnet) SignalAmber.copy(alpha = 0.45f) else HairlineSubtle),
        modifier = Modifier.fillMaxWidth()
      ) {
        Column(modifier = Modifier.fillMaxWidth()) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .testTag("prefs_advanced_network_toggle")
              .clickable { showAdvancedNetwork = !showAdvancedNetwork }
              .padding(horizontal = 14.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              Text(
                text = "Network",
                style = MaterialTheme.typography.labelLarge,
                color = BoneWhite
              )
              if (isDevnet) {
                SignalPill(
                  text = "Devnet",
                  foreground = SignalAmber,
                  background = SignalAmberBg
                )
              } else {
                Text(
                  text = "Mainnet Beta",
                  style = MaterialTheme.typography.labelSmall,
                  color = ZincMuted
                )
              }
            }
            Icon(
              imageVector = if (showAdvancedNetwork) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
              contentDescription = if (showAdvancedNetwork) "Hide network options" else "Show network options",
              tint = ZincMuted,
              modifier = Modifier.size(18.dp)
            )
          }

          AnimatedVisibility(visible = showAdvancedNetwork) {
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
              ) {
                listOf(
                  com.example.solana.SolanaCluster.MAINNET,
                  com.example.solana.SolanaCluster.DEVNET
                ).forEach { cluster ->
                  PrefChoicePill(
                    label = cluster.displayName,
                    selected = uiState.session.cluster == cluster,
                    onClick = { onSaveCluster(cluster) },
                    modifier = Modifier
                      .weight(1f)
                      .testTag("pref_cluster_${cluster.name.lowercase()}")
                  )
                }
              }
              Text(
                text = "Devnet is for testing only — live pool feeds and Jupiter swaps require Mainnet.",
                style = MaterialTheme.typography.labelSmall,
                color = if (isDevnet) SignalAmber else ZincMuted
              )
            }
          }
        }
      }

      // Connected Wallet Disconnect
      if (uiState.isMwaConnected) {
        HorizontalDivider(color = HairlineSubtle)
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Column {
            Text(
              text = "Connected Wallet",
              style = MaterialTheme.typography.labelLarge,
              color = BoneWhite
            )
            Text(
              text = Base58.shortenAddress(uiState.session.publicKeyBase58.orEmpty(), 6, 6),
              style = MaterialTheme.typography.labelSmall,
              color = ZincMuted
            )
          }
          OutlinedButton(
            onClick = {
              onDisconnectWallet()
              onDismiss()
            },
            border = BorderStroke(1.dp, SignalRed.copy(alpha = 0.55f)),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
              .height(48.dp)
              .testTag("disconnect_wallet_button")
          ) {
            Text(
              text = stringResource(R.string.action_disconnect),
              style = MaterialTheme.typography.labelMedium,
              color = SignalRed
            )
          }
        }
      }
    }
  }
}

@Composable
fun NoWalletFoundDialog(
  onDismiss: () -> Unit,
  onOpenExternalUrl: (String) -> Unit
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = GraphiteSurface,
    titleContentColor = BoneWhite,
    textContentColor = ZincSecondary,
    title = {
      Text(
        text = stringResource(R.string.dialog_no_wallet_title),
        style = MaterialTheme.typography.titleLarge
      )
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
          text = stringResource(R.string.dialog_no_wallet_body),
          style = MaterialTheme.typography.bodyMedium
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          listOf(
            "Phantom" to "https://phantom.app/download",
            "Solflare" to "https://solflare.com/download",
            "Jupiter" to "https://jup.ag/mobile"
          ).forEach { (name, url) ->
            OutlinedButton(
              onClick = { onOpenExternalUrl(url) },
              border = BorderStroke(1.dp, HairlineBorder),
              shape = RoundedCornerShape(10.dp),
              modifier = Modifier.weight(1f)
            ) {
              Text(
                text = name,
                style = MaterialTheme.typography.labelSmall,
                color = BoneWhite,
                maxLines = 1
              )
            }
          }
        }
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) {
        Text("Dismiss", color = BoneWhite)
      }
    }
  )
}

@Composable
private fun PrefChoicePill(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier
) {
  Surface(
    shape = RoundedCornerShape(12.dp),
    color = if (selected) BoneWhite else MatteBlack,
    border = BorderStroke(1.dp, if (selected) BoneWhite else HairlineBorder),
    modifier = modifier
      .height(48.dp)
      .clip(RoundedCornerShape(12.dp))
      .clickable(onClick = onClick)
  ) {
    Box(contentAlignment = Alignment.Center) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color = if (selected) MatteBlack else BoneWhite,
        maxLines = 1
      )
    }
  }
}

private fun formatAtomicUnits(atomic: String, decimals: Int): String {
  return runCatching {
    val bd = BigDecimal(atomic).movePointLeft(decimals.coerceIn(0, 18))
    val scale = if (bd >= BigDecimal("100")) 2 else if (bd >= BigDecimal.ONE) 4 else 6
    bd.setScale(scale, RoundingMode.DOWN).stripTrailingZeros().toPlainString()
  }.getOrDefault("0")
}
