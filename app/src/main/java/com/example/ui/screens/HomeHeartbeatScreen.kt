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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.DexProtocol
import com.example.domain.PoolOpportunity
import com.example.domain.RangeStatus
import com.example.domain.StreamConnectionState
import com.example.domain.WalletMatchedPool
import com.example.ui.EnrichedPosition
import com.example.ui.InRangeUiState
import com.example.ui.components.LpFormat
import com.example.ui.components.MatteCard
import com.example.ui.components.PulsingLiveDot
import com.example.ui.components.RangeHeartbeatBar
import com.example.ui.components.ShimmerBox
import com.example.ui.components.SignalPill
import com.example.ui.components.TokenPairAvatar
import com.example.ui.components.dexTintColor
import com.example.ui.components.healthTierColors
import com.example.ui.components.rangeStatusColors
import com.example.ui.components.rangeStatusLabel
import com.example.ui.components.rememberTickerMillis
import com.example.ui.theme.BoneWhite
import com.example.ui.theme.GraphiteElevated
import com.example.ui.theme.GraphiteSurface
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
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeHeartbeatScreen(
  uiState: InRangeUiState,
  onExploreDiscover: () -> Unit,
  onOpenPoolLab: (PoolOpportunity) -> Unit,
  onOpenPositionLab: (EnrichedPosition) -> Unit,
  onOpenRebalance: (EnrichedPosition) -> Unit,
  onOpenExternalUrl: (String) -> Unit,
  onCheckNow: () -> Unit,
  onRefreshPools: () -> Unit,
  onOpenWalletScan: () -> Unit,
  onSyncOnChainPositions: () -> Unit,
  onDeletePosition: (Long) -> Unit,
  modifier: Modifier = Modifier
) {
  val nowMillis = rememberTickerMillis(15_000L)
  val walletMatches = uiState.walletMatchedPools
  val activePositions = uiState.activePositions
  val watchlistPositions = uiState.watchlistPositions

  PullToRefreshBox(
    isRefreshing = uiState.isLoadingPools && uiState.discoverPools.isNotEmpty(),
    onRefresh = onRefreshPools,
    modifier = modifier.fillMaxSize(),
    contentAlignment = Alignment.TopCenter
  ) {
    LazyColumn(
      modifier = Modifier
        .fillMaxSize()
        .widthIn(max = 680.dp),
      contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp),
      verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
      if (activePositions.isEmpty() && watchlistPositions.isEmpty()) {
        item(key = "empty_hero") {
          EmptyHeartbeatHero(
            isLoading = uiState.isLoadingPools,
            lastUpdatedMillis = uiState.lastPoolsUpdatedAtMillis,
            nowMillis = nowMillis,
            onExploreDiscover = onExploreDiscover,
            onOpenWalletScan = onOpenWalletScan
          )
        }
      }

      if (activePositions.isNotEmpty()) {
        item(key = "heartbeat_summary") {
          HeartbeatSummaryHero(
            uiState = uiState,
            nowMillis = nowMillis,
            onCheckNow = onCheckNow
          )
        }

        item(key = "positions_header") {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Text(
              text = "Active Ranges",
              style = MaterialTheme.typography.titleLarge,
              color = BoneWhite,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp)
            )
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
              if (uiState.hasImportedOnChainPositions) {
                TextButton(
                  onClick = onSyncOnChainPositions,
                  enabled = !uiState.isSyncingOnChain,
                  contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                  modifier = Modifier.testTag("home_sync_onchain_button")
                ) {
                  if (uiState.isSyncingOnChain) {
                    CircularProgressIndicator(
                      modifier = Modifier.size(13.dp),
                      strokeWidth = 1.8.dp,
                      color = SignalGreen
                    )
                  } else {
                    Icon(
                      imageVector = Icons.Default.Sync,
                      contentDescription = "Sync on-chain LP positions",
                      tint = SignalGreen,
                      modifier = Modifier.size(15.dp)
                    )
                  }
                  Spacer(Modifier.width(4.dp))
                  Text("Sync", color = SignalGreen, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }
                IconButton(
                  onClick = onOpenWalletScan,
                  modifier = Modifier
                    .size(44.dp)
                    .testTag("home_scan_wallet_lps_button")
                ) {
                  Icon(
                    imageVector = Icons.Default.AccountBalanceWallet,
                    contentDescription = "Scan wallet LPs",
                    tint = ZincSecondary,
                    modifier = Modifier.size(18.dp)
                  )
                }
                IconButton(
                  onClick = onExploreDiscover,
                  modifier = Modifier
                    .size(44.dp)
                    .testTag("add_range_button")
                ) {
                  Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = "Add LP range",
                    tint = BoneWhite,
                    modifier = Modifier.size(20.dp)
                  )
                }
              } else {
                TextButton(
                  onClick = onOpenWalletScan,
                  contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                  modifier = Modifier.testTag("home_scan_wallet_lps_button")
                ) {
                  Icon(
                    imageVector = Icons.Default.AccountBalanceWallet,
                    contentDescription = null,
                    tint = SignalGreen,
                    modifier = Modifier.size(15.dp)
                  )
                  Spacer(Modifier.width(4.dp))
                  Text("Scan LPs", color = SignalGreen, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }
                TextButton(
                  onClick = onExploreDiscover,
                  contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                  modifier = Modifier.testTag("add_range_button")
                ) {
                  Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = null,
                    tint = BoneWhite,
                    modifier = Modifier.size(15.dp)
                  )
                  Spacer(Modifier.width(3.dp))
                  Text("Add", color = BoneWhite, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }
              }
            }
          }
        }

        items(activePositions, key = { it.entity.id }) { pos ->
          PositionHeartbeatCard(
            position = pos,
            onClick = { onOpenPositionLab(pos) },
            onRebalance = { onOpenRebalance(pos) },
            onDelete = { onDeletePosition(pos.entity.id) },
            onOpenDex = {
              val protocol = DexProtocol.fromDexId(pos.entity.dexId)
              onOpenExternalUrl(protocol.poolDeepLinkUrl(pos.entity.poolAddress))
            }
          )
        }
      }

      if (watchlistPositions.isNotEmpty()) {
        item(key = "watchlist_header") {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
              Icon(
                imageVector = Icons.Default.Bookmark,
                contentDescription = null,
                tint = SignalAmber,
                modifier = Modifier.size(16.dp)
              )
              Text(
                text = "Watchlist",
                style = MaterialTheme.typography.titleLarge,
                color = BoneWhite
              )
              Text(
                text = "${watchlistPositions.size}",
                style = MaterialTheme.typography.labelMedium,
                color = ZincMuted
              )
            }
            if (activePositions.isEmpty()) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                  onClick = onOpenWalletScan,
                  modifier = Modifier.testTag("home_scan_wallet_lps_button")
                ) {
                  Icon(
                    imageVector = Icons.Default.AccountBalanceWallet,
                    contentDescription = null,
                    tint = SignalGreen,
                    modifier = Modifier.size(15.dp)
                  )
                  Spacer(Modifier.width(4.dp))
                  Text("Scan LPs", color = SignalGreen)
                }
                TextButton(
                  onClick = onExploreDiscover,
                  modifier = Modifier.testTag("add_range_button")
                ) {
                  Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = null,
                    tint = BoneWhite,
                    modifier = Modifier.size(15.dp)
                  )
                  Spacer(Modifier.width(3.dp))
                  Text("Add", color = BoneWhite)
                }
              }
            } else {
              Text(
                text = "Excluded from totals",
                style = MaterialTheme.typography.labelSmall,
                color = ZincMuted
              )
            }
          }
        }

        items(watchlistPositions, key = { "watch_${it.entity.id}" }) { pos ->
          WatchlistPoolCard(
            position = pos,
            onClick = { onOpenPositionLab(pos) },
            onDelete = { onDeletePosition(pos.entity.id) }
          )
        }
      }

      // Personalized Wallet-Matched Pools Strip (when MWA wallet is connected & holds matching tokens)
      if (uiState.isMwaConnected && walletMatches.isNotEmpty()) {
        item(key = "wallet_matches_header") {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Column {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
              ) {
                Icon(
                  imageVector = Icons.Default.AccountBalanceWallet,
                  contentDescription = null,
                  tint = SignalGreen,
                  modifier = Modifier.size(16.dp)
                )
                Text(
                  text = "For Your Wallet",
                  style = MaterialTheme.typography.titleLarge,
                  color = BoneWhite
                )
              }
              Text(
                text = "Live pools matching tokens in your Solana wallet",
                style = MaterialTheme.typography.bodySmall,
                color = ZincMuted
              )
            }
            SignalPill(
              text = if (uiState.isLoadingWalletPools) "Scanning..." else "${walletMatches.size} matched",
              foreground = SignalGreen,
              background = SignalGreenBg
            )
          }
        }

        item(key = "wallet_matches_carousel") {
          LazyRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(end = 8.dp)
          ) {
            items(walletMatches.take(6), key = { "wm_${it.pool.poolAddress}" }) { match ->
              WalletMatchedPoolCard(
                match = match,
                onClick = { onOpenPoolLab(match.pool) }
              )
            }
          }
        }
      }

      // Curated Daily Picks Strip
      item(key = "curated_header") {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              Text(
                text = "Printing Today",
                style = MaterialTheme.typography.titleLarge,
                color = BoneWhite
              )
              if (uiState.lastPoolsUpdatedAtMillis != null) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                  PulsingLiveDot(color = SignalGreen, size = 5.5.dp)
                  Text(
                    text = LpFormat.relativeAgo(uiState.lastPoolsUpdatedAtMillis, nowMillis),
                    style = MaterialTheme.typography.labelSmall,
                    color = ZincMuted
                  )
                }
              }
            }
            Text(
              text = "Top Solana CLMM, DLMM & AMM pools by fee velocity",
              style = MaterialTheme.typography.bodySmall,
              color = ZincMuted
            )
          }
          if (uiState.isLoadingPools) {
            CircularProgressIndicator(
              modifier = Modifier.size(18.dp),
              strokeWidth = 2.dp,
              color = BoneWhite
            )
          } else {
            IconButton(
              onClick = onRefreshPools,
              modifier = Modifier
                .size(48.dp)
                .testTag("home_refresh_picks")
            ) {
              Icon(
                imageVector = Icons.Default.Refresh,
                contentDescription = stringResource(R.string.cd_refresh),
                tint = ZincSecondary,
                modifier = Modifier.size(20.dp)
              )
            }
          }
        }
      }

      if (uiState.topThreeCuratedPicks.isNotEmpty()) {
        item(key = "curated_carousel") {
          LazyRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(end = 8.dp)
          ) {
            items(uiState.topThreeCuratedPicks, key = { it.poolAddress }) { pool ->
              CuratedPickCard(
                pool = pool,
                onClick = { onOpenPoolLab(pool) }
              )
            }
          }
        }
      } else if (uiState.isLoadingPools) {
        item(key = "curated_loading") {
          LazyRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(end = 8.dp)
          ) {
            items(3) {
              Surface(
                modifier = Modifier
                  .width(236.dp)
                  .height(158.dp),
                shape = RoundedCornerShape(20.dp),
                color = GraphiteSurface,
                border = BorderStroke(1.dp, HairlineBorder)
              ) {
                Column(
                  modifier = Modifier.padding(16.dp),
                  verticalArrangement = Arrangement.SpaceBetween
                ) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                  ) {
                    ShimmerBox(modifier = Modifier.size(width = 48.dp, height = 34.dp), cornerRadius = 17.dp)
                    ShimmerBox(modifier = Modifier.size(width = 66.dp, height = 20.dp), cornerRadius = 10.dp)
                  }
                  Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ShimmerBox(modifier = Modifier.size(width = 148.dp, height = 16.dp))
                    ShimmerBox(modifier = Modifier.size(width = 112.dp, height = 12.dp))
                  }
                  ShimmerBox(modifier = Modifier.size(width = 118.dp, height = 24.dp))
                }
              }
            }
          }
        }
      } else if (uiState.poolsError != null) {
        item(key = "curated_error") {
          MatteCard {
            Column(
              modifier = Modifier.padding(18.dp),
              verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
              Text(
                text = "Could not load live Solana pools",
                style = MaterialTheme.typography.titleSmall,
                color = BoneWhite
              )
              Text(
                text = uiState.poolsError,
                style = MaterialTheme.typography.bodySmall,
                color = ZincMuted
              )
              OutlinedButton(
                onClick = onRefreshPools,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, HairlineBorder)
              ) {
                Text("Retry", color = BoneWhite)
              }
            }
          }
        }
      }

      item(key = "home_explore_all") {
        Surface(
          modifier = Modifier
            .fillMaxWidth()
            .testTag("home_see_all_pools_button")
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onExploreDiscover),
          shape = RoundedCornerShape(16.dp),
          color = GraphiteSurface,
          border = BorderStroke(1.dp, HairlineBorder)
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "Browse All Solana LP Pools",
                style = MaterialTheme.typography.titleSmall,
                color = BoneWhite
              )
              Text(
                text = "Simulate tight vs. wide ranges with live OHLCV backtests",
                style = MaterialTheme.typography.bodySmall,
                color = ZincMuted
              )
            }
            Spacer(Modifier.width(10.dp))
            Icon(
              imageVector = Icons.AutoMirrored.Filled.ArrowForward,
              contentDescription = null,
              tint = BoneWhite,
              modifier = Modifier.size(18.dp)
            )
          }
        }
      }

      item(key = "home_bottom_pad") {
        Spacer(Modifier.height(16.dp))
      }
    }
  }
}

