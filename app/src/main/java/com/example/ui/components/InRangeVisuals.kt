package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.content.Context
import coil.ImageLoader
import coil.compose.SubcomposeAsyncImage
import coil.decode.SvgDecoder
import coil.request.ImageRequest
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import com.example.R
import com.example.domain.DexProtocol
import com.example.domain.OhlcvCandle
import com.example.domain.PoolHealthTier
import com.example.domain.RangeStatus
import com.example.solana.Base58
import com.example.ui.theme.BoneWhite
import com.example.ui.theme.ByrealTint
import com.example.ui.theme.GraphiteElevated
import com.example.ui.theme.GraphiteSurface
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.HairlineSubtle
import com.example.ui.theme.MatteBlack
import com.example.ui.theme.MeteoraDammTint
import com.example.ui.theme.MeteoraTint
import com.example.ui.theme.OrcaTint
import com.example.ui.theme.PancakeTint
import com.example.ui.theme.PumpSwapTint
import com.example.ui.theme.RaydiumAmmTint
import com.example.ui.theme.RaydiumTint
import com.example.ui.theme.SarosTint
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.SignalAmberBg
import com.example.ui.theme.SignalGreen
import com.example.ui.theme.SignalGreenBg
import com.example.ui.theme.SignalRed
import com.example.ui.theme.SignalRedBg
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.ZincMuted
import com.example.ui.theme.ZincSecondary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

object LpFormat {
  fun usdCompact(value: Double): String {
    if (!value.isFinite()) return "$0.00"
    val a = abs(value)
    if (a < 1e-9) return "$0.00"
    val sign = if (value < 0) "-" else ""
    return when {
      a >= 1_000_000_000 -> "${sign}$${String.format(Locale.US, "%.2fB", a / 1_000_000_000)}"
      a >= 1_000_000 -> "${sign}$${String.format(Locale.US, "%.2fM", a / 1_000_000)}"
      a >= 1_000 -> "${sign}$${String.format(Locale.US, "%.1fK", a / 1_000)}"
      a >= 0.01 -> "${sign}$${String.format(Locale.US, "%.2f", a)}"
      else -> "${sign}$${String.format(Locale.US, "%.4f", a)}"
    }
  }

  fun usdSigned(value: Double): String {
    if (!value.isFinite()) return "+$0.00"
    val sign = if (value >= 0) "+" else "-"
    return "${sign}$${String.format(Locale.US, "%,.2f", abs(value))}"
  }

  fun ratio(value: Double): String {
    if (!value.isFinite() || value <= 0.0) return "—"
    return when {
      value >= 1000.0 -> String.format(Locale.US, "%,.1f", value)
      value >= 10.0 -> String.format(Locale.US, "%.2f", value)
      value >= 1.0 -> String.format(Locale.US, "%.4f", value)
      value >= 0.01 -> String.format(Locale.US, "%.5f", value)
      value >= 0.001 -> String.format(Locale.US, "%.6f", value)
      else -> formatMicroSubscript(value)
    }
  }

  private fun formatMicroSubscript(value: Double): String {
    val sci = String.format(Locale.US, "%.3e", value)
    val parts = sci.split('e', 'E')
    if (parts.size != 2) return String.format(Locale.US, "%.6f", value)
    val sigDigits = parts[0].replace(".", "")
    val exp = parts[1].toIntOrNull() ?: return String.format(Locale.US, "%.6f", value)
    val leadingZeros = (-exp) - 1
    if (leadingZeros <= 2) return String.format(Locale.US, "%.6f", value)
    val subscript = leadingZeros.toString().map { digit ->
      when (digit) {
        '0' -> '₀'
        '1' -> '₁'
        '2' -> '₂'
        '3' -> '₃'
        '4' -> '₄'
        '5' -> '₅'
        '6' -> '₆'
        '7' -> '₇'
        '8' -> '₈'
        '9' -> '₉'
        else -> digit
      }
    }.joinToString("")
    return "0.0$subscript$sigDigits"
  }

  fun signedPct(value: Double): String {
    if (!value.isFinite()) return "+0.0%"
    val sign = if (value >= 0) "+" else ""
    return "${sign}${String.format(Locale.US, "%.1f%%", value)}"
  }

  fun relativeAgo(timestampMillis: Long?, nowMillis: Long): String {
    if (timestampMillis == null || timestampMillis <= 0L) return "Syncing"
    val diffSec = ((nowMillis - timestampMillis) / 1000L).coerceAtLeast(0L)
    return when {
      diffSec < 15L -> "Live · just now"
      diffSec < 60L -> "Live · ${diffSec}s ago"
      diffSec < 3600L -> "Live · ${diffSec / 60L}m ago"
      else -> "Live · ${diffSec / 3600L}h ago"
    }
  }
}

