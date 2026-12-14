package com.example.ui.sheets

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Info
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
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.DlmmShape
import com.example.domain.LpDepositPlan
import com.example.domain.OhlcvCandle
import com.example.domain.PoolMechanism
import com.example.domain.PoolOpportunity
import com.example.ui.RangeLabState
import com.example.ui.components.DeployPrepCard
import com.example.ui.components.FintechRangeSlider
import com.example.ui.components.LpFormat
import com.example.ui.components.OhlcvRangeChart
import com.example.ui.components.PoolMarketFlowCard
import com.example.ui.components.ProtocolLiquidityProfileCard
import com.example.ui.components.PulsingLiveDot
import com.example.ui.components.TokenPairAvatar
import com.example.ui.components.dexTintColor
import com.example.ui.components.healthTierColors
import com.example.ui.theme.BoneWhite
import com.example.ui.theme.GraphiteElevated
import com.example.ui.theme.GraphiteSurface
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.HairlineSubtle
import com.example.ui.theme.MatteBlack
import com.example.ui.theme.MonoValueStyle
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.SignalGreen
import com.example.ui.theme.SignalRed
import com.example.ui.theme.SpaceGroteskFontFamily
import com.example.ui.theme.ZincMuted
import com.example.ui.theme.ZincSecondary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private enum class RangeLabSection(val label: String) {
  RANGE("Range"),
  FLOW("Flow"),
  INTEL("Intel")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RangeLabSheet(
  state: RangeLabState,
  depositPlan: LpDepositPlan,
  onDismiss: () -> Unit,
  onChangeTimeframe: (String) -> Unit,
  onUpdateBounds: (Float, Float) -> Unit,
  onUpdateExactPrices: (Double?, Double?) -> Unit,
  onUpdateAlertGuards: (Float?, Float?, Float?) -> Unit,
  onUpdateDeposit: (Double) -> Unit,
  onSelectShape: (DlmmShape) -> Unit,
  onSavePosition: () -> Unit,
  onSaveWatchlist: () -> Unit,
  onSwitchPool: (PoolOpportunity) -> Unit,
  onOpenRebalance: () -> Unit,
  onOpenRatioPrepSwap: () -> Unit,
  onSelectTradeMinVolume: (Double) -> Unit,
  onNotifyCopied: (String) -> Unit,
  onOpenExternalUrl: (String) -> Unit
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val haptic = LocalHapticFeedback.current
  val context = LocalContext.current
  val pool = state.pool
  val eval = state.projectedEval
  val backtest = state.timeInRangeBacktest

  var selectedSection by remember(pool.poolAddress) { mutableStateOf(RangeLabSection.RANGE) }
  var scrubbedCandle by remember(pool.poolAddress, state.timeframe) { mutableStateOf<OhlcvCandle?>(null) }
  var lastLowerTick by remember(pool.poolAddress) { mutableIntStateOf(state.lowerPctOffset.roundToInt()) }
  var lastUpperTick by remember(pool.poolAddress) { mutableIntStateOf(state.upperPctOffset.roundToInt()) }
  var showCustomDeposit by remember(pool.poolAddress) { mutableStateOf(false) }
  var showAlertGuards by remember(pool.poolAddress) { mutableStateOf(false) }
  var editingPriceBound by remember(pool.poolAddress) { mutableStateOf<String?>(null) } // "min" or "max"
  var exactPriceText by remember(pool.poolAddress) { mutableStateOf("") }
  var showChartGuide by remember(pool.poolAddress) { mutableStateOf(false) }
  var customDepositText by remember(pool.poolAddress) {
    mutableStateOf(state.depositUsd.roundToInt().toString())
  }
  val scrubFmt = remember { SimpleDateFormat("MMM d, HH:mm", Locale.US) }

  val windowLabel = when (state.timeframe) {
    "minute" -> "12h"
    "day" -> "30d"
    else -> "72h"
  }

  val displayPrice = scrubbedCandle?.close ?: pool.pairRatio
  val scrubbedInRange = displayPrice in state.minRatio..state.maxRatio

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = GraphiteSurface,
    contentColor = BoneWhite,
    dragHandle = {
      Box(
        modifier = Modifier
          .padding(top = 10.dp, bottom = 4.dp)
          .width(36.dp)
          .height(4.dp)
          .clip(CircleShape)
          .background(HairlineBorder)
      )
    }
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      // Scrollable Inspector Body
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .weight(1f, fill = false)
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 20.dp)
          .padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
      ) {
        // 1. Clean 2-Line Header (full pair name breathing room, no truncation)
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp)
          ) {
            TokenPairAvatar(
              baseSymbol = pool.baseSymbol,
              quoteSymbol = pool.quoteSymbol,
              baseImageUrl = pool.baseImageUrl,
              quoteImageUrl = pool.quoteImageUrl,
              dexProtocol = pool.dexProtocol,
              primarySize = 38.dp,
              ringColor = GraphiteSurface
            )
            Column(
              modifier = Modifier.weight(1f),
              verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
              Text(
                text = pool.name,
                style = MaterialTheme.typography.titleLarge,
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
                  text = "${pool.dexProtocol.shortTag} · TVL ${LpFormat.usdCompact(pool.reserveUsd)} · Vol ${LpFormat.usdCompact(pool.volume24hUsd)}",
                  style = MaterialTheme.typography.labelSmall,
                  color = ZincSecondary,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.weight(1f, fill = false)
                )
                Text(
                  text = LpFormat.signedPct(pool.priceChange24hPct),
                  style = MaterialTheme.typography.labelSmall,
                  fontWeight = FontWeight.SemiBold,
                  color = if (pool.priceChange24hPct >= 0) SignalGreen else SignalRed
                )
              }
            }
          }

          IconButton(
            onClick = onDismiss,
            modifier = Modifier
              .size(48.dp)
              .testTag("range_lab_close_button")
          ) {
            Icon(
              imageVector = Icons.Default.Close,
              contentDescription = "Close Range Lab",
              tint = ZincSecondary,
              modifier = Modifier.size(20.dp)
            )
          }
        }

        // 2. Hero Live Price + Unified Timeframe Segmented Switcher
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.Bottom
        ) {
          Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
          ) {
            Text(
              text = LpFormat.ratio(displayPrice),
              style = MaterialTheme.typography.headlineMedium.copy(
                fontFamily = SpaceGroteskFontFamily,
                fontWeight = FontWeight.Bold
              ),
              color = BoneWhite,
              maxLines = 1
            )
            val activeScrub = scrubbedCandle
            if (activeScrub != null) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
              ) {
                Box(
                  modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(if (scrubbedInRange) SignalGreen else SignalRed)
                )
                Text(
                  text = "${scrubFmt.format(Date(activeScrub.timestampSeconds * 1000L))} · ${if (scrubbedInRange) "In range" else "Out of range"}",
                  style = MaterialTheme.typography.labelSmall,
                  color = if (scrubbedInRange) SignalGreen else SignalRed,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis
                )
              }
              Text(
                text = "H ${LpFormat.ratio(activeScrub.high)} · L ${LpFormat.ratio(activeScrub.low)}",
                style = MonoValueStyle.copy(fontSize = 10.5.sp),
                color = ZincSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
              )
            } else {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
              ) {
                if (state.isStreamingLive) {
                  PulsingLiveDot(color = SignalGreen, size = 5.dp)
                  Text(
                    text = "Live · drag chart to scrub",
                    style = MaterialTheme.typography.labelSmall,
                    color = ZincMuted
                  )
                } else {
                  Text(
                    text = "${pool.baseSymbol} per ${pool.quoteSymbol} · drag to scrub",
                    style = MaterialTheme.typography.labelSmall,
                    color = ZincMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                  )
                }
              }
            }
          }

          Spacer(Modifier.width(10.dp))

          // Sleek unified timeframe segmented bar
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = MatteBlack,
            border = BorderStroke(0.8.dp, HairlineSubtle)
          ) {
            Row(
              modifier = Modifier.padding(2.dp),
              horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
              listOf("minute" to "15M", "hour" to "1H", "day" to "1D").forEach { (tfKey, label) ->
                val selected = state.timeframe == tfKey
                Box(
                  modifier = Modifier
                    .testTag("timeframe_${label.lowercase()}")
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (selected) BoneWhite else Color.Transparent)
                    .clickable { onChangeTimeframe(tfKey) }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                  contentAlignment = Alignment.Center
                ) {
                  Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (selected) MatteBlack else ZincMuted
                  )
                }
              }
            }
          }
        }

        // 3. Clean Interactive OHLCV Chart + Quiet Backtest Strip + Plain-English Guide Trigger
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
          if (state.isLoadingChart && state.candles.isEmpty()) {
            Surface(
              shape = RoundedCornerShape(14.dp),
              color = MatteBlack,
              border = BorderStroke(0.8.dp, HairlineSubtle),
              modifier = Modifier
                .fillMaxWidth()
                .height(186.dp)
            ) {
              Box(contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                  color = BoneWhite,
                  strokeWidth = 2.dp,
                  modifier = Modifier.size(22.dp)
                )
              }
            }
          } else {
            OhlcvRangeChart(
              candles = state.candles,
              currentRatio = pool.pairRatio,
              minRatio = state.minRatio,
              maxRatio = state.maxRatio,
              showHeader = false,
              onScrubChange = { scrubbedCandle = it }
            )
          }

          Row(
            modifier = Modifier
              .fillMaxWidth()
              .testTag("range_lab_backtest_row"),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            if (backtest != null) {
              val btColor = when {
                backtest.inRangePct >= 75 -> SignalGreen
                backtest.inRangePct >= 45 -> SignalAmber
                else -> SignalRed
              }
              Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp)
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                  Box(
                    modifier = Modifier
                      .size(6.dp)
                      .clip(CircleShape)
                      .background(btColor)
                  )
                  Text(
                    text = "${backtest.inRangePct}% in range ($windowLabel)",
                    style = MaterialTheme.typography.labelMedium,
                    color = btColor
                  )
                  Text(
                    text = "· ${backtest.summaryLabel}",
                    style = MaterialTheme.typography.labelSmall,
                    color = ZincMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                  )
                }
              }
            } else {
              Text(
                text = "Drag chart to inspect candle highs & lows",
                style = MaterialTheme.typography.labelSmall,
                color = ZincMuted,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
              )
            }

            IconButton(
              onClick = { showChartGuide = true },
              modifier = Modifier
                .size(48.dp)
                .testTag("range_lab_chart_guide_button")
            ) {
              Icon(
                imageVector = Icons.Outlined.Info,
                contentDescription = "How to read Range Lab chart and metrics",
                tint = ZincSecondary,
                modifier = Modifier.size(18.dp)
              )
            }
          }
        }

        // 4. Focused 3-Tab Editorial Inspector Bar (Range | Flow | Intel + optional Compare Venues pill)
        Column {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
              RangeLabSection.entries.forEach { section ->
                val selected = selectedSection == section
                Column(
                  modifier = Modifier
                    .testTag("range_lab_tab_${section.name.lowercase()}")
                    .clickable { selectedSection = section }
                    .padding(top = 2.dp),
                  horizontalAlignment = Alignment.CenterHorizontally
                ) {
                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.padding(bottom = 8.dp)
                  ) {
                    Text(
                      text = section.label,
                      style = MaterialTheme.typography.labelLarge,
                      fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                      color = if (selected) BoneWhite else ZincMuted
                    )
                    if (section == RangeLabSection.FLOW && state.isStreamingLive) {
                      Box(
                        modifier = Modifier
                          .size(5.5.dp)
                          .clip(CircleShape)
                          .background(SignalGreen)
                      )
                    } else if (section == RangeLabSection.INTEL) {
                      Text(
                        text = "${pool.healthScore}",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                        color = if (selected) ZincSecondary else ZincMuted
                      )
                    }
                  }
                  Box(
                    modifier = Modifier
                      .height(2.dp)
                      .width(if (selected) 32.dp else 0.dp)
                      .clip(CircleShape)
                      .background(BoneWhite)
                  )
                }
              }
            }

            if (state.alternativePools.isNotEmpty() && selectedSection != RangeLabSection.INTEL) {
              Surface(
                shape = CircleShape,
                color = MatteBlack,
                border = BorderStroke(0.8.dp, HairlineBorder),
                modifier = Modifier
                  .padding(bottom = 6.dp)
                  .clip(CircleShape)
                  .clickable { selectedSection = RangeLabSection.INTEL }
                  .testTag("range_lab_compare_venues_pill")
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                  Text(
                    text = "${state.alternativePools.size + 1} venues",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                    color = BoneWhite
                  )
                  Icon(
                    imageVector = Icons.Default.ChevronRight,
                    contentDescription = "Compare venues",
                    tint = ZincSecondary,
                    modifier = Modifier.size(13.dp)
                  )
                }
              }
            }
          }
          HorizontalDivider(color = HairlineSubtle, thickness = 1.dp)
        }

        // 5. Tab Content
        when (selectedSection) {
          RangeLabSection.RANGE -> {
            // Instant 3-Stat Projection Strip (updates live as sliders move)
            val dailyFeeValue = if (state.isSingleSided) {
              "${LpFormat.usdCompact(state.projectedActiveDailyFeeUsd)}/d"
            } else {
              "${LpFormat.usdCompact(eval.estimatedDailyFeeUsd)}/d"
            }
            val dailyFeeSub = when {
              pool.dexProtocol.isFullRangeAmm -> "always active"
              state.isSingleSided -> "once in range"
              backtest != null && backtest.inRangePct < 95 -> {
                val effectiveDaily = eval.estimatedDailyFeeUsd * (backtest.inRangePct / 100.0)
                "~${LpFormat.usdCompact(effectiveDaily)}/d @ ${backtest.inRangePct}%"
              }
              else -> "while active"
            }
            Surface(
              shape = RoundedCornerShape(14.dp),
              color = MatteBlack,
              border = BorderStroke(0.8.dp, HairlineSubtle),
              modifier = Modifier.fillMaxWidth()
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .height(IntrinsicSize.Min)
                  .padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
              ) {
                LabProjectionCell(
                  label = "Daily Fees",
                  value = dailyFeeValue,
                  subLabel = dailyFeeSub,
                  valueColor = if (state.isSingleSided) SignalAmber else SignalGreen,
                  modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp)
                )
                VerticalDivider(color = HairlineSubtle, thickness = 0.8.dp, modifier = Modifier.fillMaxHeight())
                LabProjectionCell(
                  label = "Edge IL",
                  value = "-${String.format(Locale.US, "%.2f%%", state.worstCaseBoundIlPct)}",
                  subLabel = if (pool.dexProtocol.isFullRangeAmm) "at alerts" else "at bounds",
                  valueColor = if (state.worstCaseBoundIlPct > 4.0) SignalAmber else BoneWhite,
                  modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp)
                )
                VerticalDivider(color = HairlineSubtle, thickness = 0.8.dp, modifier = Modifier.fillMaxHeight())
                LabProjectionCell(
                  label = "Efficiency",
                  value = "${String.format(Locale.US, "%.1fx", eval.capitalEfficiencyMultiplier)}",
                  subLabel = if (pool.dexProtocol.isFullRangeAmm) "full-range" else "vs full-range",
                  valueColor = BoneWhite,
                  modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp)
                )
              }
            }

            // Sleek Width Presets + Slim Fintech Range Sliders + Tap-to-Type Exact Prices
            val isTight = state.isTightPeggedPair
            val widthPresets = if (isTight) {
              listOf(
                Triple("±0.2%", -0.2f, 0.2f),
                Triple("±0.5%", -0.5f, 0.5f),
                Triple("±1.5%", -1.5f, 1.5f)
              )
            } else {
              listOf(
                Triple("±5%", -5f, 5f),
                Triple("±15%", -15f, 15f),
                Triple("±30%", -30f, 30f)
              )
            }
            val lowerSliderRange = if (isTight) -5f..4.8f else -70f..40f
            val upperSliderRange = if (isTight) -4.8f..5f else -40f..110f

            fun fmtOffset(v: Float): String {
              val sign = if (v >= 0f) "+" else ""
              return if (isTight) {
                "$sign${String.format(Locale.US, "%.1f%%", v)}"
              } else {
                "$sign${v.roundToInt()}%"
              }
            }

            Surface(
              shape = RoundedCornerShape(14.dp),
              color = MatteBlack,
              border = BorderStroke(0.8.dp, HairlineSubtle),
              modifier = Modifier.fillMaxWidth()
            ) {
              Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically
                ) {
                  Column {
                    Text(
                      text = if (pool.dexProtocol.isFullRangeAmm) "Alert Bounds" else "Price Bounds",
                      style = MaterialTheme.typography.titleSmall,
                      color = BoneWhite
                    )
                    if (isTight) {
                      Text(
                        text = "Pegged pair · fine scale",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = SignalGreen
                      )
                    }
                  }
                  // Segmented width presets
                  Surface(
                    shape = RoundedCornerShape(9.dp),
                    color = GraphiteElevated
                  ) {
                    Row(
                      modifier = Modifier.padding(2.dp),
                      horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                      widthPresets.forEach { (label, low, high) ->
                        val tol = if (isTight) 0.06f else 0.6f
                        val selected = kotlin.math.abs(state.lowerPctOffset - low) < tol &&
                          kotlin.math.abs(state.upperPctOffset - high) < tol
                        Box(
                          modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .background(if (selected) BoneWhite else Color.Transparent)
                            .clickable {
                              haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                              editingPriceBound = null
                              onUpdateBounds(low, high)
                            }
                            .padding(horizontal = 9.dp, vertical = 5.dp)
                        ) {
                          Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (selected) MatteBlack else ZincSecondary
                          )
                        }
                      }
                    }
                  }
                }

                // Single-sided indicator chip (only shown when bounds sit cleanly above or below spot)
                AnimatedVisibility(visible = state.isSingleSided) {
                  val sideLabel = if (state.isSingleSidedAboveSpot) {
                    "Single-sided · 100% ${pool.baseSymbol} · enters at ${LpFormat.ratio(state.minRatio)}"
                  } else {
                    "Single-sided · 100% ${pool.quoteSymbol} · enters at ${LpFormat.ratio(state.maxRatio)}"
                  }
                  Surface(
                    shape = RoundedCornerShape(9.dp),
                    color = SignalAmber.copy(alpha = 0.12f),
                    border = BorderStroke(0.7.dp, SignalAmber.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                  ) {
                    Text(
                      text = sideLabel,
                      style = MaterialTheme.typography.labelSmall,
                      color = SignalAmber,
                      modifier = Modifier
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .testTag("range_lab_single_sided_banner")
                    )
                  }
                }

                // Lower bound slim slider + tap-to-type exact price
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                  ) {
                    Text(
                      text = "Lower (${fmtOffset(state.lowerPctOffset)})",
                      style = MaterialTheme.typography.labelMedium,
                      color = ZincSecondary
                    )
                    Row(
                      modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .clickable {
                          if (editingPriceBound == "min") {
                            editingPriceBound = null
                          } else {
                            exactPriceText = formatEditablePrice(state.minRatio)
                            editingPriceBound = "min"
                          }
                        }
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                        .testTag("edit_lower_price_button"),
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                      Text(
                        text = LpFormat.ratio(state.minRatio),
                        style = MonoValueStyle,
                        color = if (editingPriceBound == "min") SignalGreen else BoneWhite
                      )
                      Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = "Type exact lower price",
                        tint = if (editingPriceBound == "min") SignalGreen else ZincMuted,
                        modifier = Modifier.size(12.dp)
                      )
                    }
                  }
                  AnimatedVisibility(visible = editingPriceBound == "min") {
                    ExactPriceInlineEditor(
                      label = "Exact lower price (${pool.baseSymbol}/${pool.quoteSymbol})",
                      value = exactPriceText,
                      onValueChange = { exactPriceText = it },
                      onApply = {
                        exactPriceText.toDoubleOrNull()?.let { parsed ->
                          onUpdateExactPrices(parsed, null)
                        }
                        editingPriceBound = null
                      },
                      testTag = "exact_lower_price_input"
                    )
                  }
                  FintechRangeSlider(
                    value = state.lowerPctOffset.coerceIn(lowerSliderRange.start, lowerSliderRange.endInclusive),
                    onValueChange = { next ->
                      val rounded = (next * if (isTight) 10f else 1f).roundToInt()
                      if (rounded != lastLowerTick) {
                        lastLowerTick = rounded
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                      }
                      editingPriceBound = null
                      onUpdateBounds(next, state.upperPctOffset)
                    },
                    valueRange = lowerSliderRange,
                    modifier = Modifier.testTag("lower_bound_slider")
                  )
                }

                HorizontalDivider(color = HairlineSubtle, thickness = 0.7.dp)

                // Upper bound slim slider + tap-to-type exact price
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                  ) {
                    Text(
                      text = "Upper (${fmtOffset(state.upperPctOffset)})",
                      style = MaterialTheme.typography.labelMedium,
                      color = ZincSecondary
                    )
                    Row(
                      modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .clickable {
                          if (editingPriceBound == "max") {
                            editingPriceBound = null
                          } else {
                            exactPriceText = formatEditablePrice(state.maxRatio)
                            editingPriceBound = "max"
                          }
                        }
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                        .testTag("edit_upper_price_button"),
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                      Text(
                        text = LpFormat.ratio(state.maxRatio),
                        style = MonoValueStyle,
                        color = if (editingPriceBound == "max") SignalGreen else BoneWhite
                      )
                      Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = "Type exact upper price",
                        tint = if (editingPriceBound == "max") SignalGreen else ZincMuted,
                        modifier = Modifier.size(12.dp)
                      )
                    }
                  }
                  AnimatedVisibility(visible = editingPriceBound == "max") {
                    ExactPriceInlineEditor(
                      label = "Exact upper price (${pool.baseSymbol}/${pool.quoteSymbol})",
                      value = exactPriceText,
                      onValueChange = { exactPriceText = it },
                      onApply = {
                        exactPriceText.toDoubleOrNull()?.let { parsed ->
                          onUpdateExactPrices(null, parsed)
                        }
                        editingPriceBound = null
                      },
                      testTag = "exact_upper_price_input"
                    )
                  }
                  FintechRangeSlider(
                    value = state.upperPctOffset.coerceIn(upperSliderRange.start, upperSliderRange.endInclusive),
                    onValueChange = { next ->
                      val rounded = (next * if (isTight) 10f else 1f).roundToInt()
                      if (rounded != lastUpperTick) {
                        lastUpperTick = rounded
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                      }
                      editingPriceBound = null
                      onUpdateBounds(state.lowerPctOffset, next)
                    },
                    valueRange = upperSliderRange,
                    modifier = Modifier.testTag("upper_bound_slider")
                  )
                }

                HorizontalDivider(color = HairlineSubtle, thickness = 0.7.dp)

                val boundsHint = when {
                  pool.dexProtocol.isFullRangeAmm ->
                    "Full-range AMM: liquidity earns fees at all prices. Bounds set your exit alerts."
                  state.isSingleSidedAboveSpot ->
                    "Single-sided sell/DCA band: starts 100% ${pool.baseSymbol} and earns fees once price rises above ${LpFormat.ratio(state.minRatio)}."
                  state.isSingleSidedBelowSpot ->
                    "Single-sided buy/DCA band: starts 100% ${pool.quoteSymbol} and earns fees once price dips below ${LpFormat.ratio(state.maxRatio)}."
                  backtest != null && backtest.inRangePct < 50 ->
                    "Price spent most of the $windowLabel window outside this band — widen bounds for steadier fees."
                  backtest != null && backtest.inRangePct >= 80 && backtest.wickTestCandles > 0 ->
                    "Closes stayed inside, with ${backtest.wickTestCandles} wick spike${if (backtest.wickTestCandles == 1) "" else "s"} testing your edges."
                  eval.capitalEfficiencyMultiplier >= 8.0 ->
                    "Tight band boosts fee rate ${String.format(Locale.US, "%.1fx", eval.capitalEfficiencyMultiplier)}, but needs active monitoring near edges."
                  else ->
                    "Balanced band: higher fee density than full-range with room for normal swings. Tap any price to type exact bounds."
                }
                Text(
                  text = boundsHint,
                  style = MaterialTheme.typography.bodySmall,
                  color = ZincSecondary,
                  modifier = Modifier.testTag("range_lab_bounds_hint")
                )
              }
            }

            // Clean Simulated Deposit Selector (consistent $500 / $1K / $2.5K / $5K / Custom)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
              ) {
                Text(
                  text = "Deposit Size",
                  style = MaterialTheme.typography.titleSmall,
                  color = BoneWhite
                )
                Text(
                  text = formatCleanDepositUsd(state.depositUsd),
                  style = MaterialTheme.typography.titleSmall,
                  color = SignalGreen
                )
              }

              Surface(
                shape = RoundedCornerShape(11.dp),
                color = MatteBlack,
                border = BorderStroke(0.8.dp, HairlineSubtle),
                modifier = Modifier.fillMaxWidth()
              ) {
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(3.dp),
                  horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                  listOf(
                    500.0 to "$500",
                    1000.0 to "$1K",
                    2500.0 to "$2.5K",
                    5000.0 to "$5K"
                  ).forEach { (amount, label) ->
                    val selected = !showCustomDeposit && state.depositUsd.roundToInt() == amount.roundToInt()
                    Box(
                      modifier = Modifier
                        .weight(1f)
                        .height(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selected) BoneWhite else Color.Transparent)
                        .clickable {
                          showCustomDeposit = false
                          customDepositText = amount.roundToInt().toString()
                          onUpdateDeposit(amount)
                        },
                      contentAlignment = Alignment.Center
                    ) {
                      Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (selected) MatteBlack else ZincSecondary
                      )
                    }
                  }
                  Box(
                    modifier = Modifier
                      .weight(1f)
                      .height(34.dp)
                      .testTag("range_lab_custom_deposit_toggle")
                      .clip(RoundedCornerShape(8.dp))
                      .background(if (showCustomDeposit) BoneWhite else Color.Transparent)
                      .clickable {
                        showCustomDeposit = !showCustomDeposit
                        if (showCustomDeposit) {
                          customDepositText = state.depositUsd.roundToInt().toString()
                        }
                      },
                    contentAlignment = Alignment.Center
                  ) {
                    Text(
                      text = "Custom",
                      style = MaterialTheme.typography.labelMedium,
                      color = if (showCustomDeposit) MatteBlack else ZincSecondary
                    )
                  }
                }
              }

              AnimatedVisibility(visible = showCustomDeposit) {
                OutlinedTextField(
                  value = customDepositText,
                  onValueChange = { raw ->
                    val clean = raw.filter { it.isDigit() || it == '.' }
                    if (clean.count { it == '.' } <= 1 && clean.length <= 9) {
                      customDepositText = clean
                      clean.toDoubleOrNull()?.let { parsed ->
                        if (parsed >= 10.0) onUpdateDeposit(parsed)
                      }
                    }
                  },
                  prefix = { Text("$", color = ZincSecondary) },
                  suffix = { Text("USD", style = MaterialTheme.typography.labelSmall, color = ZincMuted) },
                  placeholder = { Text("Enter deposit ($10 – $500,000)", color = ZincMuted) },
                  singleLine = true,
                  keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                  shape = RoundedCornerShape(12.dp),
                  colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = BoneWhite.copy(alpha = 0.65f),
                    unfocusedBorderColor = HairlineBorder,
                    focusedContainerColor = MatteBlack,
                    unfocusedContainerColor = MatteBlack,
                    focusedTextColor = BoneWhite,
                    unfocusedTextColor = BoneWhite
                  ),
                  modifier = Modifier
                    .fillMaxWidth()
                    .testTag("range_lab_custom_deposit_input")
                )
              }
            }

            // Collapsible 1-Line Per-Position Alert Guards (progressive disclosure)
            AlertGuardsCollapsibleCard(
              nearEdgePct = state.nearEdgeBufferPct,
              maxIlPct = state.maxIlAlertPct,
              tvlFloorMultiplier = state.liquidityFloorMultiplier,
              expanded = showAlertGuards,
              onToggleExpand = { showAlertGuards = !showAlertGuards },
              onUpdateGuards = onUpdateAlertGuards
            )

            // Protocol Liquidity Curve / DLMM Bins
            ProtocolLiquidityProfileCard(
              pool = pool,
              minRatio = state.minRatio,
              maxRatio = state.maxRatio,
              selectedShape = state.dlmmShape,
              depositPlan = depositPlan,
              onSelectShape = onSelectShape
            )

            // Clean 2-Step Split & Deploy Block
            DeployPrepCard(
              pool = pool,
              depositPlan = depositPlan,
              minRatio = state.minRatio,
              maxRatio = state.maxRatio,
              selectedShape = state.dlmmShape,
              onPrepRatioSwap = onOpenRatioPrepSwap,
              onCopyAndOpenDex = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                val shapeInfo = if (pool.dexProtocol.mechanism == PoolMechanism.DLMM_BINS) {
                  " | Shape: ${state.dlmmShape.label} (~${depositPlan.estimatedBinCount} bins)"
                } else ""
                val summary = buildString {
                  append("${pool.dexProtocol.displayName} ${pool.name}$shapeInfo")
                  append(" | Range: ${LpFormat.ratio(state.minRatio)} – ${LpFormat.ratio(state.maxRatio)}")
                  append(" | Split: ${depositPlan.basePct}% ${pool.baseSymbol} / ${depositPlan.quotePct}% ${pool.quoteSymbol}")
                  append(" (${LpFormat.usdCompact(state.depositUsd)})")
                }
                val clipboard = context.getSystemService(ClipboardManager::class.java)
                clipboard?.setPrimaryClip(ClipData.newPlainText("InRange LP Plan", summary))
                onNotifyCopied("Copied range bounds — opening ${pool.dexProtocol.displayName}")
                onOpenExternalUrl(pool.dexProtocol.poolDeepLinkUrl(pool.poolAddress))
              }
            )
          }

          RangeLabSection.FLOW -> {
            PoolMarketFlowCard(
              pool = pool,
              liveStats = state.liveStats,
              isStreamingLive = state.isStreamingLive,
              trades = state.recentTrades,
              isLoadingTrades = state.isLoadingTrades,
              tradeMinVolumeUsd = state.tradeMinVolumeUsd,
              liquidityEvents = state.liquidityEvents,
              isLoadingLiquidityEvents = state.isLoadingLiquidityEvents,
              onSelectTradeMinVolume = onSelectTradeMinVolume
            )
          }

          RangeLabSection.INTEL -> {
            PoolIntelSection(
              state = state,
              onSwitchPool = onSwitchPool
            )
          }
        }
      }

      // Pinned Sticky Action Footer (Swap | Watchlist Bookmark | Primary Guard CTA)
      HorizontalDivider(color = HairlineSubtle, thickness = 1.dp)
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .background(GraphiteSurface)
          .navigationBarsPadding()
          .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        OutlinedButton(
          onClick = onOpenRebalance,
          border = BorderStroke(0.8.dp, HairlineBorder),
          shape = RoundedCornerShape(13.dp),
          contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp),
          modifier = Modifier
            .height(48.dp)
            .testTag("open_rebalance_from_lab_button")
        ) {
          Icon(
            imageVector = Icons.Default.SwapHoriz,
            contentDescription = null,
            tint = BoneWhite,
            modifier = Modifier.size(16.dp)
          )
          Spacer(Modifier.width(5.dp))
          Text(
            text = "Swap",
            style = MaterialTheme.typography.labelLarge,
            color = BoneWhite,
            maxLines = 1,
            softWrap = false
          )
        }

        Surface(
          shape = RoundedCornerShape(13.dp),
          color = if (state.isEditingWatchlist) SignalAmber.copy(alpha = 0.14f) else Color.Transparent,
          border = BorderStroke(
            0.8.dp,
            if (state.isEditingWatchlist) SignalAmber.copy(alpha = 0.55f) else HairlineBorder
          ),
          modifier = Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(13.dp))
            .clickable {
              haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              onSaveWatchlist()
            }
            .testTag("save_watchlist_button")
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector = if (state.isEditingWatchlist) Icons.Default.Bookmark else Icons.Outlined.BookmarkBorder,
              contentDescription = if (state.isEditingWatchlist) "Update Watchlist item" else "Save to Watchlist",
              tint = if (state.isEditingWatchlist) SignalAmber else BoneWhite,
              modifier = Modifier.size(20.dp)
            )
          }
        }

        Button(
          onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            onSavePosition()
          },
          colors = ButtonDefaults.buttonColors(
            containerColor = BoneWhite,
            contentColor = MatteBlack
          ),
          shape = RoundedCornerShape(13.dp),
          contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp),
          modifier = Modifier
            .weight(1f)
            .height(48.dp)
            .testTag("save_range_position_button")
        ) {
          Icon(
            imageVector = Icons.Default.Shield,
            contentDescription = null,
            modifier = Modifier.size(16.dp)
          )
          Spacer(Modifier.width(6.dp))
          Text(
            text = when {
              state.isEditingWatchlist -> "Move to Active"
              state.editingPositionId != null -> "Update Guard"
              else -> "Guard Range"
            },
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
          )
        }
      }
    }
  }

  if (showChartGuide) {
    HowToReadRangeLabSheet(
      isFullRangeAmm = pool.dexProtocol.isFullRangeAmm,
      onDismiss = { showChartGuide = false }
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HowToReadRangeLabSheet(
  isFullRangeAmm: Boolean,
  onDismiss: () -> Unit
) {
  val guideSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = guideSheetState,
    containerColor = GraphiteSurface,
    contentColor = BoneWhite,
    dragHandle = {
      Box(
        modifier = Modifier
          .padding(top = 10.dp, bottom = 4.dp)
          .width(36.dp)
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
        .padding(bottom = 18.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text(
          text = "How to Read Range Lab",
          style = MaterialTheme.typography.titleLarge,
          color = BoneWhite
        )
        IconButton(
          onClick = onDismiss,
          modifier = Modifier.size(48.dp)
        ) {
          Icon(
            imageVector = Icons.Default.Close,
            contentDescription = "Close Range Lab guide",
            tint = ZincSecondary,
            modifier = Modifier.size(20.dp)
          )
        }
      }

      GuideTopicItem(
        accentColor = SignalGreen,
        title = "Green Band (Max & Min Lines)",
        body = if (isFullRangeAmm) {
          "This is a full-range AMM, so your deposit earns trading fees at every price. Drag the dashed Max and Min lines to set your custom alert triggers."
        } else {
          "The dashed Max and Min lines mark your active price range. On concentrated pools, you earn trading fees only while the market price stays inside this green band."
        }
      )
      HorizontalDivider(color = HairlineSubtle, thickness = 0.8.dp)

      GuideTopicItem(
        accentColor = SignalAmber,
        title = "White Line vs. Wick Ribbon",
        body = "The crisp white line follows candle closes. The faint shadow behind it reveals each candle's full high–low swing, and amber ticks highlight wicks that poked past your bounds. Drag across the chart to inspect exact H/L values."
      )
      HorizontalDivider(color = HairlineSubtle, thickness = 0.8.dp)

      GuideTopicItem(
        accentColor = BoneWhite,
        title = "Time in Range & Effective Fees",
        body = "The percentage below the chart replays how often recent candle closes held inside your range. Daily Fees shows your active run-rate, with the uptime-adjusted estimate underneath when historical coverage is below 95%."
      )
      HorizontalDivider(color = HairlineSubtle, thickness = 0.8.dp)

      GuideTopicItem(
        accentColor = ZincSecondary,
        title = "Edge IL & Efficiency",
        body = "Tighter ranges multiply your fee share (higher Efficiency), but raise Edge IL — the value difference versus simply holding both tokens if price hits your upper or lower bound."
      )

      Button(
        onClick = onDismiss,
        colors = ButtonDefaults.buttonColors(
          containerColor = BoneWhite,
          contentColor = MatteBlack
        ),
        shape = RoundedCornerShape(13.dp),
        modifier = Modifier
          .fillMaxWidth()
          .height(48.dp)
          .padding(top = 2.dp)
          .testTag("chart_guide_dismiss_button")
      ) {
        Text(
          text = "Got it",
          style = MaterialTheme.typography.labelLarge,
          fontWeight = FontWeight.Bold
        )
      }
    }
  }
}

@Composable
private fun GuideTopicItem(
  accentColor: Color,
  title: String,
  body: String
) {
  Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
      Box(
        modifier = Modifier
          .size(7.dp)
          .clip(CircleShape)
          .background(accentColor)
      )
      Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = BoneWhite
      )
    }
    Text(
      text = body,
      style = MaterialTheme.typography.bodySmall,
      color = ZincSecondary
    )
  }
}

