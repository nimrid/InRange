package com.example

import android.Manifest
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.automirrored.outlined.ShowChart
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.alerts.LpNotificationManager
import com.example.data.jupiter.JupiterSwapClient
import com.example.ui.InRangeTab
import com.example.ui.InRangeUiState
import com.example.ui.InRangeViewModel
import com.example.ui.components.InRangeTopBar
import com.example.ui.screens.AlertsVaultScreen
import com.example.ui.screens.DiscoverScreen
import com.example.ui.screens.HomeHeartbeatScreen
import com.example.ui.sheets.NoWalletFoundDialog
import com.example.ui.sheets.PreferencesSheet
import com.example.ui.sheets.RangeLabSheet
import com.example.ui.sheets.RebalanceSwapSheet
import com.example.ui.sheets.WalletLpScanSheet
import com.example.widget.InRangeWidgetProvider
import com.example.ui.theme.BoneWhite
import com.example.ui.theme.GraphiteElevated
import com.example.ui.theme.GraphiteSurface
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.HairlineSubtle
import com.example.ui.theme.InRangeTheme
import com.example.ui.theme.MatteBlack
import com.example.ui.theme.SignalGreen
import com.example.ui.theme.SignalRed
import com.example.ui.theme.ZincMuted
import com.example.ui.theme.ZincSecondary
import com.solana.mobilewalletadapter.clientlib.ActivityResultSender
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class RebalanceDeepLink(
  val poolAddress: String,
  val pairName: String,
  val dexId: String,
  val baseMint: String,
  val quoteMint: String
)

class MainActivity : ComponentActivity() {
  private lateinit var activityResultSender: ActivityResultSender
  private val _pendingDeepLink = MutableStateFlow<RebalanceDeepLink?>(null)
  private val pendingDeepLink: StateFlow<RebalanceDeepLink?> = _pendingDeepLink.asStateFlow()
  private val _pendingSharedText = MutableStateFlow<String?>(null)
  private val pendingSharedText: StateFlow<String?> = _pendingSharedText.asStateFlow()

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge(
      statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
      navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
    )

    // Register MWA ActivityResultSender once before setContent
    activityResultSender = ActivityResultSender(this)
    extractIntentPayloads(intent)

    setContent {
      InRangeTheme {
        val viewModel: InRangeViewModel = viewModel()
        val uiState by viewModel.uiState.collectAsStateWithLifecycle()
        val deepLink by pendingDeepLink.collectAsStateWithLifecycle()
        val sharedText by pendingSharedText.collectAsStateWithLifecycle()

        LaunchedEffect(deepLink) {
          val link = deepLink ?: return@LaunchedEffect
          val parts = link.pairName.split("/").map { it.trim().split(Regex("\\s+")).firstOrNull().orEmpty() }
          viewModel.openRebalanceSheet(
            poolAddress = link.poolAddress,
            pairName = link.pairName,
            dexId = link.dexId,
            baseMint = link.baseMint,
            quoteMint = link.quoteMint,
            baseSymbol = parts.getOrNull(0).orEmpty().ifBlank { "TOKEN" },
            quoteSymbol = parts.getOrNull(1).orEmpty().ifBlank { "SOL" }
          )
          _pendingDeepLink.value = null
        }

        LaunchedEffect(sharedText) {
          val text = sharedText ?: return@LaunchedEffect
          viewModel.handleSharedText(text)
          _pendingSharedText.value = null
        }

        InRangeAppRoot(
          uiState = uiState,
          viewModel = viewModel,
          activityResultSender = activityResultSender
        )
      }
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    extractIntentPayloads(intent)
  }

