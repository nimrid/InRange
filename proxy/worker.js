/**
 * InRange Managed Backend Proxy (Cloudflare Worker)
 *
 * Keeps COINGECKO_PRO_API_KEY (and optional private SOLANA_RPC_URL) strictly server-side
 * so zero API keys ever ship inside your distributed Android APK.
 *
 * Supports:
 *   1. GET  /api/v3/onchain/...  -> CoinGecko Pro On-Chain REST API (cached + allowlisted)
 *   2. GET  /ws (Upgrade: websocket) -> CoinGecko Pro WebSocket Stream (wss://stream.coingecko.com/v1)
 *   3. POST /solana-rpc          -> Solana Mainnet JSON-RPC (read-only allowlist)
 *   4. GET  /health              -> Service & secret configuration status
 *
 * Deploy:
 *   cd proxy
 *   npx wrangler secret put COINGECKO_PRO_API_KEY
 *   npx wrangler secret put SOLANA_RPC_URL   # optional (defaults to Solana public Mainnet RPC)
 *   npx wrangler deploy
 */

const COINGECKO_PRO_BASE = "https://pro-api.coingecko.com/api/v3";
const COINGECKO_WS_UPSTREAM = "https://stream.coingecko.com/v1";
const DEFAULT_SOLANA_MAINNET_RPC = "https://api.mainnet-beta.solana.com";

const ALLOWED_PATH_PATTERNS = [
  /^\/onchain\/networks\/solana\/dexes$/,
  /^\/onchain\/networks\/solana\/dexes\/[a-z0-9_-]+\/pools$/,
  /^\/onchain\/networks\/solana\/pools$/,
  /^\/onchain\/networks\/solana\/trending_pools$/,
  /^\/onchain\/networks\/solana\/new_pools$/,
  /^\/onchain\/pools\/megafilter$/,
  /^\/onchain\/networks\/solana\/pools\/[A-Za-z0-9]+$/,
  /^\/onchain\/networks\/solana\/pools\/[A-Za-z0-9]+\/info$/,
  /^\/onchain\/networks\/solana\/pools\/[A-Za-z0-9]+\/trades$/,
  /^\/onchain\/networks\/solana\/pools\/[A-Za-z0-9]+\/liquidity_events$/,
  /^\/onchain\/networks\/solana\/pools\/multi\/[A-Za-z0-9,]+$/,
  /^\/onchain\/networks\/solana\/pools\/[A-Za-z0-9]+\/ohlcv\/(day|hour|minute)$/,
  /^\/onchain\/networks\/solana\/tokens\/[A-Za-z0-9]+\/pools$/,
  /^\/onchain\/networks\/solana\/tokens\/[A-Za-z0-9]+\/(holders_chart|top_holders|top_traders|info)$/,
  /^\/onchain\/simple\/networks\/solana\/token_price\/[A-Za-z0-9,]+$/,
  /^\/onchain\/search\/pools$/,
  /^\/ping$/
];

const ALLOWED_SOLANA_RPC_METHODS = new Set([
  "getBalance",
  "getTokenAccountsByOwner",
  "getTokenSupply",
  "getSignatureStatuses",
  "getMultipleAccounts"
]);

function cacheTtlForPath(path) {
  if (path.includes("/dexes") && !path.includes("/pools")) return 3600;
  if (path.includes("/holders_chart") || path.includes("/top_holders")) return 180;
  if (path.includes("/ohlcv/")) return 60;
  if (path.includes("/trades") || path.includes("/liquidity_events")) return 12;
  return 20;
}