@Composable
private fun EmptyHeartbeatHero(
  isLoading: Boolean,
  lastUpdatedMillis: Long?,
  nowMillis: Long,
  onExploreDiscover: () -> Unit,
  onOpenWalletScan: () -> Unit
) {
  MatteCard {
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .drawBehind {
          drawRect(
            brush = Brush.radialGradient(
              colors = listOf(
                SignalGreen.copy(alpha = 0.13f),
                SignalGreen.copy(alpha = 0.03f),
                Color.Transparent
              ),
              center = Offset(size.width * 0.88f, size.height * 0.12f),
              radius = size.width * 0.95f
            )
          )
        }
    ) {
      Column(
        modifier = Modifier.padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          SignalPill(
            text = "Solana LP Companion",
            foreground = SignalGreen,
            background = SignalGreenBg,
            showDot = true,
            pulseDot = true
          )
          if (lastUpdatedMillis != null) {
            Text(
              text = LpFormat.relativeAgo(lastUpdatedMillis, nowMillis),
              style = MaterialTheme.typography.labelSmall,
              color = ZincMuted
            )
          }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = "Keep your Solana LPs in range.",
            style = MaterialTheme.typography.displayMedium,
            color = BoneWhite
          )
          Text(
            text = "Backtest tight vs. wide ranges on live CoinGecko data, monitor net fees vs. IL, and catch breakouts the second they happen.",
            style = MaterialTheme.typography.bodyMedium,
            color = ZincSecondary
          )
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Button(
            onClick = onExploreDiscover,
            modifier = Modifier
              .fillMaxWidth()
              .height(50.dp)
              .testTag("empty_explore_pools_button"),
            shape = RoundedCornerShape(13.dp),
            colors = ButtonDefaults.buttonColors(
              containerColor = BoneWhite,
              contentColor = MatteBlack
            )
          ) {
            Text(
              text = if (isLoading) "Loading Live Pools..." else "Explore Live Pools",
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.Bold
            )
          }
          OutlinedButton(
            onClick = onOpenWalletScan,
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("empty_scan_wallet_lps_button"),
            shape = RoundedCornerShape(13.dp),
            border = BorderStroke(0.8.dp, HairlineBorder)
          ) {
            Icon(
              imageVector = Icons.Default.AccountBalanceWallet,
              contentDescription = null,
              tint = SignalGreen,
              modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
              text = "Import Wallet LP Positions",
              style = MaterialTheme.typography.labelLarge,
              color = BoneWhite
            )
          }
        }
      }
    }
  }
}

