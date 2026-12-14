package com.example.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.DlmmBinBar
import com.example.domain.DlmmShape
import com.example.domain.LpDepositPlan
import com.example.domain.PoolMechanism
import com.example.domain.PoolOpportunity
import com.example.ui.theme.BoneWhite
import com.example.ui.theme.GraphiteElevated
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.HairlineSubtle
import com.example.ui.theme.MatteBlack
import com.example.ui.theme.MonoCaptionStyle
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.SignalGreen
import com.example.ui.theme.SignalGreenBg
import com.example.ui.theme.ZincMuted
import com.example.ui.theme.ZincSecondary
import java.util.Locale
import kotlin.math.ln

/**
 * Protocol-aware liquidity structure section for Range Lab.
 * Renders DLMM Spot/Curve/Bid-Ask bins for Meteora & Saros, Token-2022 NFT curves for DAMM v2,
 * concentrated tick profiles for Raydium/Orca/PancakeSwap/Byreal, and x*y=k curves for PumpSwap/Raydium AMM.
 */
@Composable
fun ProtocolLiquidityProfileCard(
  pool: PoolOpportunity,
  minRatio: Double,
  maxRatio: Double,
  selectedShape: DlmmShape,
  depositPlan: LpDepositPlan,
  onSelectShape: (DlmmShape) -> Unit,
  modifier: Modifier = Modifier
) {
  val haptic = LocalHapticFeedback.current
  val mechanism = pool.dexProtocol.mechanism
  val accent = dexTintColor(pool.dexProtocol)

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = MatteBlack,
    border = BorderStroke(0.8.dp, HairlineSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("protocol_liquidity_profile_card")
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
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(7.dp),
          modifier = Modifier.weight(1f)
        ) {
          Box(
            modifier = Modifier
              .size(7.dp)
              .clip(CircleShape)
              .background(accent)
          )
          Text(
            text = "${pool.dexProtocol.shortTag} Curve",
            style = MaterialTheme.typography.titleSmall,
            color = BoneWhite,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
          )
        }
        Text(
          text = if (mechanism == PoolMechanism.DLMM_BINS) {
            "~${depositPlan.estimatedBinCount} bins"
          } else {
            mechanism.badgeLabel
          },
          style = MaterialTheme.typography.labelSmall,
          color = ZincSecondary
        )
      }

      // Clean segmented DLMM Shape Switcher (Meteora DLMM & Saros DLMM)
      if (mechanism == PoolMechanism.DLMM_BINS) {
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = GraphiteElevated,
          modifier = Modifier.fillMaxWidth()
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
          ) {
            DlmmShape.entries.forEach { shape ->
              val selected = shape == selectedShape
              Column(
                modifier = Modifier
                  .weight(1f)
                  .testTag("dlmm_shape_${shape.name.lowercase()}")
                  .clip(RoundedCornerShape(8.dp))
                  .background(if (selected) MatteBlack else Color.Transparent)
                  .clickable {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSelectShape(shape)
                  }
                  .padding(vertical = 7.dp, horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
              ) {
                Text(
                  text = shape.label,
                  style = MaterialTheme.typography.labelMedium,
                  color = if (selected) BoneWhite else ZincSecondary
                )
              }
            }
          }
        }
      }

      when (mechanism) {
        PoolMechanism.DLMM_BINS -> {
          DlmmBinBarsCanvas(
            bars = depositPlan.binBars,
            baseAccent = accent,
            quoteAccent = SignalGreen
          )
        }

        PoolMechanism.CLMM_TICKS, PoolMechanism.DAMM_V2 -> {
          ClmmTickDistributionCanvas(
            minRatio = minRatio,
            maxRatio = maxRatio,
            currentRatio = pool.pairRatio,
            baseAccent = accent,
            quoteAccent = SignalGreen,
            isDammV2 = mechanism == PoolMechanism.DAMM_V2
          )
        }

        PoolMechanism.FULL_RANGE_AMM -> {
          FullRangeConstantProductCanvas(accent = accent)
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
          Box(
            modifier = Modifier
              .size(6.dp)
              .clip(CircleShape)
              .background(SignalGreen)
          )
          Text(
            text = "${pool.quoteSymbol} ${depositPlan.quotePct}%",
            style = MaterialTheme.typography.labelSmall,
            color = ZincSecondary
          )
        }

        Text(
          text = if (mechanism == PoolMechanism.FULL_RANGE_AMM) {
            "Spot ${LpFormat.ratio(pool.pairRatio)}"
          } else {
            "${LpFormat.ratio(minRatio)} – ${LpFormat.ratio(maxRatio)}"
          },
          style = MonoCaptionStyle,
          color = ZincMuted
        )

        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
          Box(
            modifier = Modifier
              .size(6.dp)
              .clip(CircleShape)
              .background(accent)
          )
          Text(
            text = "${pool.baseSymbol} ${depositPlan.basePct}%",
            style = MaterialTheme.typography.labelSmall,
            color = ZincSecondary
          )
        }
      }
    }
  }
}

