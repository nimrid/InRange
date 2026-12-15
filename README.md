# InRange

**InRange** is a native Android companion app (Kotlin + Jetpack Compose, Material 3) for Solana liquidity providers (LPs). It helps LPs discover healthy pools across 9 Solana DEXs, size concentrated ranges with historical backtests, import and sync live on-chain positions, receive background range/IL/TVL alerts, and rebalance token balances via Jupiter + Mobile Wallet Adapter (MWA 2.0).

---

## Screenshots

<table>
  <tr>
    <td align="center">
      <img src="public/assets/aistudio/screenshot_1_f7261a88.png" alt="Discover Pools across 9 Solana DEXs" width="200" /><br />
      <sub><b>Discover Pools</b></sub>
    </td>
    <td align="center">
      <img src="public/assets/aistudio/screenshot_2_cc77ec1c.png" alt="Range Lab interactive chart and range bounds" width="200" /><br />
      <sub><b>Range Lab &amp; Chart</b></sub>
    </td>
    <td align="center">
      <img src="public/assets/aistudio/screenshot_3_27b019a2.png" alt="Deposit Split, Pool Verdict, and Live Market Flow" width="200" /><br />
      <sub><b>Deposit Split &amp; Live Flow</b></sub>
    </td>
    <td align="center">
      <img src="public/assets/aistudio/screenshot_1_ade6009e.png" alt="Background Range Alerts and MWA Wallet" width="200" /><br />
      <sub><b>Alerts &amp; Wallet</b></sub>
    </td>
  </tr>
</table>

---

## Key Features

- **Home Heartbeat (Active Ranges & Watchlist)**
  - Separates real **Active Ranges** (counted in portfolio totals) from bookmarked **Watchlist** pools (excluded from portfolio totals).
  - Tracks live price position inside `[min, max]` bounds, real on-chain **Unclaimed Fees** (where reported by Meteora/on-chain accounts), Fee-vs-IL estimates, and one-tap **Sync** to refresh imported wallet positions and flag closed positions (`Closed on DEX`).
- **Read-Only Wallet LP Scanner**
  - Paste any Solana address or use a connected MWA wallet to discover open concentrated LP positions across **Meteora DLMM**, **Meteora DAMM v2**, **Raydium CLMM**, and **Orca Whirlpools**.
- **Discover Across 9 Solana DEXs**
  - Live pool discovery across Meteora DLMM, Meteora DAMM v2, Raydium CLMM, Raydium AMM, Orca Whirlpools, PancakeSwap, Byreal, Saros DLMM, and PumpSwap.
  - Screener tabs (**Top Pools**, **Safe Yield**, **Hot 1h**, **Fresh LPs**, and **My Wallet**), DEX filtering, custom sorting, and pool/mint/symbol search.
- **Interactive Range Lab**
  - Touch-scrubbable OHLCV chart with range overlay, intra-candle wick breach markers, and historical **Time-in-Range** backtesting (`15m`, `1h`, `1d`).
  - Supports ultra-tight stable/LST presets (`±0.2%`, `±0.5%`, `±1.5%`), **single-sided ranges** (`100% BASE` or `100% QUOTE`), and **tap-to-type exact Lower/Upper prices**.
  - Protocol-aware deposit split preview (DLMM Spot / Curve / Bid-Ask bin shapes, CLMM/DAMM v2 curves, and 50/50 full-range AMM).
  - Collapsible per-position **Alert Guards** (`Edge`, `IL`, `TVL`) and cross-venue **Compare Venues** table for the exact same token pair in the `Intel` tab.
- **Background Sentinel Alerts & Home Widget**
  - Periodic WorkManager sweeps (`15m` / `30m` / `60m`) monitor range exits, near-edge buffers, IL spikes, and TVL drops with push notifications that deep-link straight into Rebalance Swap.
  - Native 4×2 Android home screen widget (pin directly from **Preferences**) and Android Share-Sheet support for Solana mint/pool links from X or Telegram.
- **Jupiter Swaps via Mobile Wallet Adapter (MWA 2.0)**
  - Connects non-custodially to Phantom, Solflare, Jupiter Mobile, or Seeker Seed Vault.
  - Pre-fills exact **Ratio-Prep** or **Post-Exit Rebalance** swaps via Jupiter Swap API v1 (`lite-api.jup.ag/swap/v1`) and links straight to the native DEX pool to open, adjust, or close liquidity positions.

---

## How CoinGecko API is Used

CoinGecko Pro On-Chain API powers all live market, pool, and analytics data in InRange (routed through [`proxy/worker.js`](proxy/worker.js) so no API keys ever ship in the APK):

- **Multi-DEX Discovery & Screener:** Queries `/pools/megafilter`, `/networks/solana/dexes/{dex}/pools`, `/networks/solana/pools`, `/trending_pools`, `/new_pools`, `/search/pools`, and `/networks/solana/tokens/{mint}/pools` across 9 Solana DEXs (with `include=base_token,quote_token,dex` for token metadata and logos).
- **OHLCV Charts & Time-in-Range Backtesting:** Pulls `/networks/solana/pools/{address}/ohlcv/{timeframe}` (`15m`, `1h`, `1d`) to render Range Lab's scrubbable candlestick chart, intra-candle wick breach markers, and historical Time-in-Range percentages.
- **Live Market Flow & WebSocket Streaming:** Combines `/pools/{address}/trades` and `/pools/{address}/liquidity_events` with real-time CoinGecko Pro WebSocket channels (`G2` live trades, `G3` live candles, `G5` live pool stats) inside Range Lab.
- **Token & Pool Intel:** Fetches `/pools/{address}/info`, `/tokens/{address}/holders_chart`, `/tokens/{address}/top_holders`, and `/tokens/{address}/top_traders` for holder distribution, whale concentration, and venue comparison.
- **Batch Portfolio & Alert Sweeps:** Refreshes tracked LP positions in batches via `/networks/solana/pools/multi/{addresses}` to power Home Heartbeat, the 4×2 home widget, and periodic background alert checks.

