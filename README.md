# InRange

**InRange** is a native Android companion app (Kotlin + Jetpack Compose, Material 3) for Solana liquidity providers (LPs). It helps LPs discover healthy pools across 9 Solana DEXs, size concentrated ranges with historical backtests, import and sync live on-chain positions, receive background range/IL/TVL alerts, and rebalance token balances via Jupiter + Mobile Wallet Adapter (MWA 2.0).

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