  private fun extractIntentPayloads(intent: Intent?) {
    if (intent == null) return
    if (intent.action == Intent.ACTION_SEND && intent.type == "text/plain") {
      val shared = intent.getStringExtra(Intent.EXTRA_TEXT)
      if (!shared.isNullOrBlank()) {
        _pendingSharedText.value = shared
        return
      }
    }
    if (!intent.hasExtra(LpNotificationManager.EXTRA_REBALANCE_POOL)) return
    val poolAddress = intent.getStringExtra(LpNotificationManager.EXTRA_REBALANCE_POOL).orEmpty()
    val baseMint = intent.getStringExtra(LpNotificationManager.EXTRA_BASE_MINT).orEmpty()
    val quoteMint = intent.getStringExtra(LpNotificationManager.EXTRA_QUOTE_MINT).orEmpty()
    if (poolAddress.isBlank() && baseMint.isBlank() && quoteMint.isBlank()) return
    _pendingDeepLink.value = RebalanceDeepLink(
      poolAddress = poolAddress,
      pairName = intent.getStringExtra(LpNotificationManager.EXTRA_PAIR_NAME).orEmpty().ifBlank { "LP Position" },
      dexId = intent.getStringExtra(LpNotificationManager.EXTRA_DEX_ID).orEmpty(),
      baseMint = baseMint,
      quoteMint = quoteMint
    )
  }
}