fun dexTintColor(protocol: DexProtocol): Color = when (protocol) {
  DexProtocol.METEORA -> MeteoraTint
  DexProtocol.METEORA_DAMM -> MeteoraDammTint
  DexProtocol.RAYDIUM -> RaydiumTint
  DexProtocol.RAYDIUM_AMM -> RaydiumAmmTint
  DexProtocol.ORCA -> OrcaTint
  DexProtocol.PANCAKESWAP -> PancakeTint
  DexProtocol.BYREAL -> ByrealTint
  DexProtocol.SAROS -> SarosTint
  DexProtocol.PUMPSWAP -> PumpSwapTint
  DexProtocol.ALL -> ZincSecondary
}

fun rangeStatusColors(status: RangeStatus): Pair<Color, Color> = when (status) {
  RangeStatus.IN_RANGE -> SignalGreen to SignalGreenBg
  RangeStatus.NEAR_EDGE -> SignalAmber to SignalAmberBg
  RangeStatus.OUT_OF_RANGE_LOW, RangeStatus.OUT_OF_RANGE_HIGH -> SignalRed to SignalRedBg
}

fun rangeStatusLabel(status: RangeStatus): String = when (status) {
  RangeStatus.IN_RANGE -> "In Range"
  RangeStatus.NEAR_EDGE -> "Near Edge"
  RangeStatus.OUT_OF_RANGE_LOW -> "Out Low"
  RangeStatus.OUT_OF_RANGE_HIGH -> "Out High"
}

fun healthTierColors(tier: PoolHealthTier): Pair<Color, Color> = when (tier) {
  PoolHealthTier.STRONG -> SignalGreen to SignalGreenBg
  PoolHealthTier.BALANCED -> BoneWhite to GraphiteElevated
  PoolHealthTier.CAUTION -> SignalAmber to SignalAmberBg
  PoolHealthTier.THIN -> SignalRed to SignalRedBg
}

@Composable
fun rememberTickerMillis(intervalMs: Long = 15_000L): Long {
  var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
  LaunchedEffect(intervalMs) {
    while (true) {
      delay(intervalMs)
      now = System.currentTimeMillis()
    }
  }
  return now
}

@Composable
fun PulsingLiveDot(
  modifier: Modifier = Modifier,
  color: Color = SignalGreen,
  size: Dp = 7.dp
) {
  val transition = rememberInfiniteTransition(label = "live_dot_pulse")
  val pulseAlpha by transition.animateFloat(
    initialValue = 0.55f,
    targetValue = 0.08f,
    animationSpec = infiniteRepeatable(
      animation = tween(durationMillis = 1500, easing = LinearEasing),
      repeatMode = RepeatMode.Restart
    ),
    label = "pulse_alpha"
  )
  val pulseScale by transition.animateFloat(
    initialValue = 1.0f,
    targetValue = 2.15f,
    animationSpec = infiniteRepeatable(
      animation = tween(durationMillis = 1500, easing = LinearEasing),
      repeatMode = RepeatMode.Restart
    ),
    label = "pulse_scale"
  )
  Box(
    modifier = modifier.size(size * 2.2f),
    contentAlignment = Alignment.Center
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      val baseRadius = (size.toPx() / 2f)
      drawCircle(
        color = color.copy(alpha = pulseAlpha),
        radius = baseRadius * pulseScale,
        center = center
      )
      drawCircle(
        color = color,
        radius = baseRadius,
        center = center
      )
    }
  }
}

@Composable
fun ShimmerBox(
  modifier: Modifier = Modifier,
  cornerRadius: Dp = 8.dp
) {
  val transition = rememberInfiniteTransition(label = "shimmer")
  val translateX by transition.animateFloat(
    initialValue = -320f,
    targetValue = 900f,
    animationSpec = infiniteRepeatable(
      animation = tween(durationMillis = 1250, easing = LinearEasing),
      repeatMode = RepeatMode.Restart
    ),
    label = "shimmer_x"
  )
  val brush = Brush.linearGradient(
    colors = listOf(
      GraphiteElevated,
      Color(0xFF252A38),
      GraphiteElevated
    ),
    start = Offset(translateX, 0f),
    end = Offset(translateX + 260f, 120f)
  )
  Box(
    modifier = modifier
      .clip(RoundedCornerShape(cornerRadius))
      .background(brush)
  )
}