@Composable
private fun DlmmBinBarsCanvas(
  bars: List<DlmmBinBar>,
  baseAccent: Color,
  quoteAccent: Color
) {
  val animatedHeights = bars.map { bar ->
    animateFloatAsState(
      targetValue = bar.weight,
      animationSpec = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow
      ),
      label = "bin_${bar.index}"
    ).value
  }

  Canvas(
    modifier = Modifier
      .fillMaxWidth()
      .height(80.dp)
  ) {
    val count = bars.size.coerceAtLeast(1)
    val gap = 3.dp.toPx()
    val barWidth = ((size.width - gap * (count - 1)) / count).coerceAtLeast(3f)
    val baselineY = size.height - 6.dp.toPx()
    val maxBarH = size.height - 14.dp.toPx()

    drawLine(
      color = HairlineSubtle,
      start = Offset(0f, baselineY),
      end = Offset(size.width, baselineY),
      strokeWidth = 1.dp.toPx()
    )

    bars.forEachIndexed { i, bar ->
      val h = (animatedHeights[i] * maxBarH).coerceAtLeast(6f)
      val x = i * (barWidth + gap)
      val y = baselineY - h
      val barColor = when {
        bar.isActiveSpot -> BoneWhite
        bar.isQuoteSide -> quoteAccent.copy(alpha = 0.85f)
        else -> baseAccent.copy(alpha = 0.85f)
      }
      drawRoundRect(
        color = barColor,
        topLeft = Offset(x, y),
        size = Size(barWidth, h),
        cornerRadius = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx())
      )
      if (bar.isActiveSpot) {
        drawCircle(
          color = BoneWhite,
          radius = 2.8.dp.toPx(),
          center = Offset(x + barWidth / 2f, (y - 5.dp.toPx()).coerceAtLeast(3.dp.toPx()))
        )
      }
    }
  }
}