@Composable
private fun HeartbeatSummaryHero(
  uiState: InRangeUiState,
  nowMillis: Long,
  onCheckNow: () -> Unit
) {
  val openActive = uiState.openActivePositions
  val netPositive = uiState.totalNetPnlUsd >= 0.0
  val hasOutOfRange = openActive.any {
    it.evaluation.status == RangeStatus.OUT_OF_RANGE_LOW || it.evaluation.status == RangeStatus.OUT_OF_RANGE_HIGH
  }
  val hasNearEdge = openActive.any { it.evaluation.status == RangeStatus.NEAR_EDGE }
  val allClosed = openActive.isEmpty() && uiState.activePositions.isNotEmpty()
  val glowColor = when {
    allClosed -> SignalAmber
    hasOutOfRange -> SignalRed
    hasNearEdge -> SignalAmber
    else -> SignalGreen
  }
  val pillBg = when {
    allClosed -> SignalAmberBg
    hasOutOfRange -> SignalRedBg
    hasNearEdge -> SignalAmberBg
    else -> SignalGreenBg
  }
  val heroStatusText = if (allClosed) {
    "Closed on DEX"
  } else {
    "${uiState.inRangeCount} of ${openActive.size} In Range"
  }

  MatteCard {
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .drawBehind {
          drawRect(
            brush = Brush.radialGradient(
              colors = listOf(
                glowColor.copy(alpha = 0.16f),
                glowColor.copy(alpha = 0.04f),
                Color.Transparent
              ),
              center = Offset(size.width * 0.85f, size.height * 0.14f),
              radius = size.width * 0.92f
            )
          )
        }
    ) {
      Column(
        modifier = Modifier.padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          SignalPill(
            text = heroStatusText,
            foreground = glowColor,
            background = pillBg,
            showDot = true,
            pulseDot = !allClosed
          )
          Surface(
            modifier = Modifier
              .testTag("hero_check_now_pill")
              .height(34.dp)
              .clip(CircleShape)
              .clickable(enabled = !uiState.isCheckingAlerts, onClick = onCheckNow),
            shape = CircleShape,
            color = GraphiteElevated,
            border = BorderStroke(1.dp, HairlineBorder)
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 12.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
              if (uiState.isCheckingAlerts) {
                CircularProgressIndicator(
                  modifier = Modifier.size(13.dp),
                  strokeWidth = 1.8.dp,
                  color = BoneWhite
                )
              } else {
                Icon(
                  imageVector = Icons.Default.NotificationsActive,
                  contentDescription = null,
                  tint = ZincSecondary,
                  modifier = Modifier.size(14.dp)
                )
              }
              Text(
                text = stringResource(R.string.action_check_now),
                style = MaterialTheme.typography.labelSmall,
                color = BoneWhite
              )
            }
          }
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Text(
              text = "Est. daily fee run-rate",
              style = MaterialTheme.typography.bodySmall,
              color = ZincMuted
            )
            if (uiState.wsConnectionState == StreamConnectionState.LIVE) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
              ) {
                PulsingLiveDot(color = SignalGreen, size = 5.5.dp)
                Text(
                  text = "WS Live",
                  style = MaterialTheme.typography.labelSmall,
                  color = SignalGreen
                )
              }
            } else if (uiState.lastPoolsUpdatedAtMillis != null) {
              Text(
                text = LpFormat.relativeAgo(uiState.lastPoolsUpdatedAtMillis, nowMillis),
                style = MaterialTheme.typography.labelSmall,
                color = ZincMuted
              )
            }
          }
          Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
          ) {
            Text(
              text = LpFormat.usdCompact(uiState.totalDailyFeeRunRateUsd),
              style = MaterialTheme.typography.displayLarge,
              color = BoneWhite
            )
            Text(
              text = "/ day",
              style = MaterialTheme.typography.titleMedium,
              color = ZincMuted,
              modifier = Modifier.padding(bottom = 6.dp)
            )
          }
        }

        HorizontalDivider(color = HairlineSubtle)

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween
        ) {
          SummaryStatCol(
            label = if (uiState.hasRealUnclaimedFees) "Unclaimed / Est." else "Est. Fees",
            value = "+${LpFormat.usdCompact(uiState.totalEarnedFeesUsd)}",
            valueColor = SignalGreen
          )
          SummaryStatCol(
            label = "Live IL",
            value = "-${LpFormat.usdCompact(uiState.totalIlUsd)}",
            valueColor = if (uiState.totalIlUsd > 0.01) SignalRed else ZincSecondary
          )
          SummaryStatCol(
            label = "Net Fee vs IL",
            value = LpFormat.usdSigned(uiState.totalNetPnlUsd),
            valueColor = if (netPositive) SignalGreen else SignalRed,
            alignEnd = true
          )
        }
      }
    }
  }
}

