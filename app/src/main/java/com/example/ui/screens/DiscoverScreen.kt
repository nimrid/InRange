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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.DexProtocol
import com.example.domain.PoolHealthTier
import com.example.domain.PoolOpportunity
import com.example.domain.PoolSortOption
import com.example.domain.ScreenerPreset
import com.example.ui.InRangeUiState
import com.example.ui.components.LpFormat
import com.example.ui.components.MatteCard
import com.example.ui.components.PulsingLiveDot
import com.example.ui.components.ShimmerBox
import com.example.ui.components.TokenPairAvatar
import com.example.ui.components.dexTintColor
import com.example.ui.components.rememberTickerMillis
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
import com.example.ui.theme.SpaceGroteskFontFamily
import com.example.ui.theme.ZincMuted
import com.example.ui.theme.ZincSecondary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoverScreen(
  uiState: InRangeUiState,
  onSelectDex: (DexProtocol) -> Unit,
  onSelectScreenerPreset: (ScreenerPreset) -> Unit,
  onSelectSort: (PoolSortOption) -> Unit,
  onResetScreenerSort: () -> Unit,
  onToggleWalletFilter: () -> Unit,
  onSearchChange: (String) -> Unit,
  onRefresh: () -> Unit,
  onLoadMore: () -> Unit,
  onOpenPoolLab: (PoolOpportunity) -> Unit,
  modifier: Modifier = Modifier
) {
  val pools = uiState.filteredDiscoverPools
  val nowMillis = rememberTickerMillis(15_000L)
  val listState = rememberLazyListState()
  val walletMatchedAddresses = remember(uiState.walletMatchedPools) {
    uiState.walletMatchedPools.map { it.pool.poolAddress }.toHashSet()
  }
  var showDexPicker by remember { mutableStateOf(false) }
  var showSortPicker by remember { mutableStateOf(false) }

  LaunchedEffect(
    uiState.selectedScreenerPreset,
    uiState.selectedDexFilter,
    uiState.selectedSort,
    uiState.walletOnlyFilter
  ) {
    if (listState.firstVisibleItemIndex > 2) {
      listState.scrollToItem(0)
    }
  }

  PullToRefreshBox(
    isRefreshing = (uiState.isLoadingPools || uiState.isLoadingScreener) && pools.isNotEmpty(),
    onRefresh = onRefresh,
    modifier = modifier.fillMaxSize(),
    contentAlignment = Alignment.TopCenter
  ) {
    LazyColumn(
      state = listState,
      modifier = Modifier
        .fillMaxSize()
        .widthIn(max = 680.dp),
      contentPadding = PaddingValues(bottom = 24.dp)
    ) {
      // 1. Compact Editorial Header
      item(key = "discover_header") {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 10.dp, top = 4.dp, bottom = 10.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
          ) {
            Text(
              text = "Discover",
              style = MaterialTheme.typography.headlineMedium,
              color = BoneWhite
            )
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
              if (uiState.discoverPools.isNotEmpty()) {
                PulsingLiveDot(color = SignalGreen, size = 5.dp)
                Text(
                  text = LpFormat.relativeAgo(uiState.lastPoolsUpdatedAtMillis, nowMillis),
                  style = MaterialTheme.typography.bodySmall,
                  color = ZincMuted,
                  maxLines = 1
                )
              } else {
                Text(
                  text = "Live Solana CLMM, DLMM & AMM yields",
                  style = MaterialTheme.typography.bodySmall,
                  color = ZincMuted
                )
              }
            }
          }

          IconButton(
            onClick = onRefresh,
            modifier = Modifier
              .size(48.dp)
              .testTag("discover_refresh_button")
          ) {
            if (uiState.isLoadingPools) {
              CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = BoneWhite
              )
            } else {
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

      // 2. Crisp Single-Line Filled Search Bar
      item(key = "discover_search") {
        CompactSearchBar(
          query = uiState.searchQuery,
          isSearching = uiState.isSearchingPools,
          onQueryChange = onSearchChange,
          modifier = Modifier.padding(horizontal = 20.dp)
        )
      }

      // 3. Sleek Editorial Mode Tab Bar (replaces stacked neon pill wall)
      item(key = "discover_mode_tabs") {
        Column(modifier = Modifier.padding(top = 12.dp)) {
          LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp)
          ) {
            if (uiState.isMwaConnected) {
              item(key = "tab_my_wallet") {
                EditorialModeTab(
                  label = "My Wallet (${uiState.walletMatchedPools.size})",
                  selected = uiState.walletOnlyFilter,
                  isLoading = uiState.isLoadingWalletPools,
                  showWalletIcon = true,
                  showShieldIcon = false,
                  onClick = onToggleWalletFilter,
                  modifier = Modifier.testTag("filter_my_wallet")
                )
              }
            }

            items(ScreenerPreset.entries) { preset ->
              val selected = uiState.selectedScreenerPreset == preset && !uiState.walletOnlyFilter
              val label = if (preset == ScreenerPreset.ALL_LIVE) "Top Pools" else preset.label
              EditorialModeTab(
                label = label,
                selected = selected,
                isLoading = selected && uiState.isLoadingScreener,
                showWalletIcon = false,
                showShieldIcon = preset.isQualityFiltered,
                onClick = { onSelectScreenerPreset(preset) },
                modifier = Modifier.testTag("screener_${preset.name.lowercase()}")
              )
            }
          }
          HorizontalDivider(color = HairlineSubtle, thickness = 1.dp)
        }
      }

      // 4. Compact Single-Line Filter & Sort Utility Bar
      item(key = "discover_utility_bar") {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 10.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            // DEX selector trigger
            CompactSelectorChip(
              label = if (uiState.selectedDexFilter == DexProtocol.ALL) {
                "All DEXs"
              } else {
                uiState.selectedDexFilter.shortTag
              },
              accentDotColor = if (uiState.selectedDexFilter == DexProtocol.ALL) {
                null
              } else {
                dexTintColor(uiState.selectedDexFilter)
              },
              active = uiState.selectedDexFilter != DexProtocol.ALL,
              onClick = { showDexPicker = true },
              modifier = Modifier.testTag("dex_filter_selector")
            )

            // Sort selector trigger (shows preset's default ranking unless user chose a custom sort)
            val isDefaultScreenerRanking = uiState.selectedScreenerPreset != ScreenerPreset.ALL_LIVE &&
              !uiState.hasCustomScreenerSort
            val sortLabel = if (isDefaultScreenerRanking) {
              uiState.selectedScreenerPreset.sortSummaryLabel
            } else {
              uiState.selectedSort.label
            }
            CompactSelectorChip(
              label = sortLabel,
              accentDotColor = null,
              active = uiState.hasCustomScreenerSort ||
                (uiState.selectedScreenerPreset == ScreenerPreset.ALL_LIVE &&
                  uiState.selectedSort != PoolSortOption.BEST_YIELD),
              onClick = { showSortPicker = true },
              modifier = Modifier.testTag("sort_selector")
            )
          }

          Text(
            text = if (uiState.isLoadingScreener && pools.isEmpty()) "Loading…" else "${pools.size} pools",
            style = MaterialTheme.typography.labelSmall,
            color = ZincMuted
          )
        }
      }

      // 5. Pool List (Borderless Hairline-Divided Fintech Rows)
      if ((uiState.isLoadingPools || uiState.isLoadingScreener) && pools.isEmpty()) {
        items(6) { idx ->
          PoolRowSkeleton()
          if (idx < 5) {
            HorizontalDivider(
              color = HairlineSubtle,
              modifier = Modifier.padding(start = 74.dp, end = 20.dp)
            )
          }
        }
      } else if (uiState.poolsError != null && pools.isEmpty()) {
        item(key = "discover_error") {
          Box(modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
            MatteCard {
              Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
              ) {
                Text(
                  text = "Unable to load pools right now",
                  style = MaterialTheme.typography.titleMedium,
                  color = BoneWhite
                )
                Text(
                  text = uiState.poolsError,
                  style = MaterialTheme.typography.bodySmall,
                  color = ZincMuted
                )
                OutlinedButton(
                  onClick = onRefresh,
                  shape = RoundedCornerShape(12.dp),
                  border = BorderStroke(1.dp, HairlineBorder)
                ) {
                  Text("Try Again", color = BoneWhite)
                }
              }
            }
          }
        }
      } else if (pools.isEmpty()) {
        item(key = "discover_empty") {
          Box(modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
            MatteCard {
              Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
              ) {
                Text(
                  text = if (uiState.walletOnlyFilter) "No pools match your wallet tokens yet" else "No matching Solana pools",
                  style = MaterialTheme.typography.titleMedium,
                  color = BoneWhite
                )
                Text(
                  text = if (uiState.walletOnlyFilter) {
                    "Switch back to Top Pools to explore all live Solana DEXs."
                  } else {
                    "Clear your DEX filter or search by token symbol or pool address."
                  },
                  style = MaterialTheme.typography.bodySmall,
                  color = ZincMuted
                )
                if (uiState.selectedDexFilter != DexProtocol.ALL || uiState.searchQuery.isNotEmpty()) {
                  OutlinedButton(
                    onClick = {
                      onSelectDex(DexProtocol.ALL)
                      onSearchChange("")
                    },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, HairlineBorder)
                  ) {
                    Text("Reset Filters", color = BoneWhite)
                  }
                }
              }
            }
          }
        }
      } else {
        itemsIndexed(pools, key = { _, pool -> pool.poolAddress }) { index, pool ->
          PoolMarketRow(
            pool = pool,
            isInWallet = pool.poolAddress in walletMatchedAddresses,
            showPoolAge = uiState.selectedScreenerPreset == ScreenerPreset.FRESH_LAUNCHES,
            nowMillis = nowMillis,
            onClick = { onOpenPoolLab(pool) }
          )
          if (index < pools.lastIndex) {
            HorizontalDivider(
              color = HairlineSubtle,
              thickness = 0.8.dp,
              modifier = Modifier.padding(start = 74.dp, end = 20.dp)
            )
          }
        }

        if (uiState.canLoadMoreDiscoverPools || uiState.isLoadingMorePools) {
          item(key = "discover_load_more") {
            Box(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
              contentAlignment = Alignment.Center
            ) {
              OutlinedButton(
                onClick = onLoadMore,
                enabled = !uiState.isLoadingMorePools,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(0.8.dp, HairlineBorder),
                modifier = Modifier
                  .fillMaxWidth()
                  .height(48.dp)
                  .testTag("discover_load_more_button")
              ) {
                if (uiState.isLoadingMorePools) {
                  CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = BoneWhite
                  )
                  Spacer(Modifier.width(8.dp))
                  Text(
                    text = "Loading more Solana pools…",
                    style = MaterialTheme.typography.labelLarge,
                    color = ZincSecondary
                  )
                } else {
                  Text(
                    text = "Load more pools",
                    style = MaterialTheme.typography.labelLarge,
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

  // Clean Modal Sheet for DEX Protocol Picker
  if (showDexPicker) {
    ModalBottomSheet(
      onDismissRequest = { showDexPicker = false },
      sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
      containerColor = GraphiteSurface,
      dragHandle = {
        Box(
          modifier = Modifier
            .padding(top = 12.dp, bottom = 6.dp)
            .size(width = 36.dp, height = 4.dp)
            .clip(CircleShape)
            .background(HairlineBorder)
        )
      }
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .navigationBarsPadding()
          .padding(bottom = 16.dp)
      ) {
        Text(
          text = "Filter by Solana DEX",
          style = MaterialTheme.typography.titleLarge,
          color = BoneWhite,
          modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
        )
        HorizontalDivider(color = HairlineSubtle)
        DexProtocol.entries.forEach { dex ->
          val selected = uiState.selectedDexFilter == dex
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .testTag("dex_filter_${dex.name.lowercase()}")
              .clickable {
                onSelectDex(dex)
                showDexPicker = false
              }
              .padding(horizontal = 20.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
              Box(
                modifier = Modifier
                  .size(10.dp)
                  .clip(CircleShape)
                  .background(if (dex == DexProtocol.ALL) BoneWhite else dexTintColor(dex))
              )
              Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                  text = dex.displayName,
                  style = MaterialTheme.typography.titleSmall,
                  color = BoneWhite
                )
                Text(
                  text = if (dex == DexProtocol.ALL) {
                    "All 9 Solana CLMM, DLMM & AMM venues"
                  } else {
                    dex.mechanism.badgeLabel
                  },
                  style = MaterialTheme.typography.bodySmall,
                  color = ZincMuted
                )
              }
            }
            if (selected) {
              Icon(
                imageVector = Icons.Default.Check,
                contentDescription = "Selected",
                tint = SignalGreen,
                modifier = Modifier.size(19.dp)
              )
            }
          }
        }
      }
    }
  }

  // Clean Modal Sheet for Sort Picker
  if (showSortPicker) {
    ModalBottomSheet(
      onDismissRequest = { showSortPicker = false },
      sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
      containerColor = GraphiteSurface,
      dragHandle = {
        Box(
          modifier = Modifier
            .padding(top = 12.dp, bottom = 6.dp)
            .size(width = 36.dp, height = 4.dp)
            .clip(CircleShape)
            .background(HairlineBorder)
        )
      }
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .navigationBarsPadding()
          .padding(bottom = 16.dp)
      ) {
        Text(
          text = "Sort Pools By",
          style = MaterialTheme.typography.titleLarge,
          color = BoneWhite,
          modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
        )
        HorizontalDivider(color = HairlineSubtle)
        if (uiState.selectedScreenerPreset != ScreenerPreset.ALL_LIVE) {
          val isDefault = !uiState.hasCustomScreenerSort
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .testTag("sort_preset_default")
              .clickable {
                onResetScreenerSort()
                showSortPicker = false
              }
              .padding(horizontal = 20.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
          ) {
            Column(
              modifier = Modifier.weight(1f),
              verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
              Text(
                text = "${uiState.selectedScreenerPreset.sortSummaryLabel} (Default)",
                style = MaterialTheme.typography.titleSmall,
                color = BoneWhite
              )
              Text(
                text = "Default ranking for ${uiState.selectedScreenerPreset.label}",
                style = MaterialTheme.typography.bodySmall,
                color = ZincMuted
              )
            }
            if (isDefault) {
              Icon(
                imageVector = Icons.Default.Check,
                contentDescription = "Selected",
                tint = SignalGreen,
                modifier = Modifier.size(19.dp)
              )
            }
          }
        }
        PoolSortOption.entries.forEach { sort ->
          val selected = uiState.selectedSort == sort &&
            (uiState.selectedScreenerPreset == ScreenerPreset.ALL_LIVE || uiState.hasCustomScreenerSort)
          val subtitle = when (sort) {
            PoolSortOption.BEST_YIELD -> "Highest sustainable daily fee per $1k deposited"
            PoolSortOption.MOST_ACTIVE -> "Largest 24-hour trading volume on Solana"
            PoolSortOption.DEEPEST_TVL -> "Deepest pool liquidity for lower slippage"
            PoolSortOption.TRENDING -> "Strongest 1-hour volume velocity right now"
          }
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .testTag("sort_${sort.name.lowercase()}")
              .clickable {
                onSelectSort(sort)
                showSortPicker = false
              }
              .padding(horizontal = 20.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
          ) {
            Column(
              modifier = Modifier.weight(1f),
              verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
              Text(
                text = sort.label,
                style = MaterialTheme.typography.titleSmall,
                color = BoneWhite
              )
              Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = ZincMuted
              )
            }
            if (selected) {
              Icon(
                imageVector = Icons.Default.Check,
                contentDescription = "Selected",
                tint = SignalGreen,
                modifier = Modifier.size(19.dp)
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun CompactSearchBar(
  query: String,
  isSearching: Boolean,
  onQueryChange: (String) -> Unit,
  modifier: Modifier = Modifier
) {
  var isFocused by remember { mutableStateOf(false) }

  Surface(
    modifier = modifier
      .fillMaxWidth()
      .height(44.dp),
    shape = RoundedCornerShape(13.dp),
    color = GraphiteSurface,
    border = BorderStroke(
      width = if (isFocused) 1.dp else 0.8.dp,
      color = if (isFocused) BoneWhite.copy(alpha = 0.55f) else HairlineBorder.copy(alpha = 0.7f)
    )
  ) {
    Row(
      modifier = Modifier
        .fillMaxSize()
        .padding(horizontal = 14.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      if (isSearching) {
        CircularProgressIndicator(
          modifier = Modifier.size(16.dp),
          strokeWidth = 2.dp,
          color = BoneWhite
        )
      } else {
        Icon(
          imageVector = Icons.Default.Search,
          contentDescription = null,
          tint = ZincMuted,
          modifier = Modifier.size(18.dp)
        )
      }

      Box(
        modifier = Modifier.weight(1f),
        contentAlignment = Alignment.CenterStart
      ) {
        if (query.isEmpty()) {
          Text(
            text = "Search token, pair, or address",
            style = MaterialTheme.typography.bodyMedium,
            color = ZincMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
          )
        }
        BasicTextField(
          value = query,
          onValueChange = onQueryChange,
          singleLine = true,
          textStyle = MaterialTheme.typography.bodyMedium.copy(color = BoneWhite),
          cursorBrush = SolidColor(BoneWhite),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("discover_search_input")
            .onFocusChanged { isFocused = it.isFocused }
        )
      }

      if (query.isNotEmpty()) {
        IconButton(
          onClick = { onQueryChange("") },
          modifier = Modifier
            .size(40.dp)
            .testTag("discover_clear_search_button")
        ) {
          Box(
            modifier = Modifier
              .size(24.dp)
              .clip(CircleShape)
              .background(GraphiteElevated),
            contentAlignment = Alignment.Center
          ) {
            Icon(
              imageVector = Icons.Default.Close,
              contentDescription = "Clear search",
              tint = ZincSecondary,
              modifier = Modifier.size(14.dp)
            )
          }
        }
      }
    }
  }
}

@Composable
private fun EditorialModeTab(
  label: String,
  selected: Boolean,
  isLoading: Boolean,
  showWalletIcon: Boolean,
  showShieldIcon: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier
) {
  Column(
    modifier = modifier
      .clickable(onClick = onClick)
      .padding(top = 4.dp),
    horizontalAlignment = Alignment.CenterHorizontally
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(5.dp),
      modifier = Modifier.padding(bottom = 9.dp)
    ) {
      if (isLoading) {
        CircularProgressIndicator(
          modifier = Modifier.size(11.dp),
          strokeWidth = 1.6.dp,
          color = SignalGreen
        )
      } else if (showWalletIcon) {
        Icon(
          imageVector = Icons.Default.AccountBalanceWallet,
          contentDescription = null,
          tint = if (selected) SignalGreen else ZincMuted,
          modifier = Modifier.size(13.dp)
        )
      } else if (showShieldIcon && selected) {
        Icon(
          imageVector = Icons.Default.Shield,
          contentDescription = null,
          tint = SignalGreen,
          modifier = Modifier.size(12.dp)
        )
      }

      Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        color = if (selected) BoneWhite else ZincMuted,
        maxLines = 1
      )
    }

    Box(
      modifier = Modifier
        .height(2.dp)
        .width(if (selected) 28.dp else 0.dp)
        .clip(CircleShape)
        .background(if (showWalletIcon || showShieldIcon) SignalGreen else BoneWhite)
    )
  }
}

@Composable
private fun CompactSelectorChip(
  label: String,
  accentDotColor: androidx.compose.ui.graphics.Color?,
  active: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier
) {
  Surface(
    modifier = modifier
      .minimumInteractiveComponentSize()
      .height(38.dp)
      .clip(RoundedCornerShape(10.dp))
      .clickable(onClick = onClick),
    shape = RoundedCornerShape(10.dp),
    color = if (active) GraphiteElevated else GraphiteSurface,
    border = BorderStroke(
      width = 0.8.dp,
      color = if (active) BoneWhite.copy(alpha = 0.35f) else HairlineBorder.copy(alpha = 0.65f)
    )
  ) {
    Row(
      modifier = Modifier.padding(start = 10.dp, end = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
      if (accentDotColor != null) {
        Box(
          modifier = Modifier
            .size(6.5.dp)
            .clip(CircleShape)
            .background(accentDotColor)
        )
      }
      Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color = if (active) BoneWhite else ZincSecondary,
        maxLines = 1
      )
      Icon(
        imageVector = Icons.Default.KeyboardArrowDown,
        contentDescription = null,
        tint = ZincMuted,
        modifier = Modifier.size(16.dp)
      )
    }
  }
}

@Composable
private fun PoolMarketRow(
  pool: PoolOpportunity,
  isInWallet: Boolean,
  showPoolAge: Boolean,
  nowMillis: Long,
  onClick: () -> Unit
) {
  val healthColor = when (pool.healthTier) {
    PoolHealthTier.STRONG -> SignalGreen
    PoolHealthTier.BALANCED -> ZincSecondary
    PoolHealthTier.CAUTION -> SignalAmber
    PoolHealthTier.THIN -> SignalRed
  }
  val yieldFormatted = "${LpFormat.usdCompact(pool.dailyFeePer1kUsd)}/d"
  val feePctFormatted = if (pool.feeTierBps % 100 == 0) {
    "${pool.feeTierBps / 100}%"
  } else {
    "${pool.feeTierBps / 100.0}%"
  }

  Column(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("pool_row_${pool.poolAddress.take(6)}")
      .clickable(onClick = onClick)
      .padding(horizontal = 20.dp, vertical = 14.dp),
    verticalArrangement = Arrangement.spacedBy(9.dp)
  ) {
    // Primary Scan Line: Avatar + Pair/DEX on left, Yield + 24h delta on right
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween
    ) {
      Row(
        modifier = Modifier.weight(1f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
      ) {
        TokenPairAvatar(
          baseSymbol = pool.baseSymbol,
          quoteSymbol = pool.quoteSymbol,
          baseImageUrl = pool.baseImageUrl,
          quoteImageUrl = pool.quoteImageUrl,
          dexProtocol = pool.dexProtocol,
          primarySize = 38.dp,
          ringColor = MatteBlack
        )

        Column(
          modifier = Modifier.weight(1f),
          verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
          ) {
            Text(
              text = pool.name,
              style = MaterialTheme.typography.titleMedium,
              color = BoneWhite,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f, fill = false)
            )
            if (isInWallet) {
              Box(
                modifier = Modifier
                  .clip(RoundedCornerShape(5.dp))
                  .background(SignalGreenBg)
                  .padding(horizontal = 5.dp, vertical = 1.dp)
              ) {
                Text(
                  text = "Held",
                  style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                  color = SignalGreen
                )
              }
            }
          }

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
              text = pool.resolvedDexShortLabel,
              style = MaterialTheme.typography.labelSmall,
              color = ZincSecondary,
              maxLines = 1
            )
            Text(
              text = "· $feePctFormatted",
              style = MaterialTheme.typography.labelSmall,
              color = ZincMuted,
              maxLines = 1
            )
            val ageBadge = if (showPoolAge && pool.createdAtMillis != null) {
              formatPoolAgeShort(pool.createdAtMillis, nowMillis)
            } else null
            Text(
              text = if (ageBadge != null) "· $ageBadge" else "· ${pool.healthTier.label}",
              style = MaterialTheme.typography.labelSmall,
              color = if (ageBadge != null) SignalAmber else healthColor,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
          }
        }
      }

      Spacer(Modifier.width(12.dp))

      // Right-aligned tabular yield + 24h price change
      Column(
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(2.dp)
      ) {
        Text(
          text = yieldFormatted,
          style = MaterialTheme.typography.titleMedium.copy(
            fontFamily = SpaceGroteskFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 16.sp
          ),
          color = if (pool.dailyFeePer1kUsd >= 0.5) SignalGreen else BoneWhite,
          maxLines = 1
        )
        Text(
          text = buildAnnotatedString {
            withStyle(SpanStyle(color = ZincMuted)) { append("per $1k · ") }
            withStyle(
              SpanStyle(
                color = if (pool.priceChange24hPct >= 0) SignalGreen else SignalRed,
                fontWeight = FontWeight.Medium
              )
            ) {
              append(LpFormat.signedPct(pool.priceChange24hPct))
            }
          },
          style = MaterialTheme.typography.labelSmall,
          maxLines = 1
        )
      }
    }

    // Secondary Telemetry Micro-Strip (indented cleanly to align with pair title)
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(start = 54.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      Text(
        text = buildAnnotatedString {
          withStyle(SpanStyle(color = ZincMuted)) { append("TVL ") }
          withStyle(SpanStyle(color = ZincSecondary, fontWeight = FontWeight.Medium)) {
            append(LpFormat.usdCompact(pool.reserveUsd))
          }
          withStyle(SpanStyle(color = ZincMuted)) { append("  ·  Vol ") }
          withStyle(SpanStyle(color = ZincSecondary, fontWeight = FontWeight.Medium)) {
            append(LpFormat.usdCompact(pool.volume24hUsd))
          }
        },
        style = MaterialTheme.typography.labelSmall,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f)
      )

      Spacer(Modifier.width(10.dp))

      // Sleek micro buy/sell flow meter (replaces heavy full-width neon bar)
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
      ) {
        Box(
          modifier = Modifier
            .width(42.dp)
            .height(3.dp)
            .clip(CircleShape)
            .background(SignalRed.copy(alpha = 0.45f))
        ) {
          val buyFrac = (pool.buyPressurePct / 100f).coerceIn(0.08f, 0.92f)
          Box(
            modifier = Modifier
              .fillMaxWidth(buyFrac)
              .height(3.dp)
              .clip(CircleShape)
              .background(SignalGreen.copy(alpha = 0.9f))
          )
        }
        Text(
          text = "${pool.buyPressurePct}% buy",
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
          color = ZincMuted,
          maxLines = 1
        )
      }
    }
  }
}

@Composable
private fun PoolRowSkeleton() {
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 20.dp, vertical = 14.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp)
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
      ) {
        ShimmerBox(modifier = Modifier.size(width = 44.dp, height = 38.dp), cornerRadius = 19.dp)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          ShimmerBox(modifier = Modifier.size(width = 112.dp, height = 15.dp))
          ShimmerBox(modifier = Modifier.size(width = 140.dp, height = 11.dp))
        }
      }
      Column(
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(6.dp)
      ) {
        ShimmerBox(modifier = Modifier.size(width = 64.dp, height = 16.dp))
        ShimmerBox(modifier = Modifier.size(width = 76.dp, height = 11.dp))
      }
    }
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(start = 54.dp),
      horizontalArrangement = Arrangement.SpaceBetween
    ) {
      ShimmerBox(modifier = Modifier.size(width = 136.dp, height = 10.dp))
      ShimmerBox(modifier = Modifier.size(width = 76.dp, height = 10.dp))
    }
  }
}

private fun formatPoolAgeShort(createdAtMillis: Long, nowMillis: Long): String {
  val diffMins = ((nowMillis - createdAtMillis) / 60_000L).coerceAtLeast(1L)
  return when {
    diffMins < 60L -> "${diffMins}m old"
    diffMins < 1440L -> "${diffMins / 60L}h old"
    else -> "${diffMins / 1440L}d old"
  }
}