@Composable
private fun ExactPriceInlineEditor(
  label: String,
  value: String,
  onValueChange: (String) -> Unit,
  onApply: () -> Unit,
  testTag: String
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .padding(vertical = 4.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    OutlinedTextField(
      value = value,
      onValueChange = { raw ->
        val clean = raw.filter { it.isDigit() || it == '.' }
        if (clean.count { it == '.' } <= 1 && clean.length <= 14) {
          onValueChange(clean)
        }
      },
      placeholder = { Text(label, style = MaterialTheme.typography.labelSmall, color = ZincMuted) },
      singleLine = true,
      keyboardOptions = KeyboardOptions(
        keyboardType = KeyboardType.Decimal,
        imeAction = ImeAction.Done
      ),
      keyboardActions = KeyboardActions(onDone = { onApply() }),
      textStyle = MonoValueStyle,
      shape = RoundedCornerShape(10.dp),
      colors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = SignalGreen.copy(alpha = 0.7f),
        unfocusedBorderColor = HairlineBorder,
        focusedContainerColor = GraphiteSurface,
        unfocusedContainerColor = GraphiteSurface,
        focusedTextColor = BoneWhite,
        unfocusedTextColor = BoneWhite
      ),
      modifier = Modifier
        .weight(1f)
        .testTag(testTag)
    )
    Button(
      onClick = onApply,
      colors = ButtonDefaults.buttonColors(
        containerColor = BoneWhite,
        contentColor = MatteBlack
      ),
      shape = RoundedCornerShape(10.dp),
      contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp),
      modifier = Modifier
        .height(48.dp)
        .testTag("${testTag}_apply")
    ) {
      Text("Apply", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
    }
  }
}