@Composable
private fun SummaryStatCol(
  label: String,
  value: String,
  valueColor: Color,
  alignEnd: Boolean = false
) {
  Column(
    horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start,
    verticalArrangement = Arrangement.spacedBy(3.dp)
  ) {
    Text(text = label, style = MaterialTheme.typography.bodySmall, color = ZincMuted)
    Text(
      text = value,
      style = MaterialTheme.typography.labelMedium,
      fontWeight = FontWeight.SemiBold,
      color = valueColor
    )
  }
}

@Composable
private fun PositionHeartbeatCard(
  position: EnrichedPosition,
  onClick: () -> Unit,
  onRebalance: () -> Unit,
  onDelete: () -> Unit,
  onOpenDex: () -> Unit
) {
  val entity = position.entity
  val eval = position.evaluation
  val protocol = DexProtocol.fromDexId(entity.dexId)
  val (statusFg, statusBg) = if (entity.isClosedOnChain) {
    SignalAmber to SignalAmberBg
  } else {
    rangeStatusColors(eval.status)
  }
  val effectiveFeesUsd = entity.unclaimedFeesUsd ?: eval.estimatedEarnedFeesUsd
  val effectiveNetPnl = effectiveFeesUsd - eval.concentratedIlUsd

  MatteCard(
    modifier = Modifier.testTag("position_card_${entity.id}"),
    onClick = onClick
  ) {
    Column(
      modifier = Modifier.padding(18.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp)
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
            baseSymbol = entity.baseSymbol,
            quoteSymbol = entity.quoteSymbol,
            baseImageUrl = position.livePool?.baseImageUrl ?: entity.baseImageUrl,
            quoteImageUrl = position.livePool?.quoteImageUrl ?: entity.quoteImageUrl,
            dexProtocol = protocol,
            ringColor = GraphiteSurface
          )
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = entity.pairName,
              style = MaterialTheme.typography.titleMedium,
              color = BoneWhite,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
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
              Text(
                text = "· ${LpFormat.usdCompact(entity.depositUsd)} · ${String.format(Locale.US, "%.1fx", eval.capitalEfficiencyMultiplier)}${if (entity.isOnChainImported) " · On-chain" else ""}",
                style = MaterialTheme.typography.labelSmall,
                color = ZincMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
              )
            }
          }
        }
        Spacer(Modifier.width(8.dp))
        SignalPill(
          text = if (entity.isClosedOnChain) "Closed on DEX" else rangeStatusLabel(eval.status),
          foreground = statusFg,
          background = statusBg,
          showDot = true
        )
      }

      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        RangeHeartbeatBar(
          cursorFraction = eval.cursorFraction,
          status = eval.status
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween
        ) {
          Text(
            text = LpFormat.ratio(entity.minPairRatio),
            style = MonoCaptionStyle,
            color = ZincMuted
          )
          Text(
            text = "Live ${LpFormat.ratio(position.currentRatio)}",
            style = MonoCaptionStyle,
            color = BoneWhite
          )
          Text(
            text = LpFormat.ratio(entity.maxPairRatio),
            style = MonoCaptionStyle,
            color = ZincMuted
          )
        }
      }

      HorizontalDivider(color = HairlineSubtle)

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Column(
          modifier = Modifier.weight(1f),
          verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
          if (entity.isClosedOnChain) {
            Text(
              text = "No longer open on ${protocol.shortTag}",
              style = MaterialTheme.typography.labelMedium,
              color = SignalAmber,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
            Text(
              text = "Excluded from active portfolio totals & alerts",
              style = MaterialTheme.typography.bodySmall,
              color = ZincMuted,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
          } else {
            val primaryLine = if (entity.unclaimedFeesUsd != null) {
              "Unclaimed ${LpFormat.usdCompact(entity.unclaimedFeesUsd)} · ${LpFormat.usdCompact(eval.estimatedDailyFeeUsd)}/d"
            } else {
              "${LpFormat.usdCompact(eval.estimatedDailyFeeUsd)}/day · ${LpFormat.usdSigned(effectiveNetPnl)} net"
            }
            Text(
              text = primaryLine,
              style = MaterialTheme.typography.labelMedium,
              color = if (entity.unclaimedFeesUsd != null || effectiveNetPnl >= 0) SignalGreen else SignalRed,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
            Text(
              text = "${eval.baseAllocationPct}% ${entity.baseSymbol} / ${eval.quoteAllocationPct}% ${entity.quoteSymbol} · IL ${String.format(Locale.US, "%.2f%%", eval.concentratedIlPct)}",
              style = MaterialTheme.typography.bodySmall,
              color = ZincMuted,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
          }
        }

        Spacer(Modifier.width(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          if (entity.isClosedOnChain) {
            Surface(
              modifier = Modifier
                .height(36.dp)
                .clip(CircleShape)
                .clickable(onClick = onDelete)
                .testTag("remove_closed_position_${entity.id}"),
              shape = CircleShape,
              color = GraphiteElevated,
              border = BorderStroke(1.dp, HairlineBorder)
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
              ) {
                Icon(
                  imageVector = Icons.Default.DeleteOutline,
                  contentDescription = "Remove closed position",
                  tint = BoneWhite,
                  modifier = Modifier.size(15.dp)
                )
                Text(
                  text = "Remove",
                  style = MaterialTheme.typography.labelSmall,
                  color = BoneWhite
                )
              }
            }
          } else {
            Surface(
              modifier = Modifier
                .height(36.dp)
                .clip(CircleShape)
                .clickable(onClick = onRebalance)
                .testTag("rebalance_position_${entity.id}"),
              shape = CircleShape,
              color = GraphiteElevated,
              border = BorderStroke(1.dp, HairlineBorder)
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
              ) {
                Icon(
                  imageVector = Icons.Default.SwapHoriz,
                  contentDescription = "Rebalance swap",
                  tint = BoneWhite,
                  modifier = Modifier.size(15.dp)
                )
                Text(
                  text = "Swap",
                  style = MaterialTheme.typography.labelSmall,
                  color = BoneWhite,
                  maxLines = 1,
                  softWrap = false
                )
              }
            }
            Surface(
              modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .clickable(onClick = onOpenDex),
              shape = CircleShape,
              color = GraphiteElevated,
              border = BorderStroke(1.dp, HairlineBorder)
            ) {
              Box(contentAlignment = Alignment.Center) {
                Icon(
                  imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                  contentDescription = stringResource(R.string.cd_open_external),
                  tint = ZincSecondary,
                  modifier = Modifier.size(15.dp)
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun WatchlistPoolCard(
  position: EnrichedPosition,
  onClick: () -> Unit,
  onDelete: () -> Unit
) {
  val entity = position.entity
  val eval = position.evaluation
  val protocol = DexProtocol.fromDexId(entity.dexId)
  val (statusFg, statusBg) = rangeStatusColors(eval.status)

  MatteCard(
    modifier = Modifier.testTag("watchlist_card_${entity.id}"),
    onClick = onClick
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      Row(
        modifier = Modifier.weight(1f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        TokenPairAvatar(
          baseSymbol = entity.baseSymbol,
          quoteSymbol = entity.quoteSymbol,
          baseImageUrl = position.livePool?.baseImageUrl ?: entity.baseImageUrl,
          quoteImageUrl = position.livePool?.quoteImageUrl ?: entity.quoteImageUrl,
          dexProtocol = protocol,
          primarySize = 32.dp,
          ringColor = GraphiteSurface
        )
        Column(
          modifier = Modifier.weight(1f),
          verticalArrangement = Arrangement.spacedBy(2.dp)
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
                .size(5.5.dp)
                .clip(CircleShape)
                .background(dexTintColor(protocol))
            )
            Text(
              text = protocol.shortTag,
              style = MaterialTheme.typography.labelSmall,
              color = ZincSecondary
            )
          }
          Text(
            text = "Live ${LpFormat.ratio(position.currentRatio)} · Target ${LpFormat.ratio(entity.minPairRatio)}–${LpFormat.ratio(entity.maxPairRatio)}",
            style = MonoCaptionStyle,
            color = ZincMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
          )
        }
      }

      Row(verticalAlignment = Alignment.CenterVertically) {
        SignalPill(
          text = rangeStatusLabel(eval.status),
          foreground = statusFg,
          background = statusBg
        )
        IconButton(
          onClick = onDelete,
          modifier = Modifier
            .size(48.dp)
            .testTag("delete_watchlist_${entity.id}")
        ) {
          Icon(
            imageVector = Icons.Default.DeleteOutline,
            contentDescription = "Remove from Watchlist",
            tint = ZincMuted,
            modifier = Modifier.size(18.dp)
          )
        }
      }
    }
  }
}

@Composable
private fun WalletMatchedPoolCard(
  match: WalletMatchedPool,
  onClick: () -> Unit
) {
  val pool = match.pool
  val badgeText = if (match.matchedBothSides) {
    "Holds ${match.matchedSymbols.joinToString(" & ")}"
  } else {
    "Holds ${match.matchedSymbols.firstOrNull().orEmpty()}"
  }
  Surface(
    modifier = Modifier
      .width(244.dp)
      .clip(RoundedCornerShape(20.dp))
      .clickable(onClick = onClick)
      .testTag("wallet_match_${pool.poolAddress.take(6)}"),
    shape = RoundedCornerShape(20.dp),
    color = GraphiteSurface,
    border = BorderStroke(1.dp, SignalGreen.copy(alpha = 0.32f))
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        TokenPairAvatar(
          baseSymbol = pool.baseSymbol,
          quoteSymbol = pool.quoteSymbol,
          baseImageUrl = pool.baseImageUrl,
          quoteImageUrl = pool.quoteImageUrl,
          dexProtocol = pool.dexProtocol,
          primarySize = 32.dp,
          ringColor = GraphiteSurface
        )
        SignalPill(
          text = badgeText,
          foreground = SignalGreen,
          background = SignalGreenBg
        )
      }

      Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
          text = pool.name,
          style = MaterialTheme.typography.titleMedium,
          color = BoneWhite,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
          Box(
            modifier = Modifier
              .size(6.dp)
              .clip(CircleShape)
              .background(dexTintColor(pool.dexProtocol))
          )
          Text(
            text = "${pool.dexProtocol.shortTag} · TVL ${LpFormat.usdCompact(pool.reserveUsd)}",
            style = MaterialTheme.typography.labelSmall,
            color = ZincMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Bottom
      ) {
        Column {
          Text(
            text = "Est. per $1k",
            style = MaterialTheme.typography.labelSmall,
            color = ZincMuted
          )
          Text(
            text = "${LpFormat.usdCompact(pool.dailyFeePer1kUsd)}/day",
            style = MaterialTheme.typography.titleLarge,
            color = SignalGreen
          )
        }
        Text(
          text = LpFormat.signedPct(pool.priceChange24hPct),
          style = MaterialTheme.typography.labelMedium,
          color = if (pool.priceChange24hPct >= 0) SignalGreen else SignalRed
        )
      }
    }
  }
}

@Composable
private fun CuratedPickCard(
  pool: PoolOpportunity,
  onClick: () -> Unit
) {
  val (tierFg, tierBg) = healthTierColors(pool.healthTier)
  Surface(
    modifier = Modifier
      .width(236.dp)
      .clip(RoundedCornerShape(18.dp))
      .clickable(onClick = onClick)
      .testTag("curated_pick_${pool.poolAddress.take(6)}"),
    shape = RoundedCornerShape(18.dp),
    color = GraphiteSurface,
    border = BorderStroke(0.8.dp, HairlineBorder.copy(alpha = 0.72f))
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        TokenPairAvatar(
          baseSymbol = pool.baseSymbol,
          quoteSymbol = pool.quoteSymbol,
          baseImageUrl = pool.baseImageUrl,
          quoteImageUrl = pool.quoteImageUrl,
          dexProtocol = pool.dexProtocol,
          primarySize = 32.dp,
          ringColor = GraphiteSurface
        )
        SignalPill(
          text = pool.healthTier.label,
          foreground = tierFg,
          background = tierBg
        )
      }

      Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
          text = pool.name,
          style = MaterialTheme.typography.titleMedium,
          color = BoneWhite,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
          Box(
            modifier = Modifier
              .size(6.dp)
              .clip(CircleShape)
              .background(dexTintColor(pool.dexProtocol))
          )
          Text(
            text = "${pool.dexProtocol.shortTag} · TVL ${LpFormat.usdCompact(pool.reserveUsd)}",
            style = MaterialTheme.typography.labelSmall,
            color = ZincMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Bottom
      ) {
        Column {
          Text(
            text = "Est. per $1k",
            style = MaterialTheme.typography.labelSmall,
            color = ZincMuted
          )
          Text(
            text = "${LpFormat.usdCompact(pool.dailyFeePer1kUsd)}/day",
            style = MaterialTheme.typography.titleLarge,
            color = SignalGreen
          )
        }
        Text(
          text = LpFormat.signedPct(pool.priceChange24hPct),
          style = MaterialTheme.typography.labelMedium,
          color = if (pool.priceChange24hPct >= 0) SignalGreen else SignalRed
        )
      }
    }
  }
}
