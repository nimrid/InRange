package com.example.solana

import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * Live Solana JSON-RPC 2.0 client backed by OkHttp.
 */
class SolanaRpcClient(
  private val httpClient: OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(15, TimeUnit.SECONDS)
    .readTimeout(20, TimeUnit.SECONDS)
    .writeTimeout(15, TimeUnit.SECONDS)
    .build()
) {
  companion object {
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    private const val SPL_TOKEN_PROGRAM_ID = "TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA"
    private const val TOKEN_2022_PROGRAM_ID = "TokenzQdBNbLqP5VEhdkAS6EPFLC1PHnBqCXEpPxuEb"

    internal fun friendlyRpcHttpError(code: Int): String = when (code) {
      401, 403 -> "Solana RPC rejected the request — check your RPC endpoint credentials."
      429 -> "Solana RPC rate limit reached — wait a moment and try again."
      in 500..599 -> "Solana RPC node is temporarily unavailable — try again shortly."
      else -> "Solana RPC request failed (HTTP $code)."
    }

    internal fun friendlyRpcException(e: Exception): String = when (e) {
      is UnknownHostException -> "Could not reach Solana RPC — check your internet connection."
      is SocketTimeoutException -> "Solana RPC timed out — try again in a moment."
      is IOException -> e.message?.takeIf { it.isNotBlank() && !it.contains("{") }
        ?: "Solana RPC request failed."
      else -> "Unable to query Solana RPC right now."
    }

    private val KNOWN_MINT_SYMBOLS = mapOf(
      "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v" to "USDC",
      "Es9vMFrzaCERmJfrF4H2FYD4KCoNkY11McCe8BenwNYB" to "USDT",
      "So11111111111111111111111111111111111111112" to "wSOL",
      "4zMMC9srt5Ri5X14GAgXhaHii3GnPAEERYPJgZJDncDU" to "USDC (Dev)",
      "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263" to "BONK",
      "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN" to "JUP",
      "mSoLzYCxHdYgdzU16g5QSh3i5K3z3KZK7ytfqcJm7So" to "mSOL",
      "7dHbWXmci3dT8UFYWYZweBLXgycu7Y3iL6trKn1Y7ARj" to "stSOL",
      "3NZ9JMVBmGAqocybic2c7LQCJScmgsAZ6vQqTDzcqmJh" to "WBTC",
      "EKpQGSJtjMFqKZ9KQanSqYXRcF8fBopzLHYxdM65zcjm" to "WIF"
    )
  }

  @Volatile
  private var proxyRpcUnavailable: Boolean = false

  private suspend fun rpcCall(
    rpcUrl: String,
    method: String,
    params: JSONArray = JSONArray()
  ): Result<JSONObject> = withContext(Dispatchers.IO) {
    val isManagedProxyRpc = rpcUrl.trim().trimEnd('/').endsWith("/solana-rpc")
    val targetUrl = if (isManagedProxyRpc && proxyRpcUnavailable) {
      SolanaCluster.MAINNET.defaultRpcUrl
    } else {
      rpcUrl.trim()
    }
    val primary = executeSingleRpc(targetUrl, method, params)
    if (isManagedProxyRpc && !proxyRpcUnavailable && primary.isFailure) {
      val msg = primary.exceptionOrNull()?.message.orEmpty()
      if (msg.contains("PROXY_RPC_UNAVAILABLE")) {
        proxyRpcUnavailable = true
        return@withContext executeSingleRpc(SolanaCluster.MAINNET.defaultRpcUrl, method, params)
      }
    }
    primary
  }

  private fun executeSingleRpc(
    rpcUrl: String,
    method: String,
    params: JSONArray
  ): Result<JSONObject> {
    val parsedUrl = rpcUrl.trim().toHttpUrlOrNull()
    if (parsedUrl == null || (parsedUrl.scheme != "https" && parsedUrl.scheme != "http")) {
      return Result.failure(IOException("Invalid Solana RPC URL configured."))
    }
    val isManagedProxyRpc = rpcUrl.trim().trimEnd('/').endsWith("/solana-rpc")
    return try {
      val payload = JSONObject().apply {
        put("jsonrpc", "2.0")
        put("id", 1)
        put("method", method)
        put("params", params)
      }
      val request = Request.Builder()
        .url(parsedUrl)
        .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
        .header("Accept", "application/json")
        .build()

      httpClient.newCall(request).execute().use { response ->
        val bodyStr = response.body?.string().orEmpty()
        if (!response.isSuccessful) {
          if (isManagedProxyRpc && response.code in listOf(403, 404, 405)) {
            return Result.failure(IOException("PROXY_RPC_UNAVAILABLE"))
          }
          return Result.failure(IOException(friendlyRpcHttpError(response.code)))
        }
        val json = JSONObject(bodyStr)
        if (json.has("error") && !json.isNull("error")) {
          val errObj = json.optJSONObject("error")
          val code = errObj?.optInt("code", 0) ?: 0
          val rawMsg = errObj?.optString("message").orEmpty()
          val friendly = when {
            code == 429 || rawMsg.contains("too many requests", ignoreCase = true) ->
              "Solana RPC rate limit reached — wait a moment and try again."
            rawMsg.contains("invalid param", ignoreCase = true) ->
              "Invalid Solana address or account parameter."
            else -> "Solana RPC node could not complete the request."
          }
          return Result.failure(IOException(friendly))
        }
        Result.success(json)
      }
    } catch (e: Exception) {
      Result.failure(IOException(friendlyRpcException(e), e))
    }
  }

  suspend fun getBalance(address: String, rpcUrl: String): Result<Long> {
    val params = JSONArray().apply {
      put(address)
      put(JSONObject().put("commitment", "confirmed"))
    }
    return rpcCall(rpcUrl, "getBalance", params).mapCatching { json ->
      json.getJSONObject("result").getLong("value")
    }
  }

  suspend fun getTokenAccountsByOwner(
    address: String,
    rpcUrl: String
  ): Result<List<SplTokenHolding>> = coroutineScope {
    val splDef = async { fetchAccountsForProgram(address, rpcUrl, SPL_TOKEN_PROGRAM_ID) }
    val t22Def = async { fetchAccountsForProgram(address, rpcUrl, TOKEN_2022_PROGRAM_ID) }
    val splRes = splDef.await()
    val t22Res = t22Def.await()
    if (splRes.isFailure && t22Res.isFailure) {
      return@coroutineScope Result.failure(
        splRes.exceptionOrNull() ?: t22Res.exceptionOrNull() ?: IOException("Token accounts query failed")
      )
    }
    val combined = LinkedHashMap<String, SplTokenHolding>()
    (splRes.getOrDefault(emptyList()) + t22Res.getOrDefault(emptyList())).forEach { h ->
      combined.putIfAbsent(h.tokenAccountAddress, h)
    }
    Result.success(combined.values.toList())
  }

  private suspend fun fetchAccountsForProgram(
    address: String,
    rpcUrl: String,
    programId: String
  ): Result<List<SplTokenHolding>> {
    val params = JSONArray().apply {
      put(address)
      put(JSONObject().put("programId", programId))
      put(
        JSONObject()
          .put("encoding", "jsonParsed")
          .put("commitment", "confirmed")
      )
    }
    return rpcCall(rpcUrl, "getTokenAccountsByOwner", params).mapCatching { json ->
      val valueArray = json.getJSONObject("result").optJSONArray("value") ?: JSONArray()
      buildList {
        for (i in 0 until valueArray.length()) {
          val entry = valueArray.getJSONObject(i)
          val pubkey = entry.optString("pubkey", "")
          val parsedInfo = entry
            .optJSONObject("account")
            ?.optJSONObject("data")
            ?.optJSONObject("parsed")
            ?.optJSONObject("info") ?: continue

          val mint = parsedInfo.optString("mint", "")
          val tokenAmount = parsedInfo.optJSONObject("tokenAmount") ?: continue
          val uiAmountStr = tokenAmount.optString("uiAmountString", "0")
          val rawAmount = tokenAmount.optString("amount", "0")
          val decimals = tokenAmount.optInt("decimals", 0)
          if (rawAmount == "0") continue

          add(
            SplTokenHolding(
              tokenAccountAddress = pubkey,
              mintAddress = mint,
              uiAmountString = uiAmountStr,
              rawAmount = rawAmount,
              decimals = decimals,
              symbolHint = KNOWN_MINT_SYMBOLS[mint] ?: "SPL"
            )
          )
        }
      }
    }
  }

  suspend fun getTokenMintDecimals(mintAddress: String, rpcUrl: String): Int? {
    val params = JSONArray().apply { put(mintAddress) }
    return rpcCall(rpcUrl, "getTokenSupply", params).getOrNull()
      ?.optJSONObject("result")
      ?.optJSONObject("value")
      ?.optInt("decimals", -1)
      ?.takeIf { it in 0..18 }
  }

  suspend fun getSignatureStatus(signature: String, rpcUrl: String): Result<String?> {
    val params = JSONArray().apply {
      put(JSONArray().put(signature))
      put(JSONObject().put("searchTransactionHistory", true))
    }
    return rpcCall(rpcUrl, "getSignatureStatuses", params).mapCatching { json ->
      val valueArr = json.getJSONObject("result").optJSONArray("value")
      val statusObj = valueArr?.optJSONObject(0)
      if (statusObj == null) {
        null
      } else if (!statusObj.isNull("err")) {
        "failed"
      } else {
        statusObj.optString("confirmationStatus", "processed")
      }
    }
  }

  /**
   * Batch-fetches raw base64 account data + owner for up to N accounts (chunked by 90 per RPC call).
   * Lightweight alternative to `getProgramAccounts` that works reliably on public Solana RPC.
   */
  suspend fun getMultipleAccounts(
    addresses: List<String>,
    rpcUrl: String
  ): Result<Map<String, RawSolanaAccount>> {
    val distinct = addresses.filter { it.isNotBlank() }.distinct()
    if (distinct.isEmpty()) return Result.success(emptyMap())

    val out = LinkedHashMap<String, RawSolanaAccount>()
    var lastError: Throwable? = null

    for (chunk in distinct.chunked(90)) {
      val params = JSONArray().apply {
        put(JSONArray().apply { chunk.forEach { put(it) } })
        put(
          JSONObject()
            .put("encoding", "base64")
            .put("commitment", "confirmed")
        )
      }
      val callRes = rpcCall(rpcUrl, "getMultipleAccounts", params)
      callRes.fold(
        onSuccess = { json ->
          val values = json.optJSONObject("result")?.optJSONArray("value") ?: return@fold
          for (i in 0 until minOf(values.length(), chunk.size)) {
            if (values.isNull(i)) continue
            val accObj = values.optJSONObject(i) ?: continue
            val owner = accObj.optString("owner", "")
            val dataArr = accObj.optJSONArray("data")
            val b64 = dataArr?.optString(0, "").orEmpty()
            if (owner.isBlank() || b64.isBlank()) continue
            val bytes = runCatching {
              android.util.Base64.decode(b64, android.util.Base64.DEFAULT)
            }.getOrNull() ?: continue
            out[chunk[i]] = RawSolanaAccount(
              address = chunk[i],
              owner = owner,
              data = bytes
            )
          }
        },
        onFailure = { err -> lastError = err }
      )
    }

    return if (out.isEmpty() && lastError != null) {
      Result.failure(lastError)
    } else {
      Result.success(out)
    }
  }
}

data class RawSolanaAccount(
  val address: String,
  val owner: String,
  val data: ByteArray
)