@Composable
fun InRangeTopBar(
  walletAddress: String?,
  solBalance: Double?,
  onWalletClick: () -> Unit,
  onOpenPreferences: () -> Unit,
  modifier: Modifier = Modifier
) {
  Row(
    modifier = modifier
      .fillMaxWidth()
      .padding(start = 20.dp, end = 10.dp, top = 10.dp, bottom = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(9.dp)
    ) {
      Canvas(modifier = Modifier.size(20.dp)) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round)
        val left = Path().apply {
          moveTo(w * 0.34f, h * 0.14f)
          lineTo(w * 0.14f, h * 0.14f)
          lineTo(w * 0.14f, h * 0.86f)
          lineTo(w * 0.34f, h * 0.86f)
        }
        val right = Path().apply {
          moveTo(w * 0.66f, h * 0.14f)
          lineTo(w * 0.86f, h * 0.14f)
          lineTo(w * 0.86f, h * 0.86f)
          lineTo(w * 0.66f, h * 0.86f)
        }
        drawPath(left, BoneWhite, style = stroke)
        drawPath(right, BoneWhite, style = stroke)
        drawCircle(color = SignalGreen, radius = 3.dp.toPx(), center = Offset(w / 2f, h / 2f))
      }
      Text(
        text = stringResource(R.string.app_name),
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold,
        color = BoneWhite
      )
    }

    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
      Surface(
        modifier = Modifier
          .testTag("wallet_pill_button")
          .height(36.dp)
          .clip(CircleShape)
          .clickable(onClick = onWalletClick),
        shape = CircleShape,
        color = if (walletAddress != null) GraphiteElevated else BoneWhite,
        border = if (walletAddress != null) BorderStroke(1.dp, HairlineBorder) else null
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 14.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
          if (walletAddress != null) {
            Box(
              modifier = Modifier
                .size(6.5.dp)
                .clip(CircleShape)
                .background(SignalGreen)
            )
            val label = if (solBalance != null) {
              "${String.format(Locale.US, "%.2f", solBalance)} SOL"
            } else {
              Base58.shortenAddress(walletAddress, 4, 4)
            }
            Text(
              text = label,
              style = MaterialTheme.typography.labelMedium,
              color = BoneWhite
            )
          } else {
            Text(
              text = stringResource(R.string.action_connect),
              style = MaterialTheme.typography.labelLarge,
              color = MatteBlack
            )
          }
        }
      }

      IconButton(
        onClick = onOpenPreferences,
        modifier = Modifier
          .size(48.dp)
          .testTag("open_preferences_button")
      ) {
        Icon(
          imageVector = Icons.Outlined.Tune,
          contentDescription = stringResource(R.string.cd_settings),
          tint = ZincSecondary,
          modifier = Modifier.size(20.dp)
        )
      }
    }
  }
}