async function handleWebSocketProxy(request, env) {
  const upgradeHeader = request.headers.get("Upgrade");
  if (!upgradeHeader || upgradeHeader.toLowerCase() !== "websocket") {
    return Response.json({ error: "Expected Upgrade: websocket" }, { status: 426 });
  }
  if (!env.COINGECKO_PRO_API_KEY) {
    return Response.json({ error: "Server missing COINGECKO_PRO_API_KEY secret" }, { status: 500 });
  }

  const upstreamHeaders = new Headers();
  upstreamHeaders.set("Upgrade", "websocket");
  upstreamHeaders.set("x-cg-pro-api-key", env.COINGECKO_PRO_API_KEY);
  const subprotocol = request.headers.get("Sec-WebSocket-Protocol");
  if (subprotocol) {
    upstreamHeaders.set("Sec-WebSocket-Protocol", subprotocol);
  }

  const backendResponse = await fetch(COINGECKO_WS_UPSTREAM, {
    method: "GET",
    headers: upstreamHeaders
  });

  if (!backendResponse.webSocket) {
    return Response.json(
      { error: "Upstream WebSocket handshake rejected" },
      { status: backendResponse.status || 502 }
    );
  }

  const pair = new WebSocketPair();
  const client = pair[0];
  const server = pair[1];
  const backendSocket = backendResponse.webSocket;

  server.accept();
  backendSocket.accept();

  server.addEventListener("message", (event) => {
    try {
      backendSocket.send(event.data);
    } catch (_) {
      // Ignore closed upstream socket errors
    }
  });

  backendSocket.addEventListener("message", (event) => {
    try {
      server.send(event.data);
    } catch (_) {
      // Ignore closed client socket errors
    }
  });

  server.addEventListener("close", (event) => {
    try {
      backendSocket.close(event.code || 1000, event.reason || "");
    } catch (_) {}
  });

  backendSocket.addEventListener("close", (event) => {
    try {
      server.close(event.code || 1000, event.reason || "");
    } catch (_) {}
  });

  server.addEventListener("error", () => {
    try {
      backendSocket.close(1011, "Client error");
    } catch (_) {}
  });

  backendSocket.addEventListener("error", () => {
    try {
      server.close(1011, "Upstream error");
    } catch (_) {}
  });

  return new Response(null, {
    status: 101,
    webSocket: client,
    headers: subprotocol ? { "Sec-WebSocket-Protocol": subprotocol } : {}
  });
}

async function handleSolanaRpcProxy(request, env) {
  const rawBody = await request.text();
  if (!rawBody || rawBody.length > 65536) {
    return Response.json({ error: "Invalid RPC payload size" }, { status: 400 });
  }

  let parsed;
  try {
    parsed = JSON.parse(rawBody);
  } catch (_) {
    return Response.json({ error: "Malformed JSON-RPC request" }, { status: 400 });
  }

  if (!parsed || typeof parsed.method !== "string" || !ALLOWED_SOLANA_RPC_METHODS.has(parsed.method)) {
    return Response.json({ error: "RPC method not allowlisted" }, { status: 403 });
  }

  const rpcEndpoint = (env.SOLANA_RPC_URL && env.SOLANA_RPC_URL.trim()) || DEFAULT_SOLANA_MAINNET_RPC;
  const upstreamRes = await fetch(rpcEndpoint, {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      "Accept": "application/json"
    },
    body: JSON.stringify({
      jsonrpc: "2.0",
      id: parsed.id ?? 1,
      method: parsed.method,
      params: Array.isArray(parsed.params) ? parsed.params : []
    })
  });

  const body = await upstreamRes.text();
  return new Response(body, {
    status: upstreamRes.status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": "no-store",
      "Access-Control-Allow-Origin": "*",
      "X-InRange-Proxy": "cloudflare-worker"
    }
  });
}

export default {
  async fetch(request, env, ctx) {
    if (request.method === "OPTIONS") {
      return new Response(null, {
        status: 204,
        headers: {
          "Access-Control-Allow-Origin": "*",
          "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
          "Access-Control-Allow-Headers": "Content-Type"
        }
      });
    }

    const url = new URL(request.url);
    const normalizedPath = url.pathname.replace(/^\/api\/v3/, "");

    if (normalizedPath === "/health" && request.method === "GET") {
      return Response.json({
        ok: true,
        service: "inrange-coingecko-proxy",
        hasKey: Boolean(env.COINGECKO_PRO_API_KEY),
        hasCustomSolanaRpc: Boolean(env.SOLANA_RPC_URL),
        websocketProxy: true
      });
    }

    if (normalizedPath === "/ws" && request.method === "GET") {
      return handleWebSocketProxy(request, env);
    }

    if (normalizedPath === "/solana-rpc" && request.method === "POST") {
      return handleSolanaRpcProxy(request, env);
    }

    if (request.method !== "GET") {
      return Response.json({ error: "Method not allowed" }, { status: 405 });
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