@Composable
private fun InRangeAppRoot(
  uiState: InRangeUiState,
  viewModel: InRangeViewModel,
  activityResultSender: ActivityResultSender
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current

  // Keep CoinGecko WebSocket strictly foreground-only to save battery and API credits
  DisposableEffect(lifecycleOwner, viewModel) {
    val observer = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_START -> viewModel.setAppInForeground(true)
        Lifecycle.Event.ON_STOP -> viewModel.setAppInForeground(false)
        else -> Unit
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
      viewModel.setAppInForeground(true)
    }
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      viewModel.setAppInForeground(false)
    }
  }

  val notificationPermissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission()
  ) { granted ->
    viewModel.updateNotificationPermission(granted)
    if (granted) {
      viewModel.showToast("Live push alerts armed for range exits.")
    } else {
      viewModel.showToast("Notification permission denied — enable in Android Settings for push alerts.", isError = true)
    }
  }

  val openExternalUrl: (String) -> Unit = { url ->
    val cleaned = url.trim()
    if (!cleaned.startsWith("https://") && !cleaned.startsWith("http://")) {
      viewModel.showToast("Unsupported link format", isError = true)
    } else {
      runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, cleaned.toUri()))
      }.onFailure {
        viewModel.showToast("Unable to open link", isError = true)
      }
    }
  }

  val requestNotifications: () -> Unit = {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    } else {
      viewModel.updateNotificationPermission(true)
    }
  }

  // Return to Home Heartbeat when pressing Back from Discover or Alerts
  BackHandler(enabled = uiState.selectedTab != InRangeTab.HOME) {
    viewModel.selectTab(InRangeTab.HOME)
  }

  // Auto-dismiss transient toast banner
  LaunchedEffect(uiState.toastMessage) {
    if (uiState.toastMessage != null) {
      delay(3400L)
      viewModel.clearToast()
    }
  }

  BoxWithConstraints(
    modifier = Modifier
      .fillMaxSize()
      .background(MatteBlack)
  ) {
    val useNavigationRail = maxWidth >= 600.dp

    if (useNavigationRail) {
      Row(modifier = Modifier.fillMaxSize()) {
        InRangeNavigationRail(
          selectedTab = uiState.selectedTab,
          unreadAlerts = uiState.unreadAlertsCount,
          onSelectTab = viewModel::selectTab
        )
        VerticalDivider(color = HairlineSubtle)
        Column(
          modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .statusBarsPadding()
        ) {
          InRangeTopBar(
            walletAddress = uiState.session.publicKeyBase58,
            solBalance = uiState.solBalance,
            onWalletClick = {
              if (uiState.isMwaConnected) {
                viewModel.selectTab(InRangeTab.ALERTS)
              } else {
                viewModel.connectWallet(activityResultSender)
              }
            },
            onOpenPreferences = { viewModel.setPreferencesSheetVisible(true) }
          )
          Box(modifier = Modifier.weight(1f)) {
            InRangeTabContent(
              uiState = uiState,
              viewModel = viewModel,
              onRequestNotifications = requestNotifications,
              onOpenExternalUrl = openExternalUrl
            )
          }
        }
      }
    } else {
      Scaffold(
        containerColor = MatteBlack,
        topBar = {
          Box(modifier = Modifier.statusBarsPadding()) {
            InRangeTopBar(
              walletAddress = uiState.session.publicKeyBase58,
              solBalance = uiState.solBalance,
              onWalletClick = {
                if (uiState.isMwaConnected) {
                  viewModel.selectTab(InRangeTab.ALERTS)
                } else {
                  viewModel.connectWallet(activityResultSender)
                }
              },
              onOpenPreferences = { viewModel.setPreferencesSheetVisible(true) }
            )
          }
        },
        bottomBar = {
          InRangeBottomBar(
            selectedTab = uiState.selectedTab,
            unreadAlerts = uiState.unreadAlertsCount,
            onSelectTab = viewModel::selectTab
          )
        }
      ) { innerPadding ->
        Box(
          modifier = Modifier
            .fillMaxSize()
            .padding(innerPadding)
        ) {
          InRangeTabContent(
            uiState = uiState,
            viewModel = viewModel,
            onRequestNotifications = requestNotifications,
            onOpenExternalUrl = openExternalUrl
          )
        }
      }
    }

    // Transient Matte Toast Banner
    AnimatedVisibility(
      visible = uiState.toastMessage != null,
      enter = fadeIn(),
      exit = fadeOut(),
      modifier = Modifier
        .align(Alignment.BottomCenter)
        .navigationBarsPadding()
        .padding(horizontal = 20.dp, vertical = if (useNavigationRail) 20.dp else 88.dp)
    ) {
      uiState.toastMessage?.let { msg ->
        Surface(
          shape = RoundedCornerShape(14.dp),
          color = GraphiteElevated,
          border = BorderStroke(
            1.dp,
            if (uiState.toastIsError) SignalRed.copy(alpha = 0.6f) else HairlineBorder
          ),
          shadowElevation = 6.dp
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            Box(
              modifier = Modifier
                .size(7.dp)
                .background(
                  color = if (uiState.toastIsError) SignalRed else SignalGreen,
                  shape = RoundedCornerShape(50)
                )
            )
            Text(
              text = msg,
              style = MaterialTheme.typography.bodySmall,
              color = BoneWhite
            )
          }
        }
      }
    }

    // MWA Signing Busy Overlay
    if (uiState.isBusyMwa) {
      Box(
        modifier = Modifier
          .fillMaxSize()
          .background(MatteBlack.copy(alpha = 0.72f)),
        contentAlignment = Alignment.Center
      ) {
        Surface(
          shape = RoundedCornerShape(20.dp),
          color = GraphiteSurface,
          border = BorderStroke(1.dp, HairlineBorder)
        ) {
          Column(
            modifier = Modifier.padding(horizontal = 28.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
          ) {
            CircularProgressIndicator(
              color = BoneWhite,
              strokeWidth = 2.4.dp,
              modifier = Modifier.size(28.dp)
            )
            Text(
              text = uiState.busyMwaLabel ?: "Connecting wallet...",
              style = MaterialTheme.typography.bodyMedium,
              color = BoneWhite
            )
          }
        }
      }
    }
  }

  // Modal Sheets & Dialogs
  uiState.rangeLab?.let { labState ->
    val depositPlan = remember(
      labState.pool.poolAddress,
      labState.lowerPctOffset,
      labState.upperPctOffset,
      labState.depositUsd,
      labState.dlmmShape,
      uiState.solBalance,
      uiState.walletTokens
    ) {
      viewModel.computeRangeLabDepositPlan(labState)
    }
    RangeLabSheet(
      state = labState,
      depositPlan = depositPlan,
      onDismiss = viewModel::closeRangeLab,
      onChangeTimeframe = viewModel::changeRangeLabTimeframe,
      onUpdateBounds = viewModel::updateRangeLabBounds,
      onUpdateExactPrices = viewModel::updateRangeLabExactPrices,
      onUpdateAlertGuards = viewModel::updateRangeLabAlertGuards,
      onUpdateDeposit = viewModel::updateRangeLabDeposit,
      onSelectShape = viewModel::updateRangeLabShape,
      onSavePosition = { viewModel.saveRangeLabPosition(asWatchlist = false) },
      onSaveWatchlist = { viewModel.saveRangeLabPosition(asWatchlist = true) },
      onSwitchPool = { altPool -> viewModel.openRangeLab(altPool) },
      onOpenRebalance = {
        viewModel.openRebalanceSheet(
          poolAddress = labState.pool.poolAddress,
          pairName = labState.pool.name,
          dexId = labState.pool.dexId,
          baseMint = labState.pool.baseMint,
          quoteMint = labState.pool.quoteMint,
          baseSymbol = labState.pool.baseSymbol,
          quoteSymbol = labState.pool.quoteSymbol,
          baseDecimals = labState.pool.baseDecimals,
          quoteDecimals = labState.pool.quoteDecimals
        )
      },
      onOpenRatioPrepSwap = viewModel::openRatioPrepSwapFromLab,
      onSelectTradeMinVolume = viewModel::setRangeLabTradeMinVolume,
      onNotifyCopied = { msg -> viewModel.showToast(msg, isError = false) },
      onOpenExternalUrl = openExternalUrl
    )
  }

  uiState.rebalanceSheet?.let { rebalanceState ->
    RebalanceSwapSheet(
      state = rebalanceState,
      isBusyMwa = uiState.isBusyMwa,
      cluster = uiState.session.cluster,
      onDismiss = viewModel::closeRebalanceSheet,
      onAmountChange = viewModel::updateRebalanceAmount,
      onApplyBalanceFraction = viewModel::applyWalletBalanceFraction,
      onFlipDirection = viewModel::flipRebalanceDirection,
      onSlippageChange = viewModel::updateRebalanceSlippage,
      onRefreshQuote = viewModel::fetchJupiterQuote,
      onExecuteSwap = { viewModel.executeJupiterRebalanceSwap(activityResultSender) },
      onSwitchToMainnet = { viewModel.saveCluster(com.example.solana.SolanaCluster.MAINNET) },
      onOpenExternalUrl = openExternalUrl
    )
  }

  if (uiState.showPreferencesSheet) {
    PreferencesSheet(
      uiState = uiState,
      onDismiss = { viewModel.setPreferencesSheetVisible(false) },
      onSaveCluster = viewModel::saveCluster,
      onSavePollInterval = viewModel::savePollInterval,
      onSaveDefaultDeposit = viewModel::saveDefaultDepositUsd,
      onRunDiagnostic = viewModel::runCoinGeckoDiagnostic,
      onPinWidget = {
        val pinned = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
          val manager = AppWidgetManager.getInstance(context)
          val provider = ComponentName(context, InRangeWidgetProvider::class.java)
          if (manager.isRequestPinAppWidgetSupported) {
            manager.requestPinAppWidget(provider, null, null)
          } else {
            false
          }
        } else {
          false
        }
        if (pinned) {
          viewModel.setPreferencesSheetVisible(false)
        } else {
          viewModel.showToast("Long-press your home screen → Widgets → InRange to add it.")
        }
      },
      onDisconnectWallet = { viewModel.disconnectWallet(activityResultSender) }
    )
  }

  uiState.walletLpScan?.let { scanState ->
    WalletLpScanSheet(
      state = scanState,
      connectedWalletAddress = uiState.session.publicKeyBase58,
      isPositionTracked = viewModel::isDiscoveredPositionTracked,
      onDismiss = viewModel::closeWalletLpScanner,
      onWalletInputChange = viewModel::updateScanWalletInput,
      onUseConnectedWallet = viewModel::useConnectedWalletForScan,
      onScanNow = viewModel::scanWalletLpPositions,
      onImportOne = viewModel::importDiscoveredPosition,
      onImportAll = viewModel::importAllDiscoveredPositions
    )
  }

  if (uiState.showNoWalletDialog) {
    NoWalletFoundDialog(
      onDismiss = viewModel::dismissNoWalletDialog,
      onOpenExternalUrl = openExternalUrl
    )
  }
}