@Composable
fun SignalPill(
  text: String,
  foreground: Color,
  background: Color,
  modifier: Modifier = Modifier,
  showDot: Boolean = false,
  pulseDot: Boolean = false
) {
  Row(
    modifier = modifier
      .clip(CircleShape)
      .background(background)
      .padding(horizontal = 8.dp, vertical = 3.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(5.dp)
  ) {
    if (showDot) {
      if (pulseDot) {
        PulsingLiveDot(color = foreground, size = 5.dp)
      } else {
        Box(
          modifier = Modifier
            .size(5.5.dp)
            .clip(CircleShape)
            .background(foreground)
        )
      }
    }
    Text(
      text = text,
      style = MaterialTheme.typography.labelSmall,
      color = foreground,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis
    )
  }
}

/**
 * Overlapping dual-token avatar pair powered by real CoinGecko token artwork via Coil,
 * with crisp 2-letter monograms offset cleanly away from the quote token badge so letters
 * are never clipped.
 */
@Composable
fun TokenPairAvatar(
  baseSymbol: String,
  quoteSymbol: String,
  baseImageUrl: String?,
  quoteImageUrl: String?,
  dexProtocol: DexProtocol,
  modifier: Modifier = Modifier,
  primarySize: Dp = 38.dp,
  ringColor: Color = MatteBlack
) {
  val secondarySize = (primarySize * 0.52f).coerceAtLeast(17.dp)
  val containerWidth = primarySize + secondarySize * 0.32f
  val containerHeight = primarySize + 2.dp

  Box(
    modifier = modifier.size(width = containerWidth, height = containerHeight)
  ) {
    SingleTokenCircle(
      symbol = baseSymbol,
      imageUrl = baseImageUrl,
      size = primarySize,
      borderColor = HairlineBorder.copy(alpha = 0.75f),
      offsetMonogramForBadge = true,
      modifier = Modifier.align(Alignment.CenterStart)
    )
    SingleTokenCircle(
      symbol = quoteSymbol,
      imageUrl = quoteImageUrl,
      size = secondarySize,
      borderColor = ringColor,
      borderWidth = 2.dp,
      offsetMonogramForBadge = false,
      modifier = Modifier
        .align(Alignment.BottomEnd)
        .offset(x = 0.dp, y = 0.dp)
    )
  }
}

private fun subtleMonogramSurface(symbol: String): Color {
  val palette = listOf(
    Color(0xFF171E2E),
    Color(0xFF152224),
    Color(0xFF1E1B2B),
    Color(0xFF211E19),
    Color(0xFF16211D),
    Color(0xFF1B1F2A)
  )
  val idx = (symbol.uppercase().hashCode() and 0x7fffffff) % palette.size
  return palette[idx]
}

private object InRangeImageLoader {
  @Volatile
  private var cached: ImageLoader? = null

  fun get(context: Context): ImageLoader {
    return cached ?: synchronized(this) {
      cached ?: ImageLoader.Builder(context.applicationContext)
        .components {
          add(SvgDecoder.Factory())
        }
        .okHttpClient {
          OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .addInterceptor { chain ->
              val req = chain.request().newBuilder()
                .header(
                  "Accept",
                  "image/webp,image/png,image/jpeg,image/svg+xml,image/*;q=0.8"
                )
                .header("User-Agent", "InRange-Android/1.0")
                .build()
              chain.proceed(req)
            }
            .build()
        }
        .respectCacheHeaders(false)
        .crossfade(true)
        .build()
        .also { cached = it }
    }
  }
}

@Composable
private fun SingleTokenCircle(
  symbol: String,
  imageUrl: String?,
  size: Dp,
  borderColor: Color,
  modifier: Modifier = Modifier,
  borderWidth: Dp = 1.dp,
  offsetMonogramForBadge: Boolean = false
) {
  val cleanUrl = remember(imageUrl) {
    val raw = imageUrl?.trim().orEmpty()
    when {
      raw.startsWith("ipfs://", ignoreCase = true) ->
        "https://ipfs.io/ipfs/${raw.substring(7).trimStart('/')}"
      raw.startsWith("https://", ignoreCase = true) || raw.startsWith("http://", ignoreCase = true) -> raw
      else -> null
    }
  }
  val fontSizeSp = if (size >= 32.dp) 11.5.sp else 7.sp
  val initials = symbol.trim().filter { it.isLetterOrDigit() }.take(2).uppercase().ifBlank { "?" }
  val fallbackBg = remember(symbol) { subtleMonogramSurface(symbol) }
  val monogramPadding = if (offsetMonogramForBadge) {
    Modifier.padding(end = 3.dp, bottom = 2.dp)
  } else {
    Modifier
  }

  Box(
    modifier = modifier
      .size(size)
      .clip(CircleShape)
      .background(fallbackBg)
      .border(borderWidth, borderColor, CircleShape),
    contentAlignment = Alignment.Center
  ) {
    if (cleanUrl == null) {
      Text(
        text = initials,
        style = MaterialTheme.typography.labelMedium.copy(fontSize = fontSizeSp),
        color = BoneWhite,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        modifier = monogramPadding
      )
    } else {
      val context = LocalContext.current
      val imageLoader = remember(context) { InRangeImageLoader.get(context) }
      SubcomposeAsyncImage(
        model = remember(cleanUrl) {
          ImageRequest.Builder(context)
            .data(cleanUrl)
            .crossfade(true)
            .build()
        },
        imageLoader = imageLoader,
        contentDescription = "$symbol token logo",
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
        loading = {
          Box(
            modifier = Modifier
              .fillMaxSize()
              .background(fallbackBg),
            contentAlignment = Alignment.Center
          ) {
            Text(
              text = initials,
              style = MaterialTheme.typography.labelMedium.copy(fontSize = fontSizeSp),
              color = ZincSecondary,
              fontWeight = FontWeight.Bold,
              maxLines = 1,
              modifier = monogramPadding
            )
          }
        },
        error = {
          Box(
            modifier = Modifier
              .fillMaxSize()
              .background(fallbackBg),
            contentAlignment = Alignment.Center
          ) {
            Text(
              text = initials,
              style = MaterialTheme.typography.labelMedium.copy(fontSize = fontSizeSp),
              color = BoneWhite,
              fontWeight = FontWeight.Bold,
              maxLines = 1,
              modifier = monogramPadding
            )
          }
        }
      )
    }
  }
}

/**
 * Tactile Live Range Heartbeat Bar showing where live pair price sits inside [minRatio, maxRatio].
 */
@Composable
fun RangeHeartbeatBar(
  cursorFraction: Float,
  status: RangeStatus,
  modifier: Modifier = Modifier
) {
  val target = when (status) {
    RangeStatus.OUT_OF_RANGE_LOW -> 0.04f
    RangeStatus.OUT_OF_RANGE_HIGH -> 0.96f
    else -> 0.12f + cursorFraction.coerceIn(0f, 1f) * 0.76f
  }
  val animatedPos by animateFloatAsState(
    targetValue = target,
    animationSpec = spring(
      dampingRatio = Spring.DampingRatioMediumBouncy,
      stiffness = Spring.StiffnessMediumLow
    ),
    label = "range_cursor"
  )
  val (dotColor, _) = rangeStatusColors(status)

  Canvas(
    modifier = modifier
      .fillMaxWidth()
      .height(26.dp)
  ) {
    val w = size.width
    val cy = size.height / 2f
    val trackHeight = 6.dp.toPx()
    val rangeStart = w * 0.12f
    val rangeEnd = w * 0.88f
    val rangeWidth = rangeEnd - rangeStart

    drawRoundRect(
      color = GraphiteElevated,
      topLeft = Offset(0f, cy - trackHeight / 2f),
      size = Size(w, trackHeight),
      cornerRadius = CornerRadius(trackHeight, trackHeight)
    )

    drawRoundRect(
      color = dotColor.copy(alpha = 0.22f),
      topLeft = Offset(rangeStart, cy - trackHeight / 2f),
      size = Size(rangeWidth, trackHeight),
      cornerRadius = CornerRadius(trackHeight, trackHeight)
    )

    val edgeInset = rangeWidth * 0.10f
    drawLine(
      color = ZincMuted.copy(alpha = 0.55f),
      start = Offset(rangeStart + edgeInset, cy - 5.dp.toPx()),
      end = Offset(rangeStart + edgeInset, cy + 5.dp.toPx()),
      strokeWidth = 1.dp.toPx()
    )
    drawLine(
      color = ZincMuted.copy(alpha = 0.55f),
      start = Offset(rangeEnd - edgeInset, cy - 5.dp.toPx()),
      end = Offset(rangeEnd - edgeInset, cy + 5.dp.toPx()),
      strokeWidth = 1.dp.toPx()
    )

    drawLine(
      color = BoneWhite.copy(alpha = 0.85f),
      start = Offset(rangeStart, cy - 8.dp.toPx()),
      end = Offset(rangeStart, cy + 8.dp.toPx()),
      strokeWidth = 2.dp.toPx(),
      cap = StrokeCap.Round
    )
    drawLine(
      color = BoneWhite.copy(alpha = 0.85f),
      start = Offset(rangeEnd, cy - 8.dp.toPx()),
      end = Offset(rangeEnd, cy + 8.dp.toPx()),
      strokeWidth = 2.dp.toPx(),
      cap = StrokeCap.Round
    )

    val cx = w * animatedPos
    drawCircle(
      color = dotColor.copy(alpha = 0.28f),
      radius = 9.dp.toPx(),
      center = Offset(cx, cy)
    )
    drawCircle(
      color = dotColor,
      radius = 5.dp.toPx(),
      center = Offset(cx, cy)
    )
    drawCircle(
      color = MatteBlack,
      radius = 1.8.dp.toPx(),
      center = Offset(cx, cy)
    )
  }
}

/**
 * Touch-scrubbable CoinGecko OHLCV chart with crisp area gradient, emerald [minRatio, maxRatio]
 * band overlay, and subtle breakout line coloring (without muddy full-bleed red washes).
 */
@Composable
fun OhlcvRangeChart(
  candles: List<OhlcvCandle>,
  currentRatio: Double,
  minRatio: Double,
  maxRatio: Double,
  modifier: Modifier = Modifier,
  showHeader: Boolean = true,
  onScrubChange: ((OhlcvCandle?) -> Unit)? = null
) {
  val haptic = LocalHapticFeedback.current
  val validCandles = remember(candles) {
    candles.filter { it.close.isFinite() && it.close > 0.0 && it.low.isFinite() && it.high.isFinite() }
  }
  var scrubbedIndex by remember(validCandles) { mutableStateOf<Int?>(null) }
  val timeFmt = remember { SimpleDateFormat("MMM d, HH:mm", Locale.US) }

  val scrubbedCandle = scrubbedIndex?.let { validCandles.getOrNull(it) }
  val displayPrice = scrubbedCandle?.close ?: currentRatio
  val scrubbedInRange = displayPrice in minRatio..maxRatio

  LaunchedEffect(scrubbedCandle) {
    onScrubChange?.invoke(scrubbedCandle)
  }

  Column(modifier = modifier.fillMaxWidth()) {
    if (showHeader) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(bottom = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          Text(
            text = LpFormat.ratio(displayPrice),
            style = MaterialTheme.typography.titleLarge,
            color = BoneWhite
          )
          if (scrubbedCandle != null) {
            SignalPill(
              text = if (scrubbedInRange) "In Bounds" else "Out of Bounds",
              foreground = if (scrubbedInRange) SignalGreen else SignalRed,
              background = if (scrubbedInRange) SignalGreenBg else SignalRedBg
            )
          }
        }
        Text(
          text = scrubbedCandle?.let { timeFmt.format(Date(it.timestampSeconds * 1000L)) }
            ?: "Drag to scrub",
          style = MaterialTheme.typography.labelSmall,
          color = ZincMuted
        )
      }
    }

    Surface(
      shape = RoundedCornerShape(14.dp),
      color = MatteBlack,
      border = BorderStroke(0.8.dp, HairlineSubtle),
      modifier = Modifier
        .fillMaxWidth()
        .height(186.dp)
    ) {
      if (validCandles.size < 2) {
        Box(contentAlignment = Alignment.Center) {
          Text(
            text = "Live OHLCV candles unavailable for this timeframe",
            style = MaterialTheme.typography.bodySmall,
            color = ZincMuted
          )
        }
      } else {
        val domainBounds = remember(validCandles, minRatio, maxRatio, currentRatio) {
          val candleMin = validCandles.minOf { it.low.coerceAtMost(it.close) }
          val candleMax = validCandles.maxOf { it.high.coerceAtLeast(it.close) }
          val rawMin = minOf(candleMin, minRatio, currentRatio)
          val rawMax = maxOf(candleMax, maxRatio, currentRatio)
          val rawSpan = (rawMax - rawMin).coerceAtLeast(0.0)
          val mid = ((rawMin + rawMax) * 0.5).coerceAtLeast(1e-12)
          val pad = maxOf(rawSpan * 0.14, mid * 0.0006)
          val dMin = (rawMin - pad).coerceAtLeast(0.0)
          val dMax = rawMax + pad
          dMin to (dMax - dMin).coerceAtLeast(1e-12)
        }
        val domainMin = domainBounds.first
        val span = domainBounds.second
        val padH = 10.dp
        val padV = 14.dp
        val density = LocalDensity.current

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
          val totalHeightPx = with(density) { maxHeight.toPx() }
          val padVPx = with(density) { padV.toPx() }
          val plotHeightPx = (totalHeightPx - padVPx * 2f).coerceAtLeast(1f)

          fun normOf(price: Double): Float = ((price - domainMin) / span).toFloat().coerceIn(0f, 1f)
          val yHighAbsPx = padVPx + plotHeightPx * (1f - normOf(maxRatio))
          val yLowAbsPx = padVPx + plotHeightPx * (1f - normOf(minRatio))

          Canvas(
            modifier = Modifier
              .fillMaxSize()
              .padding(horizontal = padH, vertical = padV)
              .pointerInput(validCandles) {
                detectTapGestures(
                  onPress = { offset ->
                    if (size.width <= 0) return@detectTapGestures
                    val idx = ((offset.x / size.width) * (validCandles.size - 1))
                      .toInt()
                      .coerceIn(0, validCandles.lastIndex)
                    scrubbedIndex = idx
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    tryAwaitRelease()
                    scrubbedIndex = null
                  }
                )
              }
              .pointerInput(validCandles) {
                detectHorizontalDragGestures(
                  onDragEnd = { scrubbedIndex = null },
                  onDragCancel = { scrubbedIndex = null },
                  onHorizontalDrag = { change, _ ->
                    if (size.width <= 0) return@detectHorizontalDragGestures
                    val idx = ((change.position.x / size.width) * (validCandles.size - 1))
                      .toInt()
                      .coerceIn(0, validCandles.lastIndex)
                    if (idx != scrubbedIndex) {
                      scrubbedIndex = idx
                      haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                  }
                )
              }
          ) {
            val w = size.width
            val h = size.height
            val list = validCandles

            fun yFor(price: Double): Float {
              val norm = ((price - domainMin) / span).toFloat().coerceIn(0f, 1f)
              return h * (1f - norm)
            }

            val yHigh = yFor(maxRatio)
            val yLow = yFor(minRatio)

            // Subtle horizontal reference grid lines (25%, 50%, 75%)
            listOf(0.25f, 0.5f, 0.75f).forEach { frac ->
              drawLine(
                color = HairlineSubtle.copy(alpha = 0.55f),
                start = Offset(0f, h * frac),
                end = Offset(w, h * frac),
                strokeWidth = 0.7.dp.toPx()
              )
            }

            // Clean emerald In-Range zone (no muddy red background wash)
            drawRect(
              brush = Brush.verticalGradient(
                colors = listOf(
                  SignalGreen.copy(alpha = 0.13f),
                  SignalGreen.copy(alpha = 0.06f),
                  SignalGreen.copy(alpha = 0.13f)
                ),
                startY = yHigh,
                endY = yLow
              ),
              topLeft = Offset(0f, yHigh),
              size = Size(w, (yLow - yHigh).coerceAtLeast(2f))
            )

            // Translucent High-Low intra-candle volatility wick ribbon
            val wickRibbon = Path().apply {
              list.forEachIndexed { idx, c ->
                val x = (idx.toFloat() / (list.size - 1)) * w
                val yTop = yFor(c.high.coerceAtLeast(c.close))
                if (idx == 0) moveTo(x, yTop) else lineTo(x, yTop)
              }
              for (idx in list.lastIndex downTo 0) {
                val c = list[idx]
                val x = (idx.toFloat() / (list.size - 1)) * w
                val yBot = yFor(c.low.coerceAtMost(c.close))
                lineTo(x, yBot)
              }
              close()
            }
            drawPath(path = wickRibbon, color = BoneWhite.copy(alpha = 0.08f))

            // Subtle amber wick whiskers where intra-candle highs/lows breached the range bounds
            val whiskerStroke = 1.2.dp.toPx()
            list.forEachIndexed { idx, c ->
              val x = (idx.toFloat() / (list.size - 1)) * w
              if (c.high > maxRatio) {
                val ySpike = yFor(c.high)
                drawLine(
                  color = SignalAmber.copy(alpha = 0.52f),
                  start = Offset(x, ySpike),
                  end = Offset(x, yHigh),
                  strokeWidth = whiskerStroke,
                  cap = StrokeCap.Round
                )
              }
              if (c.low < minRatio) {
                val yDip = yFor(c.low)
                drawLine(
                  color = SignalAmber.copy(alpha = 0.52f),
                  start = Offset(x, yLow),
                  end = Offset(x, yDip),
                  strokeWidth = whiskerStroke,
                  cap = StrokeCap.Round
                )
              }
            }

            // Build price line & soft vertical area fill path
            val linePath = Path()
            val areaPath = Path()
            list.forEachIndexed { idx, c ->
              val x = (idx.toFloat() / (list.size - 1)) * w
              val y = yFor(c.close)
              if (idx == 0) {
                linePath.moveTo(x, y)
                areaPath.moveTo(x, h)
                areaPath.lineTo(x, y)
              } else {
                linePath.lineTo(x, y)
                areaPath.lineTo(x, y)
              }
            }
            areaPath.lineTo(w, h)
            areaPath.close()

            drawPath(
              path = areaPath,
              brush = Brush.verticalGradient(
                colors = listOf(
                  BoneWhite.copy(alpha = 0.10f),
                  BoneWhite.copy(alpha = 0.015f),
                  Color.Transparent
                ),
                startY = 0f,
                endY = h
              )
            )

            // Upper & lower dashed range bounds
            val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 7f), 0f)
            drawLine(
              color = SignalGreen.copy(alpha = 0.78f),
              start = Offset(0f, yHigh),
              end = Offset(w, yHigh),
              strokeWidth = 1.1.dp.toPx(),
              pathEffect = dash
            )
            drawLine(
              color = SignalGreen.copy(alpha = 0.78f),
              start = Offset(0f, yLow),
              end = Offset(w, yLow),
              strokeWidth = 1.1.dp.toPx(),
              pathEffect = dash
            )

            // Crisp close price path
            drawPath(
              path = linePath,
              color = BoneWhite,
              style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )

            // Live dot with soft halo at rightmost candle
            val lastX = w
            val lastY = yFor(list.last().close)
            val lastInRange = list.last().close in minRatio..maxRatio
            val dotColor = if (lastInRange) SignalGreen else SignalRed
            drawCircle(color = dotColor.copy(alpha = 0.28f), radius = 7.5.dp.toPx(), center = Offset(lastX, lastY))
            drawCircle(color = dotColor, radius = 3.6.dp.toPx(), center = Offset(lastX, lastY))

            // Interactive scrub crosshair + highlighted candle wick span
            scrubbedIndex?.let { idx ->
              val candle = list[idx]
              val sx = (idx.toFloat() / (list.size - 1)) * w
              val sy = yFor(candle.close)
              val syHigh = yFor(candle.high.coerceAtLeast(candle.close))
              val syLow = yFor(candle.low.coerceAtMost(candle.close))
              val scrubDotColor = if (candle.close in minRatio..maxRatio) SignalGreen else SignalRed
              drawLine(
                color = BoneWhite.copy(alpha = 0.26f),
                start = Offset(sx, 0f),
                end = Offset(sx, h),
                strokeWidth = 1.dp.toPx()
              )
              drawLine(
                color = BoneWhite.copy(alpha = 0.72f),
                start = Offset(sx, syHigh),
                end = Offset(sx, syLow),
                strokeWidth = 2.4.dp.toPx(),
                cap = StrokeCap.Round
              )
              drawCircle(color = scrubDotColor.copy(alpha = 0.26f), radius = 8.dp.toPx(), center = Offset(sx, sy))
              drawCircle(color = scrubDotColor, radius = 4.dp.toPx(), center = Offset(sx, sy))
            }
          }

          // Pinned Max & Min price bound tags aligned dynamically to the dashed lines without overlap
          val pillHeightPx = with(density) { 18.dp.toPx() }
          val edgeMarginPx = with(density) { 5.dp.toPx() }
          val gapPx = with(density) { 3.dp.toPx() }

          val maxTagTopPx = (yHighAbsPx - pillHeightPx - gapPx)
            .coerceIn(edgeMarginPx, (totalHeightPx - pillHeightPx * 2f - edgeMarginPx - gapPx).coerceAtLeast(edgeMarginPx))
          val minTagTopPx = (yLowAbsPx + gapPx)
            .coerceIn(maxTagTopPx + pillHeightPx + gapPx, (totalHeightPx - pillHeightPx - edgeMarginPx).coerceAtLeast(maxTagTopPx + pillHeightPx + gapPx))

          ChartBoundLabelPill(
            prefix = "Max",
            price = LpFormat.ratio(maxRatio),
            modifier = Modifier
              .align(Alignment.TopStart)
              .padding(start = 10.dp)
              .offset { IntOffset(0, maxTagTopPx.roundToInt()) }
              .testTag("chart_bound_max_label")
          )
          ChartBoundLabelPill(
            prefix = "Min",
            price = LpFormat.ratio(minRatio),
            modifier = Modifier
              .align(Alignment.TopStart)
              .padding(start = 10.dp)
              .offset { IntOffset(0, minTagTopPx.roundToInt()) }
              .testTag("chart_bound_min_label")
          )
        }
      }
    }
  }
}