@Composable
private fun AlertGuardsCollapsibleCard(
  nearEdgePct: Float,
  maxIlPct: Float,
  tvlFloorMultiplier: Float,
  expanded: Boolean,
  onToggleExpand: () -> Unit,
  onUpdateGuards: (Float?, Float?, Float?) -> Unit
) {
  val edgeSummary = if (nearEdgePct <= 0f) "Edge Off" else "Edge ${nearEdgePct.roundToInt()}%"
  val ilSummary = if (maxIlPct <= 0f) "IL Off" else "IL ${maxIlPct.roundToInt()}%"
  val tvlSummary = if (tvlFloorMultiplier <= 0f) "TVL Off" else "TVL -${((1f - tvlFloorMultiplier) * 100f).roundToInt()}%"

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = MatteBlack,
    border = BorderStroke(0.8.dp, HairlineSubtle),
    modifier = Modifier.fillMaxWidth()
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .clickable(onClick = onToggleExpand)
          .padding(horizontal = 14.dp, vertical = 12.dp)
          .testTag("range_lab_alert_guards_toggle"),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Row(
          modifier = Modifier.weight(1f),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          Icon(
            imageVector = Icons.Default.NotificationsActive,
            contentDescription = null,
            tint = ZincSecondary,
            modifier = Modifier.size(15.dp)
          )
          Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
              text = "Alert Guards",
              style = MaterialTheme.typography.titleSmall,
              color = BoneWhite
            )
            Text(
              text = "$edgeSummary · $ilSummary · $tvlSummary",
              style = MaterialTheme.typography.labelSmall,
              color = ZincMuted,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
          }
        }
        Icon(
          imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
          contentDescription = if (expanded) "Collapse alert guards" else "Edit alert guards",
          tint = ZincSecondary,
          modifier = Modifier.size(20.dp)
        )
      }

      AnimatedVisibility(visible = expanded) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .padding(bottom = 14.dp),
          verticalArrangement = Arrangement.spacedBy(11.dp)
        ) {
          HorizontalDivider(color = HairlineSubtle, thickness = 0.7.dp)

          GuardChipRow(
            title = "Warn near edge",
            options = listOf(5f to "5%", 10f to "10%", 20f to "20%", 0f to "Off"),
            selectedValue = nearEdgePct,
            onSelect = { onUpdateGuards(it, null, null) }
          )

          GuardChipRow(
            title = "Max IL alert",
            options = listOf(2f to "2%", 4f to "4%", 8f to "8%", 0f to "Off"),
            selectedValue = maxIlPct,
            onSelect = { onUpdateGuards(null, it, null) }
          )

          GuardChipRow(
            title = "TVL drop alert",
            options = listOf(0.7f to "-30%", 0.5f to "-50%", 0.3f to "-70%", 0f to "Off"),
            selectedValue = tvlFloorMultiplier,
            onSelect = { onUpdateGuards(null, null, it) }
          )
        }
      }
    }
  }
}