@Composable
private fun InRangeTabContent(
  uiState: InRangeUiState,
  viewModel: InRangeViewModel,
  onRequestNotifications: () -> Unit,
  onOpenExternalUrl: (String) -> Unit
) {
  when (uiState.selectedTab) {
    InRangeTab.HOME -> HomeHeartbeatScreen(
      uiState = uiState,
      onExploreDiscover = { viewModel.selectTab(InRangeTab.DISCOVER) },
      onOpenPoolLab = { pool -> viewModel.openRangeLab(pool) },
      onOpenPositionLab = { pos -> viewModel.openPositionInRangeLab(pos) },
      onOpenRebalance = { pos ->
        viewModel.openRebalanceSheet(
          poolAddress = pos.entity.poolAddress,
          pairName = pos.entity.pairName,
          dexId = pos.entity.dexId,
          baseMint = pos.entity.baseMint,
          quoteMint = pos.entity.quoteMint,
          baseSymbol = pos.entity.baseSymbol,
          quoteSymbol = pos.entity.quoteSymbol,
          baseDecimals = pos.entity.baseDecimals,
          quoteDecimals = pos.entity.quoteDecimals
        )
      },
      onOpenExternalUrl = onOpenExternalUrl,
      onCheckNow = viewModel::runLiveAlertCheckNow,
      onRefreshPools = { viewModel.refreshDiscoverPools(forceRefresh = true) },
      onOpenWalletScan = viewModel::openWalletLpScanner,
      onSyncOnChainPositions = viewModel::syncImportedOnChainPositions,
      onDeletePosition = viewModel::deletePosition
    )

    InRangeTab.DISCOVER -> DiscoverScreen(
      uiState = uiState,
      onSelectDex = viewModel::selectDexFilter,
      onSelectScreenerPreset = viewModel::selectScreenerPreset,
      onSelectSort = viewModel::selectSort,
      onResetScreenerSort = viewModel::resetScreenerSortToDefault,
      onToggleWalletFilter = viewModel::toggleWalletOnlyFilter,
      onSearchChange = viewModel::updateSearchQuery,
      onRefresh = { viewModel.refreshDiscoverPools(forceRefresh = true) },
      onLoadMore = viewModel::loadMoreDiscoverPools,
      onOpenPoolLab = { pool -> viewModel.openRangeLab(pool) }
    )

    InRangeTab.ALERTS -> AlertsVaultScreen(
      uiState = uiState,
      onRequestNotificationPermission = onRequestNotifications,
      onCheckNow = viewModel::runLiveAlertCheckNow,
      onSendTestAlert = viewModel::sendTestPushAlert,
      onTogglePositionAlert = viewModel::togglePositionAlerts,
      onDeletePosition = viewModel::deletePosition,
      onOpenGuard = { pos -> viewModel.openPositionInRangeLab(pos) },
      onOpenDiscover = { viewModel.selectTab(InRangeTab.DISCOVER) },
      onOpenWalletScan = viewModel::openWalletLpScanner,
      onOpenRebalanceForAlert = { alert ->
        val parts = alert.pairName.split("/").map { it.trim().split(Regex("\\s+")).firstOrNull().orEmpty() }
        viewModel.openRebalanceSheet(
          poolAddress = alert.poolAddress,
          pairName = alert.pairName,
          dexId = alert.dexId,
          baseMint = alert.baseMint,
          quoteMint = alert.quoteMint,
          baseSymbol = parts.getOrNull(0).orEmpty().ifBlank { "TOKEN" },
          quoteSymbol = parts.getOrNull(1).orEmpty().ifBlank { "SOL" }
        )
      },
      onClearAlertHistory = viewModel::clearAlertHistory,
      onQuickSolUsdcSwap = {
        viewModel.openRebalanceSheet(
          poolAddress = "",
          pairName = "SOL / USDC",
          dexId = "meteora",
          baseMint = JupiterSwapClient.USDC_MINT,
          quoteMint = JupiterSwapClient.SOL_MINT,
          baseSymbol = "USDC",
          quoteSymbol = "SOL",
          baseDecimals = 6,
          quoteDecimals = 9
        )
      }
    )
  }
}