@Composable
private fun ClmmTickDistributionCanvas(
  minRatio: Double,
  maxRatio: Double,
  currentRatio: Double,
  baseAccent: Color,
  quoteAccent: Color,
  isDammV2: Boolean
) {
  val safeMin = minRatio.coerceAtLeast(1e-12)
  val safeMax = maxRatio.coerceAtLeast(safeMin * 1.0005)
  val isSingleSidedAboveSpot = currentRatio <= safeMin
  val isSingleSidedBelowSpot = currentRatio >= safeMax
  val span = ln((safeMax / safeMin).coerceAtLeast(1.0005))
  val spotFrac = (ln((currentRatio / safeMin).coerceAtLeast(1e-6)) / span)
    .toFloat()
    .coerceIn(0.08f, 0.92f)

  Canvas(
    modifier = Modifier
      .fillMaxWidth()
      .height(74.dp)
  ) {
    val w = size.width
    val h = size.height
    val padX = w * 0.14f
    val bandLeft = padX
    val bandRight = w - padX
    val spotX = when {
      isSingleSidedAboveSpot -> padX * 0.45f
      isSingleSidedBelowSpot -> w - padX * 0.45f
      else -> bandLeft + (bandRight - bandLeft) * spotFrac
    }
    val baselineY = h - 6.dp.toPx()
    val blockTop = 12.dp.toPx()

    val bgPath = Path().apply {
      moveTo(0f, baselineY)
      cubicTo(w * 0.2f, baselineY - 10f, w * 0.35f, baselineY - 16f, w * 0.5f, baselineY - 20f)
      cubicTo(w * 0.65f, baselineY - 16f, w * 0.8f, baselineY - 10f, w, baselineY)
      close()
    }
    drawPath(bgPath, color = HairlineSubtle.copy(alpha = 0.45f))

    when {
      isSingleSidedAboveSpot -> {
        // Entire range sits above live spot -> 100% Base token
        drawRect(
          brush = Brush.verticalGradient(
            colors = listOf(baseAccent.copy(alpha = 0.36f), baseAccent.copy(alpha = 0.05f)),
            startY = blockTop,
            endY = baselineY
          ),
          topLeft = Offset(bandLeft, blockTop),
          size = Size((bandRight - bandLeft).coerceAtLeast(2f), baselineY - blockTop)
        )
        drawLine(baseAccent, Offset(bandLeft, blockTop), Offset(bandRight, blockTop), 1.8.dp.toPx())
      }
      isSingleSidedBelowSpot -> {
        // Entire range sits below live spot -> 100% Quote token
        drawRect(
          brush = Brush.verticalGradient(
            colors = listOf(quoteAccent.copy(alpha = 0.36f), quoteAccent.copy(alpha = 0.05f)),
            startY = blockTop,
            endY = baselineY
          ),
          topLeft = Offset(bandLeft, blockTop),
          size = Size((bandRight - bandLeft).coerceAtLeast(2f), baselineY - blockTop)
        )
        drawLine(quoteAccent, Offset(bandLeft, blockTop), Offset(bandRight, blockTop), 1.8.dp.toPx())
      }
      else -> {
        drawRect(
          brush = Brush.verticalGradient(
            colors = listOf(quoteAccent.copy(alpha = 0.36f), quoteAccent.copy(alpha = 0.05f)),
            startY = blockTop,
            endY = baselineY
          ),
          topLeft = Offset(bandLeft, blockTop),
          size = Size((spotX - bandLeft).coerceAtLeast(2f), baselineY - blockTop)
        )
        drawRect(
          brush = Brush.verticalGradient(
            colors = listOf(baseAccent.copy(alpha = 0.36f), baseAccent.copy(alpha = 0.05f)),
            startY = blockTop,
            endY = baselineY
          ),
          topLeft = Offset(spotX, blockTop),
          size = Size((bandRight - spotX).coerceAtLeast(2f), baselineY - blockTop)
        )

        if (isDammV2) {
          val crest = Path().apply {
            moveTo(bandLeft, blockTop + 8.dp.toPx())
            quadraticTo(spotX, blockTop - 3.dp.toPx(), bandRight, blockTop + 8.dp.toPx())
          }
          drawPath(crest, color = baseAccent, style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round))
        } else {
          drawLine(quoteAccent, Offset(bandLeft, blockTop), Offset(spotX, blockTop), 1.8.dp.toPx())
          drawLine(baseAccent, Offset(spotX, blockTop), Offset(bandRight, blockTop), 1.8.dp.toPx())
        }
      }
    }

    val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
    val leftEdgeColor = if (isSingleSidedAboveSpot) baseAccent else quoteAccent
    val rightEdgeColor = if (isSingleSidedBelowSpot) quoteAccent else baseAccent
    drawLine(leftEdgeColor.copy(alpha = 0.65f), Offset(bandLeft, blockTop), Offset(bandLeft, baselineY), 1.2.dp.toPx(), pathEffect = dash)
    drawLine(rightEdgeColor.copy(alpha = 0.65f), Offset(bandRight, blockTop), Offset(bandRight, baselineY), 1.2.dp.toPx(), pathEffect = dash)

    drawLine(BoneWhite, Offset(spotX, 6.dp.toPx()), Offset(spotX, baselineY), 1.4.dp.toPx())
    drawCircle(BoneWhite, 3.6.dp.toPx(), Offset(spotX, if (isSingleSidedAboveSpot || isSingleSidedBelowSpot) baselineY - 12.dp.toPx() else blockTop))
    drawLine(HairlineSubtle, Offset(0f, baselineY), Offset(w, baselineY), 1.dp.toPx())
  }
}