@Composable
private fun GuardChipRow(
  title: String,
  options: List<Pair<Float, String>>,
  selectedValue: Float,
  onSelect: (Float) -> Unit
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically
  ) {
    Text(
      text = title,
      style = MaterialTheme.typography.labelMedium,
      color = ZincSecondary,
      modifier = Modifier.weight(1f)
    )
    Surface(
      shape = RoundedCornerShape(9.dp),
      color = GraphiteElevated
    ) {
      Row(
        modifier = Modifier.padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp)
      ) {
        options.forEach { (value, label) ->
          val selected = kotlin.math.abs(selectedValue - value) < 0.05f
          Box(
            modifier = Modifier
              .clip(RoundedCornerShape(7.dp))
              .background(if (selected) BoneWhite else Color.Transparent)
              .clickable { onSelect(value) }
              .padding(horizontal = 9.dp, vertical = 5.dp)
          ) {
            Text(
              text = label,
              style = MaterialTheme.typography.labelSmall,
              fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
              color = if (selected) MatteBlack else ZincSecondary
            )
          }
        }
      }
    }
  }
}

@Composable
private fun PoolIntelSection(
  state: RangeLabState,
  onSwitchPool: (PoolOpportunity) -> Unit
) {
  val pool = state.pool
  val intel = state.analystIntel
  val (tierFg, _) = healthTierColors(pool.healthTier)

  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    // Compare Venues for this exact token pair (only shown when alternatives exist or are loading)
    if (state.alternativePools.isNotEmpty() || state.isLoadingAlternatives) {
      CompareVenuesCard(
        currentPool = pool,
        alternatives = state.alternativePools,
        isLoading = state.isLoadingAlternatives,
        onSwitchPool = onSwitchPool
      )
    }

    // Health Score Card with clean progress bar
    Surface(
      shape = RoundedCornerShape(14.dp),
      color = MatteBlack,
      border = BorderStroke(0.8.dp, HairlineSubtle),
      modifier = Modifier.fillMaxWidth()
    ) {
      Column(
        modifier = Modifier.padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.Bottom
        ) {
          Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
              text = "Pool Health Score",
              style = MaterialTheme.typography.labelMedium,
              color = ZincSecondary
            )
            Text(
              text = pool.healthTier.label,
              style = MaterialTheme.typography.titleLarge,
              color = tierFg
            )
          }
          Text(
            text = "${pool.healthScore} / 100",
            style = MaterialTheme.typography.headlineSmall.copy(fontFamily = SpaceGroteskFontFamily),
            color = BoneWhite
          )
        }

        Box(
          modifier = Modifier
            .fillMaxWidth()
            .height(5.dp)
            .clip(CircleShape)
            .background(GraphiteElevated)
        ) {
          Box(
            modifier = Modifier
              .fillMaxWidth((pool.healthScore / 100f).coerceIn(0.04f, 1f))
              .height(5.dp)
              .clip(CircleShape)
              .background(tierFg)
          )
        }

        Text(
          text = pool.healthVerdict,
          style = MaterialTheme.typography.bodySmall,
          color = ZincSecondary
        )
      }
    }

    // 2x2 CoinGecko Analyst Metrics Grid (replaces redundant sentence + duplicate pill chips)
    Surface(
      shape = RoundedCornerShape(14.dp),
      color = MatteBlack,
      border = BorderStroke(0.8.dp, HairlineSubtle),
      modifier = Modifier.fillMaxWidth()
    ) {
      if (state.isLoadingIntel) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(20.dp),
          horizontalArrangement = Arrangement.Center,
          verticalAlignment = Alignment.CenterVertically
        ) {
          CircularProgressIndicator(
            color = BoneWhite,
            strokeWidth = 2.dp,
            modifier = Modifier.size(16.dp)
          )
          Spacer(Modifier.width(8.dp))
          Text(
            text = "Loading CoinGecko holder & whale intel...",
            style = MaterialTheme.typography.bodySmall,
            color = ZincMuted
          )
        }
      } else {
        Column(modifier = Modifier.fillMaxWidth()) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .height(IntrinsicSize.Min)
          ) {
            val growthVal = intel?.holderGrowth7dPct?.let { LpFormat.signedPct(it) } ?: "—"
            val growthSub = intel?.holderCountLatest?.let { formatCompactCount(it) + " holders" } ?: "7d change"
            val growthColor = when {
              intel?.holderGrowth7dPct == null -> BoneWhite
              intel.holderGrowth7dPct >= 0.0 -> SignalGreen
              else -> SignalAmber
            }
            IntelGridCell(
              label = "7d Holders",
              value = growthVal,
              sub = growthSub,
              valueColor = growthColor,
              modifier = Modifier.weight(1f)
            )
            VerticalDivider(color = HairlineSubtle, thickness = 0.8.dp, modifier = Modifier.fillMaxHeight())
            val top10Val = intel?.top10ConcentrationPct?.let { String.format(Locale.US, "%.1f%%", it) } ?: "—"
            val top10Sub = when {
              intel?.top10ConcentrationPct == null -> "Supply share"
              intel.top10ConcentrationPct > 45.0 -> "Concentrated"
              else -> "Distributed"
            }
            val top10Color = when {
              intel?.top10ConcentrationPct == null -> BoneWhite
              intel.top10ConcentrationPct > 45.0 -> SignalAmber
              else -> SignalGreen
            }
            IntelGridCell(
              label = "Top 10 Supply",
              value = top10Val,
              sub = top10Sub,
              valueColor = top10Color,
              modifier = Modifier.weight(1f)
            )
          }

          HorizontalDivider(color = HairlineSubtle, thickness = 0.8.dp)

          Row(
            modifier = Modifier
              .fillMaxWidth()
              .height(IntrinsicSize.Min)
          ) {
            val tradersVal = if (intel != null && intel.topTradersCount > 0) {
              "${intel.topTradersNetBullishCount}/${intel.topTradersCount}"
            } else "—"
            val tradersSub = if (intel != null && intel.topTradersCount > 0) "Net buyers" else "Top traders"
            IntelGridCell(
              label = "Top Traders",
              value = tradersVal,
              sub = tradersSub,
              valueColor = BoneWhite,
              modifier = Modifier.weight(1f)
            )
            VerticalDivider(color = HairlineSubtle, thickness = 0.8.dp, modifier = Modifier.fillMaxHeight())
            val gtVal = intel?.gtScore?.let { String.format(Locale.US, "%.0f / 100", it) } ?: "—"
            val gtSub = when {
              intel?.hasSecurityWarning == true -> "Security flag"
              intel?.gtVerified == true -> "Verified token"
              else -> "GeckoTerminal"
            }
            val gtColor = when {
              intel?.hasSecurityWarning == true -> SignalRed
              (intel?.gtScore ?: 0.0) >= 60.0 -> SignalGreen
              else -> BoneWhite
            }
            IntelGridCell(
              label = "GT Score",
              value = gtVal,
              sub = gtSub,
              valueColor = gtColor,
              modifier = Modifier.weight(1f)
            )
          }
        }
      }
    }
  }
}

