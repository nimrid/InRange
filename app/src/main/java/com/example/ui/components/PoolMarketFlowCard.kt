package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.LivePoolStatsSnapshot
import com.example.domain.PoolLiquidityEvent
import com.example.domain.PoolOpportunity
import com.example.domain.PoolTradeEvent
import com.example.solana.Base58
import com.example.ui.theme.BoneWhite
import com.example.ui.theme.GraphiteElevated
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
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Live CoinGecko Market Flow section for Range Lab's Flow tab:
 * 1. Rolling 5m / 1h Buy vs Sell order flow with mathematically consistent USD volume percentages
 * 2. Whale Swap Tape with sleek segmented threshold selector (All / $1K+ / $10K+)
 * 3. LP Add / Remove Inflow-Outflow tracker (on Meteora DAMM v2 & PumpSwap)
 */
@Composable
fun PoolMarketFlowCard(
  pool: PoolOpportunity,
  liveStats: LivePoolStatsSnapshot?,
  isStreamingLive: Boolean,
  trades: List<PoolTradeEvent>,
  isLoadingTrades: Boolean,
  tradeMinVolumeUsd: Double,
  liquidityEvents: List<PoolLiquidityEvent>,
  isLoadingLiquidityEvents: Boolean,
  onSelectTradeMinVolume: (Double) -> Unit,
  modifier: Modifier = Modifier
) {
  val nowMillis = rememberTickerMillis(5_000L)

  Column(
    modifier = modifier
      .fillMaxWidth()
      .testTag("pool_market_flow_card"),
    verticalArrangement = Arrangement.spacedBy(16.dp)
  ) {
    // 1. Order Flow Imbalance Card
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
          verticalAlignment = Alignment.CenterVertically
        ) {
          Text(
            text = "1h Order Flow",
            style = MaterialTheme.typography.titleSmall,
            color = BoneWhite
          )
          if (isStreamingLive) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
              PulsingLiveDot(color = SignalGreen, size = 5.dp)
              Text(
                text = "Live stream",
                style = MaterialTheme.typography.labelSmall,
                color = SignalGreen
              )
            }
          } else {
            Text(
              text = "CoinGecko tape",
              style = MaterialTheme.typography.labelSmall,
              color = ZincMuted
            )
          }
        }

        OrderFlowSection(pool = pool, liveStats = liveStats)
      }
    }

    // 2. Whale Swap Tape
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text(
          text = "Recent Swaps",
          style = MaterialTheme.typography.titleSmall,
          color = BoneWhite
        )

        // Unified segmented threshold bar
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = MatteBlack,
          border = BorderStroke(0.8.dp, HairlineSubtle)
        ) {
          Row(
            modifier = Modifier.padding(2.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
          ) {
            listOf(0.0 to "All", 1_000.0 to "$1K+", 10_000.0 to "$10K+").forEach { (threshold, label) ->
              val selected = abs(tradeMinVolumeUsd - threshold) < 1.0
              Box(
                modifier = Modifier
                  .testTag("trade_filter_${threshold.toLong()}")
                  .clip(RoundedCornerShape(8.dp))
                  .background(if (selected) BoneWhite else MatteBlack)
                  .clickable { onSelectTradeMinVolume(threshold) }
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

      Surface(
        shape = RoundedCornerShape(14.dp),
        color = MatteBlack,
        border = BorderStroke(0.8.dp, HairlineSubtle),
        modifier = Modifier.fillMaxWidth()
      ) {
        if (isLoadingTrades && trades.isEmpty()) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(vertical = 22.dp),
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
              text = "Loading recent swaps...",
              style = MaterialTheme.typography.bodySmall,
              color = ZincMuted
            )
          }
        } else if (trades.isEmpty()) {
          Text(
            text = if (tradeMinVolumeUsd > 0.0) {
              "No swaps above ${LpFormat.usdCompact(tradeMinVolumeUsd)} in this window."
            } else {
              "No recent swaps returned for this pool yet."
            },
            style = MaterialTheme.typography.bodySmall,
            color = ZincMuted,
            modifier = Modifier.padding(16.dp)
          )
        } else {
          Column(modifier = Modifier.fillMaxWidth()) {
            val visible = trades.take(8)
            visible.forEachIndexed { idx, trade ->
              SwapTapeRow(
                trade = trade,
                nowMillis = nowMillis,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
              )
              if (idx < visible.lastIndex) {
                HorizontalDivider(
                  color = HairlineSubtle,
                  thickness = 0.7.dp,
                  modifier = Modifier.padding(horizontal = 14.dp)
                )
              }
            }
          }
        }
      }
    }

    // 3. LP Inflow / Outflow Events (Meteora DAMM v2 & PumpSwap only)
    if (pool.dexProtocol.supportsLiquidityEvents) {
      LiquidityEventsSection(
        events = liquidityEvents,
        isLoading = isLoadingLiquidityEvents,
        dexLabel = pool.dexProtocol.shortTag
      )
    }
  }
}

