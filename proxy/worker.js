/**
 * InRange CoinGecko Analyst Backend Proxy (Cloudflare Worker)
 *
 * Keeps your COINGECKO_PRO_API_KEY strictly server-side so zero API secrets
 * ever ship inside your distributed Android APK.
 *
 * Deploy:
 *   cd proxy
 *   npx wrangler secret put COINGECKO_PRO_API_KEY
 *   npx wrangler deploy
 */

const COINGECKO_PRO_BASE = "https://pro-api.coingecko.com/api/v3";

const ALLOWED_PATH_PATTERNS = [
  /^\/onchain\/networks\/solana\/dexes$/,
  /^\/onchain\/networks\/solana\/dexes\/[a-z0-9_-]+\/pools$/,
  /^\/onchain\/networks\/solana\/pools$/,
  /^\/onchain\/networks\/solana\/trending_pools$/,
  /^\/onchain\/networks\/solana\/new_pools$/,
  /^\/onchain\/networks\/solana\/pools\/[A-Za-z0-9]+$/,
  /^\/onchain\/networks\/solana\/pools\/[A-Za-z0-9]+\/info$/,
  /^\/onchain\/networks\/solana\/pools\/multi\/[A-Za-z0-9,]+$/,
  /^\/onchain\/networks\/solana\/pools\/[A-Za-z0-9]+\/ohlcv\/(day|hour|minute)$/,
  /^\/onchain\/networks\/solana\/tokens\/[A-Za-z0-9]+\/(holders_chart|top_holders|top_traders|info)$/,
  /^\/onchain\/simple\/networks\/solana\/token_price\/[A-Za-z0-9,]+$/,
  /^\/onchain\/search\/pools$/,
  /^\/ping$/
];

function cacheTtlForPath(path) {
  if (path.includes("/dexes") && !path.includes("/pools")) return 3600;
  if (path.includes("/holders_chart") || path.includes("/top_holders")) return 180;
  if (path.includes("/ohlcv/")) return 60;
  return 20;
}

export default {
  async fetch(request, env, ctx) {
    if (request.method === "OPTIONS") {
      return new Response(null, {
        status: 204,
        headers: {
          "Access-Control-Allow-Origin": "*",
          "Access-Control-Allow-Methods": "GET, OPTIONS",
          "Access-Control-Allow-Headers": "Content-Type"
        }
      });
    }

    if (request.method !== "GET") {
      return Response.json({ error: "Method not allowed" }, { status: 405 });
    }

    const url = new URL(request.url);
    const normalizedPath = url.pathname.replace(/^\/api\/v3/, "");

    if (normalizedPath === "/health") {
      return Response.json({
        ok: true,
        service: "inrange-coingecko-proxy",
        hasKey: Boolean(env.COINGECKO_PRO_API_KEY)
      });
    }

    const allowed = ALLOWED_PATH_PATTERNS.some((re) => re.test(normalizedPath));
    if (!allowed) {
      return Response.json(
        { error: "Endpoint not allowlisted by InRange proxy", path: normalizedPath },
        { status: 403 }
      );
    }

    if (!env.COINGECKO_PRO_API_KEY) {
      return Response.json(
        { error: "Server missing COINGECKO_PRO_API_KEY secret" },
        { status: 500 }
      );
    }

    const upstreamUrl = `${COINGECKO_PRO_BASE}${normalizedPath}${url.search}`;
    const cacheKey = new Request(upstreamUrl, { method: "GET" });
    const cache = caches.default;
    const cached = await cache.match(cacheKey);
    if (cached) {
      return cached;
    }

    const upstreamRes = await fetch(upstreamUrl, {
      method: "GET",
      headers: {
        "Accept": "application/json",
        "x-cg-pro-api-key": env.COINGECKO_PRO_API_KEY
      }
    });

    const ttl = cacheTtlForPath(normalizedPath);
    const body = await upstreamRes.text();
    const response = new Response(body, {
      status: upstreamRes.status,
      headers: {
        "Content-Type": "application/json; charset=utf-8",
        "Cache-Control": upstreamRes.ok ? `public, max-age=${ttl}` : "no-store",
        "Access-Control-Allow-Origin": "*",
        "X-InRange-Proxy": "cloudflare-worker"
      }
    });

    if (upstreamRes.ok) {
      ctx.waitUntil(cache.put(cacheKey, response.clone()));
    }

    return response;
  }
};
