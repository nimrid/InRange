package com.example.ui.sheets

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Search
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
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.scanner.DiscoveredLpPosition
import com.example.solana.Base58
import com.example.ui.WalletLpScanState
import com.example.ui.components.LpFormat
import com.example.ui.components.SignalPill
import com.example.ui.components.TokenPairAvatar
import com.example.ui.components.dexTintColor
import com.example.ui.theme.BoneWhite
import com.example.ui.theme.GraphiteElevated
import com.example.ui.theme.GraphiteSurface
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.HairlineSubtle
import com.example.ui.theme.MatteBlack
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.SignalGreen
import com.example.ui.theme.SignalGreenBg
import com.example.ui.theme.SignalRed
import com.example.ui.theme.SignalRedBg
import com.example.ui.theme.ZincMuted
import com.example.ui.theme.ZincSecondary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WalletLpScanSheet(
  state: WalletLpScanState,
  connectedWalletAddress: String?,
  isPositionTracked: (DiscoveredLpPosition) -> Boolean,
  onDismiss: () -> Unit,
  onWalletInputChange: (String) -> Unit,
  onUseConnectedWallet: () -> Unit,
  onScanNow: () -> Unit,
  onImportOne: (DiscoveredLpPosition) -> Unit,
  onImportAll: () -> Unit
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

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
            text = "Scan Wallet LP Positions",
            style = MaterialTheme.typography.headlineSmall,
            color = BoneWhite
          )
          Spacer(Modifier.height(2.dp))
          Text(
            text = "Read-only scan across Meteora DLMM, DAMM v2, Raydium CLMM & Orca",
            style = MaterialTheme.typography.bodySmall,
            color = ZincSecondary
          )
        }
        IconButton(
          onClick = onDismiss,
          modifier = Modifier
            .size(48.dp)
            .testTag("wallet_scan_close_button")
        ) {
          Icon(
            imageVector = Icons.Default.Close,
            contentDescription = "Close scanner",
            tint = ZincSecondary
          )
        }
      }

      // Address input + Scan CTA
      Surface(
        shape = RoundedCornerShape(16.dp),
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
            Text(
              text = "Solana Wallet Address",
              style = MaterialTheme.typography.labelSmall,
              color = ZincMuted
            )
            if (!connectedWalletAddress.isNullOrBlank() && state.walletInput != connectedWalletAddress) {
              TextButton(onClick = onUseConnectedWallet) {
                Icon(
                  imageVector = Icons.Default.AccountBalanceWallet,
                  contentDescription = null,
                  tint = SignalGreen,
                  modifier = Modifier.size(14.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(
                  text = "Use ${Base58.shortenAddress(connectedWalletAddress, 4, 4)}",
                  style = MaterialTheme.typography.labelSmall,
                  color = SignalGreen
                )
              }
            }
          }

          OutlinedTextField(
            value = state.walletInput,
            onValueChange = onWalletInputChange,
            singleLine = true,
            placeholder = { Text("Paste any Solana wallet address...", color = ZincMuted) },
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = BoneWhite),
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
              .testTag("wallet_scan_address_input")
          )

          Button(
            onClick = onScanNow,
            enabled = !state.isScanning && state.walletInput.trim().length >= 32,
            colors = ButtonDefaults.buttonColors(
              containerColor = BoneWhite,
              contentColor = MatteBlack,
              disabledContainerColor = GraphiteElevated,
              disabledContentColor = ZincMuted
            ),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("wallet_scan_run_button")
          ) {
            if (state.isScanning) {
              CircularProgressIndicator(
                color = MatteBlack,
                strokeWidth = 2.dp,
                modifier = Modifier.size(16.dp)
              )
              Spacer(Modifier.width(8.dp))
              Text(
                text = "Scanning On-Chain & Meteora APIs...",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
              )
            } else {
              Icon(
                imageVector = Icons.Default.Search,
                contentDescription = null,
                modifier = Modifier.size(17.dp)
              )
              Spacer(Modifier.width(6.dp))
              Text(
                text = "Scan Live LP Positions",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
              )
            }
          }
        }
      }

      // Error callout
      state.errorMessage?.let { err ->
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

      // Partial warnings (e.g. public RPC rate-limit)
      if (state.warnings.isNotEmpty()) {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = GraphiteElevated,
          border = BorderStroke(1.dp, SignalAmber.copy(alpha = 0.45f)),
          modifier = Modifier.fillMaxWidth()
        ) {
          Text(
            text = state.warnings.joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = SignalAmber,
            modifier = Modifier.padding(12.dp)
          )
        }
      }

      // Results
      if (state.hasScanned && !state.isScanning) {
        if (state.discovered.isEmpty()) {
          Surface(
            shape = RoundedCornerShape(16.dp),
            color = MatteBlack,
            border = BorderStroke(1.dp, HairlineBorder),
            modifier = Modifier.fillMaxWidth()
          ) {
            Column(
              modifier = Modifier.padding(18.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
              Text(
                text = "No open concentrated LP positions found",
                style = MaterialTheme.typography.titleSmall,
                color = BoneWhite
              )
              Text(
                text = "Checked Meteora DLMM, Meteora DAMM v2, Raydium CLMM, and Orca Whirlpools for ${Base58.shortenAddress(state.lastScannedWallet ?: state.walletInput)}.",
                style = MaterialTheme.typography.bodySmall,
                color = ZincMuted
              )
            }
          }
        } else {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Text(
              text = "Found ${state.discovered.size} Open Position${if (state.discovered.size == 1) "" else "s"}",
              style = MaterialTheme.typography.titleMedium,
              color = BoneWhite
            )
            val newCount = state.discovered.count { !isPositionTracked(it) }
            if (newCount > 0) {
              TextButton(
                onClick = onImportAll,
                modifier = Modifier.testTag("wallet_scan_import_all_button")
              ) {
                Icon(
                  imageVector = Icons.Default.Download,
                  contentDescription = null,
                  tint = SignalGreen,
                  modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(
                  text = "Import All ($newCount)",
                  style = MaterialTheme.typography.labelLarge,
                  color = SignalGreen
                )
              }
            }
          }

          state.discovered.forEach { pos ->
            val isTracked = isPositionTracked(pos)
            DiscoveredPositionCard(
              position = pos,
              isAlreadyTracked = isTracked,
              onImport = { onImportOne(pos) }
            )
          }
        }
      }
    }
  }
}