@Composable
private fun OrderFlowSection(
  pool: PoolOpportunity,
  liveStats: LivePoolStatsSnapshot?
) {
  val buys1h = liveStats?.buys1h ?: pool.buysH1
  val sells1h = liveStats?.sells1h ?: pool.sellsH1
  val totalTx1h = buys1h + sells1h
  val txBuyPct = if (totalTx1h > 0) (buys1h * 100) / totalTx1h else pool.buyPressurePct

  val buyVol1h = liveStats?.buyVol1hUsd ?: (pool.volume1hUsd * (txBuyPct / 100.0))
  val sellVol1h = liveStats?.sellVol1hUsd ?: (pool.volume1hUsd * ((100 - txBuyPct) / 100.0))
  val totalVol1h = buyVol1h + sellVol1h
  // Always compute USD volume share from actual buy/sell dollar volume so labels never contradict bar
  val volBuyPct = if (totalVol1h > 0.0) {
    ((buyVol1h / totalVol1h) * 100.0).roundToInt().coerceIn(0, 100)
  } else {
    txBuyPct
  }
  val netFlow1h = buyVol1h - sellVol1h

  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      Text(
        text = if (liveStats != null) {
          "5m ${liveStats.buys5m}B/${liveStats.sells5m}S  ·  1h ${buys1h}B/${sells1h}S"
        } else {
          "1h trades: ${buys1h} buys / ${sells1h} sells"
        },
        style = MaterialTheme.typography.labelSmall,
        color = ZincMuted,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f)
      )
      Spacer(Modifier.width(8.dp))
      Text(
        text = "Net ${LpFormat.usdSigned(netFlow1h)}",
        style = MaterialTheme.typography.labelMedium,
        color = if (netFlow1h >= 0.0) SignalGreen else SignalRed
      )
    }

    Row(
      modifier = Modifier
        .fillMaxWidth()
        .height(4.dp)
        .clip(CircleShape)
        .background(SignalRed.copy(alpha = 0.6f))
    ) {
      val weight = (volBuyPct / 100f).coerceIn(0.04f, 0.96f)
      Box(
        modifier = Modifier
          .fillMaxWidth(weight)
          .height(4.dp)
          .clip(CircleShape)
          .background(SignalGreen)
      )
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween
    ) {
      Text(
        text = "Buy ${LpFormat.usdCompact(buyVol1h)} ($volBuyPct%)",
        style = MaterialTheme.typography.labelSmall,
        color = SignalGreen
      )
      Text(
        text = "Sell ${LpFormat.usdCompact(sellVol1h)} (${100 - volBuyPct}%)",
        style = MaterialTheme.typography.labelSmall,
        color = SignalRed
      )
    }
  }
}