@Composable
private fun ChartBoundLabelPill(
  prefix: String,
  price: String,
  modifier: Modifier = Modifier
) {
  Surface(
    modifier = modifier.height(18.dp),
    shape = RoundedCornerShape(5.dp),
    color = MatteBlack.copy(alpha = 0.86f),
    border = BorderStroke(0.6.dp, SignalGreen.copy(alpha = 0.45f))
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 5.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
      Text(
        text = prefix,
        style = MaterialTheme.typography.labelSmall.copy(
          fontSize = 9.5.sp,
          fontWeight = FontWeight.Medium
        ),
        color = ZincSecondary,
        maxLines = 1
      )
      Text(
        text = price,
        style = MaterialTheme.typography.labelSmall.copy(
          fontFamily = JetBrainsMonoFontFamily,
          fontSize = 9.5.sp,
          fontWeight = FontWeight.SemiBold
        ),
        color = SignalGreen,
        maxLines = 1
      )
    }
  }
}

/**
 * Slim, high-precision fintech slider with a 4dp track and crisp 18dp circular thumb.
 * Replaces chunky default Material 3 bar-thumb sliders inside precision range controls.
 */
@Composable
fun FintechRangeSlider(
  value: Float,
  onValueChange: (Float) -> Unit,
  valueRange: ClosedFloatingPointRange<Float>,
  modifier: Modifier = Modifier,
  activeColor: Color = SignalGreen
) {
  val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(1e-6f)
  val fraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)

  Box(
    modifier = modifier
      .fillMaxWidth()
      .height(38.dp)
      .pointerInput(valueRange) {
        detectTapGestures { offset ->
          val w = size.width.toFloat().coerceAtLeast(1f)
          val pad = 10.dp.toPx()
          val usable = (w - pad * 2f).coerceAtLeast(1f)
          val norm = ((offset.x - pad) / usable).coerceIn(0f, 1f)
          onValueChange(valueRange.start + norm * span)
        }
      }
      .pointerInput(valueRange) {
        detectHorizontalDragGestures { change, _ ->
          change.consume()
          val w = size.width.toFloat().coerceAtLeast(1f)
          val pad = 10.dp.toPx()
          val usable = (w - pad * 2f).coerceAtLeast(1f)
          val norm = ((change.position.x - pad) / usable).coerceIn(0f, 1f)
          onValueChange(valueRange.start + norm * span)
        }
      },
    contentAlignment = Alignment.Center
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      val pad = 10.dp.toPx()
      val cy = size.height / 2f
      val trackHeight = 4.dp.toPx()
      val trackStart = pad
      val trackEnd = (size.width - pad).coerceAtLeast(trackStart + 1f)
      val trackWidth = trackEnd - trackStart
      val thumbX = trackStart + trackWidth * fraction

      // Inactive track
      drawRoundRect(
        color = GraphiteElevated,
        topLeft = Offset(trackStart, cy - trackHeight / 2f),
        size = Size(trackWidth, trackHeight),
        cornerRadius = CornerRadius(trackHeight, trackHeight)
      )

      // Active track
      drawRoundRect(
        color = activeColor,
        topLeft = Offset(trackStart, cy - trackHeight / 2f),
        size = Size((thumbX - trackStart).coerceAtLeast(2f), trackHeight),
        cornerRadius = CornerRadius(trackHeight, trackHeight)
      )

      // Subtle thumb halo + crisp circular BoneWhite knob
      drawCircle(
        color = activeColor.copy(alpha = 0.22f),
        radius = 12.dp.toPx(),
        center = Offset(thumbX, cy)
      )
      drawCircle(
        color = BoneWhite,
        radius = 8.dp.toPx(),
        center = Offset(thumbX, cy)
      )
      drawCircle(
        color = MatteBlack,
        radius = 2.6.dp.toPx(),
        center = Offset(thumbX, cy)
      )
    }
  }
}

@Composable
fun MatteCard(
  modifier: Modifier = Modifier,
  onClick: (() -> Unit)? = null,
  content: @Composable () -> Unit
) {
  val baseMod = if (onClick != null) {
    modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(18.dp))
      .clickable(onClick = onClick)
  } else {
    modifier.fillMaxWidth()
  }

  Surface(
    modifier = baseMod,
    shape = RoundedCornerShape(18.dp),
    color = GraphiteSurface,
    border = BorderStroke(0.8.dp, HairlineBorder.copy(alpha = 0.72f))
  ) {
    content()
  }
}