@Composable
private fun InRangeBottomBar(
  selectedTab: InRangeTab,
  unreadAlerts: Int,
  onSelectTab: (InRangeTab) -> Unit
) {
  Column(modifier = Modifier.background(MatteBlack)) {
    HorizontalDivider(color = HairlineSubtle)
    NavigationBar(
      containerColor = MatteBlack,
      contentColor = BoneWhite,
      tonalElevation = 0.dp
    ) {
      InRangeTab.entries.forEach { tab ->
        val selected = tab == selectedTab
        val label = when (tab) {
          InRangeTab.HOME -> stringResource(R.string.nav_home)
          InRangeTab.DISCOVER -> stringResource(R.string.nav_discover)
          InRangeTab.ALERTS -> stringResource(R.string.nav_alerts)
        }
        val icon = when (tab) {
          InRangeTab.HOME -> if (selected) Icons.AutoMirrored.Filled.ShowChart else Icons.AutoMirrored.Outlined.ShowChart
          InRangeTab.DISCOVER -> if (selected) Icons.Filled.Explore else Icons.Outlined.Explore
          InRangeTab.ALERTS -> if (selected) Icons.Filled.Notifications else Icons.Outlined.Notifications
        }
        NavigationBarItem(
          selected = selected,
          onClick = { onSelectTab(tab) },
          modifier = Modifier.testTag("nav_tab_${tab.route}"),
          icon = {
            if (tab == InRangeTab.ALERTS && unreadAlerts > 0) {
              BadgedBox(
                badge = {
                  Badge(containerColor = SignalRed, contentColor = BoneWhite) {
                    Text(if (unreadAlerts > 9) "9+" else unreadAlerts.toString())
                  }
                }
              ) {
                Icon(imageVector = icon, contentDescription = label)
              }
            } else {
              Icon(imageVector = icon, contentDescription = label)
            }
          },
          label = {
            Text(
              text = label,
              style = MaterialTheme.typography.labelSmall,
              fontWeight = if (selected) androidx.compose.ui.text.font.FontWeight.SemiBold else androidx.compose.ui.text.font.FontWeight.Medium
            )
          },
          colors = NavigationBarItemDefaults.colors(
            selectedIconColor = BoneWhite,
            selectedTextColor = BoneWhite,
            unselectedIconColor = ZincMuted,
            unselectedTextColor = ZincMuted,
            indicatorColor = GraphiteElevated.copy(alpha = 0.85f)
          )
        )
      }
    }
  }
}

