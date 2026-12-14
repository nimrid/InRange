# InRange Managed Backend Proxy (Cloudflare Worker)

Deploys a zero-dependency Cloudflare Worker that keeps `COINGECKO_PRO_API_KEY` (and optional private `SOLANA_RPC_URL`) strictly server-side so **zero API keys** ever ship inside your distributed Android APK.

## Endpoints Served
- `GET /api/v3/onchain/...` — Allowlisted & edge-cached CoinGecko Pro On-Chain REST API
- `GET /ws` — WebSocket proxy to `wss://stream.coingecko.com/v1` (injects `x-cg-pro-api-key` server-side)
- `POST /solana-rpc` — Read-only Solana Mainnet JSON-RPC proxy (uses `SOLANA_RPC_URL` secret if configured, else public Mainnet RPC)
- `GET /health` — Health & configuration check

## Deploy / Update

```bash
cd proxy
npx wrangler login
npx wrangler secret put COINGECKO_PRO_API_KEY
# Optional: store your private Helius/QuickNode Mainnet RPC URL server-side too
npx wrangler secret put SOLANA_RPC_URL
npx wrangler deploy
```

The Android app is pre-configured to use `https://inrange-coingecko-proxy.aoki91460.workers.dev` automatically — end users do not need to enter any URL or key.