@Composable
private fun SwapTapeRow(
  trade: PoolTradeEvent,
  nowMillis: Long,
  modifier: Modifier = Modifier
) {
  val sideColor = if (trade.isBuy) SignalGreen else SignalRed
  val sideBg = if (trade.isBuy) SignalGreenBg else SignalRedBg
  val ageSec = ((nowMillis - trade.timestampMillis) / 1000L).coerceAtLeast(0L)
  val ageLabel = when {
    ageSec < 60L -> "${ageSec}s"
    ageSec < 3600L -> "${ageSec / 60L}m"
    else -> "${ageSec / 3600L}h"
  }

  Row(
    modifier = modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      modifier = Modifier.weight(1f)
    ) {
      Box(
        modifier = Modifier
          .width(42.dp)
          .clip(RoundedCornerShape(6.dp))
          .background(sideBg)
          .padding(vertical = 2.5.dp),
        contentAlignment = Alignment.Center
      ) {
        Text(
          text = if (trade.isBuy) "BUY" else "SELL",
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
          fontWeight = FontWeight.Bold,
          color = sideColor
        )
      }
      Text(
        text = LpFormat.usdCompact(trade.volumeUsd),
        style = MaterialTheme.typography.labelLarge,
        color = BoneWhite
      )
      if (trade.priceQuote > 0.0) {
        Text(
          text = "@ ${LpFormat.ratio(trade.priceQuote)}",
          style = MonoCaptionStyle,
          color = ZincMuted,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
      }
      if (trade.isAnomalous) {
        Row(
          modifier = Modifier
            .clip(CircleShape)
            .background(SignalAmberBg)
            .padding(horizontal = 5.dp, vertical = 1.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
          Icon(
            imageVector = Icons.Default.Warning,
            contentDescription = "Anomalous trade",
            tint = SignalAmber,
            modifier = Modifier.size(10.dp)
          )
          Text(
            text = "Flag",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = SignalAmber
          )
        }
      }
    }

    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
      if (trade.isFromWebSocket) {
        Box(
          modifier = Modifier
            .size(5.dp)
            .clip(CircleShape)
            .background(SignalGreen)
        )
      }
      Text(
        text = ageLabel,
        style = MaterialTheme.typography.labelSmall,
        color = ZincMuted
      )
    }
  }
}

@Composable
private fun LiquidityEventsSection(
  events: List<PoolLiquidityEvent>,
  isLoading: Boolean,
  dexLabel: String
) {
  Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    val totalAdded = events.filter { it.isAdd }.sumOf { it.volumeUsd }
    val totalRemoved = events.filter { !it.isAdd }.sumOf { it.volumeUsd }
    val netFlow = totalAdded - totalRemoved

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      Text(
        text = "LP Inflow / Outflow ($dexLabel)",
        style = MaterialTheme.typography.titleSmall,
        color = BoneWhite
      )
      if (events.isNotEmpty()) {
        SignalPill(
          text = "Net ${LpFormat.usdSigned(netFlow)}",
          foreground = if (netFlow >= 0.0) SignalGreen else SignalRed,
          background = if (netFlow >= 0.0) SignalGreenBg else SignalRedBg
        )
      }
    }

    Surface(
      shape = RoundedCornerShape(14.dp),
      color = MatteBlack,
      border = BorderStroke(0.8.dp, HairlineSubtle),
      modifier = Modifier.fillMaxWidth()
    ) {
      if (isLoading && events.isEmpty()) {
        Text(
          text = "Checking recent LP adds & pulls...",
          style = MaterialTheme.typography.bodySmall,
          color = ZincMuted,
          modifier = Modifier.padding(14.dp)
        )
      } else if (events.isEmpty()) {
        Text(
          text = "No recent LP add or remove events reported for this pool.",
          style = MaterialTheme.typography.bodySmall,
          color = ZincMuted,
          modifier = Modifier.padding(14.dp)
        )
      } else {
        Column(modifier = Modifier.fillMaxWidth()) {
          val visible = events.take(5)
          visible.forEachIndexed { idx, ev ->
            val fg = if (ev.isAdd) SignalGreen else SignalRed
            val bg = if (ev.isAdd) SignalGreenBg else SignalRedBg
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
              ) {
                Box(
                  modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(bg)
                    .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                  Text(
                    text = if (ev.isAdd) "+ ADD" else "- PULL",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    fontWeight = FontWeight.Bold,
                    color = fg
                  )
                }
                Text(
                  text = LpFormat.usdCompact(ev.volumeUsd),
                  style = MaterialTheme.typography.labelLarge,
                  color = BoneWhite
                )
              }
              Text(
                text = if (ev.senderAddress.isNotBlank()) {
                  Base58.shortenAddress(ev.senderAddress, 4, 4)
                } else {
                  "Block #${ev.blockNumber}"
                },
                style = MonoCaptionStyle,
                color = ZincMuted
              )
            }
            if (idx < visible.lastIndex) {
              HorizontalDivider(
                color = HairlineSubtle,
                thickness = 0.7.dp,
                modifier = Modifier.padding(horizontal = 14.dp)
              )
            }
          }
        }
      }
    }
  }
}