---

## How Solana Mobile is Used

InRange is built natively for Android and Solana Seeker using Kotlin, Jetpack Compose, and the Solana Mobile stack:

- **Mobile Wallet Adapter 2.0 (MWA) & SIWS:** Connects non-custodially to **Seeker Seed Vault**, Phantom, Solflare, and Jupiter Mobile (`MwaWalletManager.kt`) for account authorization, Sign-In With Solana (SIWS), and on-device signing of Jupiter `VersionedTransaction` swaps.
- **On-Chain Solana RPC & Wallet LP Scanner:** Reads live SOL, SPL, and Token-2022 balances, discovers and syncs open LP positions across Meteora DLMM, Meteora DAMM v2, Raydium CLMM, and Orca Whirlpools (`WalletLpScanner.kt`), and tracks swap confirmation status on-chain.
- **Seeker / Mobile-Native UX:**
  - **Background Range Alerts:** Periodic `WorkManager` sweeps fire push notifications on range exits, near-edge warnings, IL spikes, and TVL drops — each deep-linking straight into Jupiter Swap.
  - **4×2 Home Screen Widget:** Glanceable live LP range widget (`InRangeWidgetProvider.kt`) with 1-tap pinning from **Preferences**.
  - **Android Share-Sheet (`ACTION_SEND`):** Share any Solana mint, pool address, or DEX link from X or Telegram directly into InRange to open Range Lab immediately.

---

## How Swap Works for Liquidity

InRange's **Swap** executes a **real on-chain spot token swap via Jupiter** — it does **not** directly deposit into or withdraw from a DEX liquidity pool contract. It serves two specific LP workflows:

1. **Pre-Deposit Ratio Prep:** When you pick a concentrated range in Range Lab (e.g., `62% SOL / 38% USDC`), InRange compares that target split against your connected wallet balances and pre-fills the exact Jupiter swap needed so you hold the right ratio before tapping **Open on DEX** to deposit.
2. **Post-Exit Rebalancing:** When a concentrated LP position goes out of range (converting 100% into one token), tapping **Swap** from the position card, alert notification, or widget lets you convert part of that balance back to the pair's other token so you're ready to re-open a fresh range on the DEX.

Actual LP position creation, fee claiming, and liquidity removal happen directly on the native DEX (Meteora, Raydium, Orca, etc.) via deep links from Range Lab and Home.

---

## Architecture & Security

- **Zero API Keys in the APK:** All CoinGecko Pro On-Chain REST/WebSocket feeds and read-only Solana Mainnet RPC calls route through the managed Cloudflare Worker proxy in [`proxy/`](proxy/README.md). No API keys or private RPC URLs are bundled into `BuildConfig` or the distributed APK.
- **Non-Custodial by Design:** Private keys never touch InRange. All transaction signing is delegated to the user's installed Solana wallet over MWA 2.0.
- **Local-First State:** Tracked positions, watchlist pools, and alert history persist locally in Room (`InRangeDatabase`, with explicit schema migrations), while preferences and wallet session metadata persist in Jetpack DataStore.

```text
├── app/
│   └── src/main/java/com/example/
│       ├── alerts/          # LpAlertEvaluator, WorkManager worker, notifications
│       ├── data/
│       │   ├── coingecko/   # REST & WebSocket market data clients
│       │   ├── jupiter/     # Jupiter Swap API v1 quote & tx builder
│       │   ├── local/       # Room database, DAO, migrations, repository
│       │   └── scanner/     # Read-only on-chain & Meteora wallet LP scanner
│       ├── domain/          # Models, DEX registry, LpMathEngine
│       ├── solana/          # Base58 & Solana JSON-RPC client
│       ├── ui/              # ViewModel, screens, Range Lab & modal sheets, theme
│       ├── wallet/          # MWA 2.0 manager & DataStore session store
│       └── widget/          # 4x2 Android AppWidgetProvider
├── proxy/                   # Cloudflare Worker keeping API keys server-side
│   ├── worker.js
│   ├── wrangler.toml
│   └── README.md
└── build.gradle.kts
```

---

## Getting Started

### Prerequisites
- Android Studio (Ladybug / Meerkat or newer) with JDK 17+
- Android SDK 36 (`minSdk = 24`, `targetSdk = 36`)
- Optional: [Wrangler CLI](https://developers.cloudflare.com/workers/wrangler/) if deploying your own Cloudflare Worker proxy

### Build & Test
```bash
# One-time setup on a fresh clone: restore the debug signing keystore
# (on macOS use: base64 -D -i debug.keystore.base64 -o debug.keystore)
base64 -d debug.keystore.base64 > debug.keystore

# Build debug APK
./gradlew :app:assembleDebug

# Run JVM unit tests (math engine, CoinGecko/Jupiter parsers, Base58, state logic)
./gradlew :app:testDebugUnitTest \
  --tests "com.example.data.coingecko.*" \
  --tests "com.example.domain.*" \
  --tests "com.example.solana.*" \
  --tests "com.example.ExampleUnitTest"
```

### Deploying Your Own Proxy (Optional)
The app is pre-configured to route market data through the managed Cloudflare Worker proxy. To deploy your own instance with your own secrets, see [`proxy/README.md`](proxy/README.md).
