# InRange CoinGecko Backend Proxy

Deploys a zero-dependency Cloudflare Worker that holds your `COINGECKO_PRO_API_KEY` server-side so no API key is ever bundled inside your distributed Android APK.

## Deploy in 2 Commands

```bash
cd proxy
npx wrangler secret put COINGECKO_PRO_API_KEY
npx wrangler deploy
```

Then open **InRange -> Preferences** and paste your deployed Worker URL (e.g. `https://inrange-coingecko-proxy.<your-subdomain>.workers.dev`).