@Composable
private fun DiscoveredPositionCard(
  position: DiscoveredLpPosition,
  isAlreadyTracked: Boolean,
  onImport: () -> Unit
) {
  Surface(
    shape = RoundedCornerShape(16.dp),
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
        Row(
          modifier = Modifier.weight(1f),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          TokenPairAvatar(
            baseSymbol = position.baseSymbol,
            quoteSymbol = position.quoteSymbol,
            baseImageUrl = position.baseImageUrl,
            quoteImageUrl = position.quoteImageUrl,
            dexProtocol = position.dexProtocol,
            primarySize = 34.dp,
            ringColor = MatteBlack
          )
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = position.pairName,
              style = MaterialTheme.typography.titleSmall,
              color = BoneWhite,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
              SignalPill(
                text = position.dexProtocol.shortTag,
                foreground = dexTintColor(position.dexProtocol),
                background = GraphiteElevated
              )
              Text(
                text = position.sourceLabel,
                style = MaterialTheme.typography.labelSmall,
                color = ZincMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
              )
            }
          }
        }

        SignalPill(
          text = if (position.isOutOfRange) "OUT OF RANGE" else "IN RANGE",
          foreground = if (position.isOutOfRange) SignalRed else SignalGreen,
          background = if (position.isOutOfRange) SignalRedBg else SignalGreenBg,
          showDot = true
        )
      }

      HorizontalDivider(color = HairlineSubtle)

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
      ) {
        Column {
          Text(
            text = "Range Bounds",
            style = MaterialTheme.typography.labelSmall,
            color = ZincMuted
          )
          Text(
            text = "${LpFormat.ratio(position.minPairRatio)} – ${LpFormat.ratio(position.maxPairRatio)}",
            style = MaterialTheme.typography.labelMedium,
            color = BoneWhite
          )
        }
        Column(horizontalAlignment = Alignment.End) {
          Text(
            text = "Est. Liquidity",
            style = MaterialTheme.typography.labelSmall,
            color = ZincMuted
          )
          Text(
            text = LpFormat.usdCompact(position.estimatedDepositUsd),
            style = MaterialTheme.typography.labelMedium,
            color = BoneWhite
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        val feeText = position.unclaimedFeesUsd?.takeIf { it > 0.01 }?.let {
          "Unclaimed fees: ${LpFormat.usdCompact(it)}"
        } ?: "Live ratio: ${LpFormat.ratio(position.currentRatio)}"
        Text(
          text = feeText,
          style = MaterialTheme.typography.labelSmall,
          color = if (position.unclaimedFeesUsd != null && position.unclaimedFeesUsd > 0.01) SignalGreen else ZincSecondary
        )

        if (isAlreadyTracked) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
          ) {
            Icon(
              imageVector = Icons.Default.CheckCircle,
              contentDescription = null,
              tint = SignalGreen,
              modifier = Modifier.size(15.dp)
            )
            Text(
              text = "Synced",
              style = MaterialTheme.typography.labelMedium,
              color = SignalGreen
            )
          }
        } else {
          OutlinedButton(
            onClick = onImport,
            border = BorderStroke(1.dp, HairlineBorder),
            shape = CircleShape,
            modifier = Modifier.height(36.dp)
          ) {
            Text(
              text = "Guard Range",
              style = MaterialTheme.typography.labelSmall,
              color = BoneWhite
            )
          }
        }
      }
    }
  }
}