@Composable
private fun FullRangeConstantProductCanvas(accent: Color) {
  Canvas(
    modifier = Modifier
      .fillMaxWidth()
      .height(68.dp)
  ) {
    val w = size.width
    val h = size.height
    val baselineY = h - 6.dp.toPx()

    val curve = Path()
    val fill = Path()
    val steps = 36
    for (i in 0..steps) {
      val t = i.toFloat() / steps
      val x = t * w
      val normY = 1f / (1f + 3.8f * t)
      val y = baselineY - (normY * (baselineY - 10.dp.toPx()))
      if (i == 0) {
        curve.moveTo(x, y)
        fill.moveTo(x, baselineY)
        fill.lineTo(x, y)
      } else {
        curve.lineTo(x, y)
        fill.lineTo(x, y)
      }
    }
    fill.lineTo(w, baselineY)
    fill.close()

    drawPath(
      path = fill,
      brush = Brush.horizontalGradient(
        colors = listOf(SignalGreen.copy(alpha = 0.20f), accent.copy(alpha = 0.20f))
      )
    )
    drawPath(
      path = curve,
      brush = Brush.horizontalGradient(colors = listOf(SignalGreen, accent)),
      style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
    )

    val midX = w * 0.5f
    val midY = baselineY - ((1f / (1f + 3.8f * 0.5f)) * (baselineY - 10.dp.toPx()))
    drawCircle(color = BoneWhite.copy(alpha = 0.22f), radius = 8.dp.toPx(), center = Offset(midX, midY))
    drawCircle(color = BoneWhite, radius = 3.6.dp.toPx(), center = Offset(midX, midY))
    drawLine(HairlineSubtle, Offset(0f, baselineY), Offset(w, baselineY), 1.dp.toPx())
  }
}

/**
 * Clean, calm 2-Step LP Execution Block (no nested card-in-card clutter or double neon buttons):
 * - Divided Base / Quote asset split readout
 * - Clean interactive Step 1 (Jupiter Ratio Prep) & Step 2 (Copy Bounds & Open Native DEX) action rows
 */
@Composable
fun DeployPrepCard(
  pool: PoolOpportunity,
  depositPlan: LpDepositPlan,
  minRatio: Double,
  maxRatio: Double,
  selectedShape: DlmmShape,
  onPrepRatioSwap: () -> Unit,
  onCopyAndOpenDex: () -> Unit,
  modifier: Modifier = Modifier
) {
  val accent = dexTintColor(pool.dexProtocol)

  val swapTitle = if (depositPlan.walletReadyForBothSides) {
    "Wallet ready for ${depositPlan.basePct}/${depositPlan.quotePct} split"
  } else {
    "Swap ${depositPlan.recommendedSwapAmountUi} ${depositPlan.recommendedSwapInputSymbol} → ${depositPlan.recommendedSwapOutputSymbol}"
  }

  val shapePrefix = if (pool.dexProtocol.mechanism == PoolMechanism.DLMM_BINS) {
    "${selectedShape.label} "
  } else ""

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = MatteBlack,
    border = BorderStroke(0.8.dp, HairlineSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("deploy_prep_card")
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      // Header + Wallet Readiness
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text(
          text = "Deposit Split",
          style = MaterialTheme.typography.titleSmall,
          color = BoneWhite
        )
        if (depositPlan.walletReadyForBothSides) {
          SignalPill(
            text = "Wallet Ready",
            foreground = SignalGreen,
            background = SignalGreenBg,
            showDot = true
          )
        } else {
          Text(
            text = "${depositPlan.basePct}% / ${depositPlan.quotePct}%",
            style = MaterialTheme.typography.labelMedium,
            color = ZincSecondary
          )
        }
      }

      HorizontalDivider(color = HairlineSubtle, thickness = 0.8.dp)

      // Clean 2-column token requirement readout (divided by hairline, no nested boxes)
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .height(IntrinsicSize.Min)
      ) {
        TokenSplitColumn(
          symbol = pool.baseSymbol,
          amountRequired = depositPlan.baseTokensRequired,
          usdValue = depositPlan.baseUsd,
          pct = depositPlan.basePct,
          walletBalance = depositPlan.walletBaseBalance,
          accentColor = accent,
          modifier = Modifier
            .weight(1f)
            .padding(horizontal = 14.dp, vertical = 12.dp)
        )
        VerticalDivider(
          color = HairlineSubtle,
          thickness = 0.8.dp,
          modifier = Modifier.fillMaxHeight()
        )
        TokenSplitColumn(
          symbol = pool.quoteSymbol,
          amountRequired = depositPlan.quoteTokensRequired,
          usdValue = depositPlan.quoteUsd,
          pct = depositPlan.quotePct,
          walletBalance = depositPlan.walletQuoteBalance,
          accentColor = SignalGreen,
          modifier = Modifier
            .weight(1f)
            .padding(horizontal = 14.dp, vertical = 12.dp)
        )
      }

      HorizontalDivider(color = HairlineSubtle, thickness = 0.8.dp)

      // Step 1 Action Row: Jupiter Ratio Prep
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .testTag("range_lab_prep_ratio_swap_button")
          .clickable(onClick = onPrepRatioSwap)
          .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
      ) {
        Box(
          modifier = Modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(if (depositPlan.walletReadyForBothSides) SignalGreenBg else GraphiteElevated),
          contentAlignment = Alignment.Center
        ) {
          Icon(
            imageVector = if (depositPlan.walletReadyForBothSides) Icons.Default.CheckCircle else Icons.Default.SwapHoriz,
            contentDescription = null,
            tint = if (depositPlan.walletReadyForBothSides) SignalGreen else BoneWhite,
            modifier = Modifier.size(16.dp)
          )
        }
        Column(
          modifier = Modifier.weight(1f),
          verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
          Text(
            text = swapTitle,
            style = MaterialTheme.typography.titleSmall,
            color = BoneWhite,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
          )
          Text(
            text = "Step 1 · Pre-fill exact ratio via Jupiter",
            style = MaterialTheme.typography.labelSmall,
            color = ZincMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
          )
        }
        Icon(
          imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
          contentDescription = null,
          tint = ZincMuted,
          modifier = Modifier.size(18.dp)
        )
      }

      HorizontalDivider(
        color = HairlineSubtle,
        thickness = 0.8.dp,
        modifier = Modifier.padding(horizontal = 14.dp)
      )

      // Step 2 Action Row: Copy Bounds & Open Native DEX
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .testTag("range_lab_copy_and_open_dex_button")
          .clickable(onClick = onCopyAndOpenDex)
          .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
      ) {
        Box(
          modifier = Modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(GraphiteElevated),
          contentAlignment = Alignment.Center
        ) {
          Icon(
            imageVector = Icons.Default.ContentCopy,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(15.dp)
          )
        }
        Column(
          modifier = Modifier.weight(1f),
          verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
          Text(
            text = "Copy ${shapePrefix}Range & Open ${pool.dexProtocol.shortTag}",
            style = MaterialTheme.typography.titleSmall,
            color = BoneWhite,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
          )
          Text(
            text = "Step 2 · ${LpFormat.ratio(minRatio)} – ${LpFormat.ratio(maxRatio)} bounds",
            style = MonoCaptionStyle,
            color = ZincMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
          )
        }
        Icon(
          imageVector = Icons.AutoMirrored.Filled.OpenInNew,
          contentDescription = null,
          tint = ZincMuted,
          modifier = Modifier.size(16.dp)
        )
      }
    }
  }
}