@Composable
private fun IntelGridCell(
  label: String,
  value: String,
  sub: String,
  valueColor: Color,
  modifier: Modifier = Modifier
) {
  Column(
    modifier = modifier.padding(14.dp),
    verticalArrangement = Arrangement.spacedBy(3.dp)
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      color = ZincMuted
    )
    Text(
      text = value,
      style = MaterialTheme.typography.titleLarge,
      color = valueColor,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis
    )
    Text(
      text = sub,
      style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
      color = ZincSecondary,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis
    )
  }
}

@Composable
private fun LabProjectionCell(
  label: String,
  value: String,
  valueColor: Color,
  modifier: Modifier = Modifier,
  subLabel: String? = null
) {
  Column(
    modifier = modifier,
    horizontalAlignment = Alignment.Start,
    verticalArrangement = Arrangement.spacedBy(2.dp)
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      color = ZincMuted,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis
    )
    Text(
      text = value,
      style = MaterialTheme.typography.titleMedium.copy(
        fontFamily = SpaceGroteskFontFamily,
        fontWeight = FontWeight.Bold
      ),
      color = valueColor,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis
    )
    if (subLabel != null) {
      Text(
        text = subLabel,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
        color = ZincMuted,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
      )
    }
  }
}

@Composable
private fun CompareVenuesCard(
  currentPool: PoolOpportunity,
  alternatives: List<PoolOpportunity>,
  isLoading: Boolean,
  onSwitchPool: (PoolOpportunity) -> Unit
) {
  val allVenues = remember(currentPool, alternatives) {
    (listOf(currentPool) + alternatives)
      .distinctBy { it.poolAddress }
      .sortedWith(
        compareByDescending<PoolOpportunity> { it.dailyFeePer1kUsd }
          .thenByDescending { it.volume24hUsd }
      )
  }
  val bestAddress = allVenues.firstOrNull()?.poolAddress

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = MatteBlack,
    border = BorderStroke(0.8.dp, HairlineSubtle),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("compare_venues_card")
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
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
          Text(
            text = "Compare Venues · ${currentPool.baseSymbol}/${currentPool.quoteSymbol}",
            style = MaterialTheme.typography.titleSmall,
            color = BoneWhite
          )
          Text(
            text = "Same token pair across Solana DEXs · tap to switch",
            style = MaterialTheme.typography.labelSmall,
            color = ZincMuted
          )
        }
        if (isLoading) {
          CircularProgressIndicator(
            color = BoneWhite,
            strokeWidth = 1.8.dp,
            modifier = Modifier.size(14.dp)
          )
        }
      }

      if (allVenues.size <= 1 && isLoading) {
        Text(
          text = "Checking other Solana DEXs for this pair...",
          style = MaterialTheme.typography.bodySmall,
          color = ZincMuted
        )
      } else {
        allVenues.take(6).forEachIndexed { idx, venue ->
          if (idx > 0) {
            HorizontalDivider(color = HairlineSubtle, thickness = 0.7.dp)
          }
          val isCurrent = venue.poolAddress == currentPool.poolAddress
          val isBest = venue.poolAddress == bestAddress && allVenues.size > 1
          val feePctLabel = String.format(Locale.US, "%.2f%%", venue.feeTierBps / 100.0)
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(10.dp))
              .background(if (isCurrent) GraphiteElevated.copy(alpha = 0.55f) else Color.Transparent)
              .clickable(enabled = !isCurrent) { onSwitchPool(venue) }
              .padding(horizontal = 8.dp, vertical = 8.dp)
              .testTag("venue_row_${venue.poolAddress.take(6)}"),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Column(
              modifier = Modifier.weight(1f),
              verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
              ) {
                Box(
                  modifier = Modifier
                    .size(6.5.dp)
                    .clip(CircleShape)
                    .background(dexTintColor(venue.dexProtocol))
                )
                Text(
                  text = "${venue.dexProtocol.shortTag} · $feePctLabel",
                  style = MaterialTheme.typography.labelMedium,
                  fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.SemiBold,
                  color = BoneWhite
                )
                if (isCurrent) {
                  Text(
                    text = "Viewing",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = ZincSecondary
                  )
                } else if (isBest) {
                  Text(
                    text = "Top yield",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = SignalGreen
                  )
                }
              }
              Text(
                text = "TVL ${LpFormat.usdCompact(venue.reserveUsd)} · Vol ${LpFormat.usdCompact(venue.volume24hUsd)}",
                style = MaterialTheme.typography.labelSmall,
                color = ZincMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
              )
            }

            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
              Column(horizontalAlignment = Alignment.End) {
                Text(
                  text = "${LpFormat.usdCompact(venue.dailyFeePer1kUsd)}/d",
                  style = MaterialTheme.typography.labelMedium,
                  fontWeight = FontWeight.Bold,
                  color = if (isBest) SignalGreen else BoneWhite
                )
                Text(
                  text = "per $1k",
                  style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                  color = ZincMuted
                )
              }
              if (!isCurrent) {
                Icon(
                  imageVector = Icons.Default.ChevronRight,
                  contentDescription = "Switch to ${venue.dexProtocol.displayName}",
                  tint = ZincMuted,
                  modifier = Modifier.size(16.dp)
                )
              }
            }
          }
        }
      }
    }
  }
}

private fun formatEditablePrice(value: Double): String {
  if (!value.isFinite() || value <= 0.0) return ""
  val scale = when {
    value >= 1_000.0 -> 2
    value >= 1.0 -> 4
    value >= 0.01 -> 6
    else -> 8
  }
  return java.math.BigDecimal.valueOf(value)
    .setScale(scale, java.math.RoundingMode.HALF_UP)
    .stripTrailingZeros()
    .toPlainString()
}

private fun formatCleanDepositUsd(value: Double): String = when {
  value >= 1_000_000.0 -> "$${String.format(Locale.US, "%.2fM", value / 1_000_000.0)}"
  value >= 1_000.0 -> {
    val k = value / 1_000.0
    if (k % 1.0 == 0.0) "$${k.toInt()}K" else "$${String.format(Locale.US, "%.1fK", k)}"
  }
  else -> "$${String.format(Locale.US, "%,.0f", value)}"
}

private fun formatCompactCount(count: Long): String = when {
  count >= 1_000_000L -> String.format(Locale.US, "%.1fM", count / 1_000_000.0)
  count >= 1_000L -> String.format(Locale.US, "%.1fK", count / 1_000.0)
  else -> count.toString()
}