@Composable
private fun InRangeNavigationRail(
  selectedTab: InRangeTab,
  unreadAlerts: Int,
  onSelectTab: (InRangeTab) -> Unit
) {
  NavigationRail(
    containerColor = MatteBlack,
    contentColor = BoneWhite,
    modifier = Modifier.statusBarsPadding()
  ) {
    Spacer(Modifier.height(16.dp))
    InRangeTab.entries.forEach { tab ->
      val selected = tab == selectedTab
      val label = when (tab) {
        InRangeTab.HOME -> stringResource(R.string.nav_home)
        InRangeTab.DISCOVER -> stringResource(R.string.nav_discover)
        InRangeTab.ALERTS -> stringResource(R.string.nav_alerts)
      }
      val icon = when (tab) {
        InRangeTab.HOME -> if (selected) Icons.AutoMirrored.Filled.ShowChart else Icons.AutoMirrored.Outlined.ShowChart
        InRangeTab.DISCOVER -> if (selected) Icons.Filled.Explore else Icons.Outlined.Explore
        InRangeTab.ALERTS -> if (selected) Icons.Filled.Notifications else Icons.Outlined.Notifications
      }
      NavigationRailItem(
        selected = selected,
        onClick = { onSelectTab(tab) },
        modifier = Modifier.testTag("rail_tab_${tab.route}"),
        icon = {
          if (tab == InRangeTab.ALERTS && unreadAlerts > 0) {
            BadgedBox(
              badge = {
                Badge(containerColor = SignalRed, contentColor = BoneWhite) {
                  Text(if (unreadAlerts > 9) "9+" else unreadAlerts.toString())
                }
              }
            ) {
              Icon(imageVector = icon, contentDescription = label)
            }
          } else {
            Icon(imageVector = icon, contentDescription = label)
          }
        },
        label = { Text(label, style = MaterialTheme.typography.labelSmall) },
        colors = NavigationRailItemDefaults.colors(
          selectedIconColor = BoneWhite,
          selectedTextColor = BoneWhite,
          unselectedIconColor = ZincMuted,
          unselectedTextColor = ZincMuted,
          indicatorColor = GraphiteElevated
        )
      )
    }
  }
}