@Composable
private fun TokenSplitColumn(
  symbol: String,
  amountRequired: Double,
  usdValue: Double,
  pct: Int,
  walletBalance: Double?,
  accentColor: Color,
  modifier: Modifier = Modifier
) {
  val formattedQty = when {
    amountRequired <= 1e-9 -> "0"
    amountRequired >= 10_000.0 -> String.format(Locale.US, "%,.0f", amountRequired)
    amountRequired >= 100.0 -> String.format(Locale.US, "%,.2f", amountRequired)
    amountRequired >= 1.0 -> String.format(Locale.US, "%.3f", amountRequired)
    else -> String.format(Locale.US, "%.5f", amountRequired)
  }

  Column(
    modifier = modifier,
    verticalArrangement = Arrangement.spacedBy(3.dp)
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier.weight(1f)
      ) {
        Box(
          modifier = Modifier
            .size(6.dp)
            .clip(CircleShape)
            .background(accentColor)
        )
        Text(
          text = symbol,
          style = MaterialTheme.typography.labelMedium,
          color = ZincSecondary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
      }
      Text(
        text = "$pct%",
        style = MaterialTheme.typography.labelSmall,
        color = ZincMuted
      )
    }

    Text(
      text = formattedQty,
      style = MaterialTheme.typography.titleMedium,
      color = BoneWhite,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis
    )

    Text(
      text = LpFormat.usdCompact(usdValue),
      style = MaterialTheme.typography.labelSmall,
      color = ZincMuted
    )

    if (pct == 0) {
      Text(
        text = "Not needed",
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
        color = ZincMuted,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
      )
    } else if (walletBalance != null) {
      val enough = walletBalance >= amountRequired * 0.97
      Text(
        text = if (enough) "✓ Held ${formatShortBal(walletBalance)}" else "Held ${formatShortBal(walletBalance)}",
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
        color = if (enough) SignalGreen else SignalAmber,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
      )
    }
  }
}

private fun formatShortBal(v: Double): String = when {
  v >= 1_000.0 -> String.format(Locale.US, "%,.1f", v)
  v >= 1.0 -> String.format(Locale.US, "%.2f", v)
  else -> String.format(Locale.US, "%.4f", v)
}
