package com.example.data.jupiter

import android.util.Base64
import com.example.solana.Base58
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

data class JupiterQuote(
  val inputMint: String,
  val outputMint: String,
  val inAmountAtomic: String,
  val outAmountAtomic: String,
  val priceImpactPct: Double,
  val slippageBps: Int,
  val routeLabels: List<String>,
  val rawQuoteJson: String
)

/**
 * Real Jupiter Swap API v1 client (`lite-api.jup.ag/swap/v1`) for one-tap LP rebalancing
 * via Mobile Wallet Adapter `signAndSendTransactions`.
 */
class JupiterSwapClient(
  private val httpClient: OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(15, TimeUnit.SECONDS)
    .readTimeout(20, TimeUnit.SECONDS)
    .build()
) {
  companion object {
    private const val LITE_BASE = "https://lite-api.jup.ag/swap/v1"
    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    const val SOL_MINT = "So11111111111111111111111111111111111111112"
    const val USDC_MINT = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v"

    internal fun friendlyHttpError(httpCode: Int, rawBody: String, isSwapBuild: Boolean): String {
      val parsedText = runCatching {
        val parsedJson = JSONObject(rawBody)
        "${parsedJson.optString("errorCode", "")} ${parsedJson.optString("error", "")}"
      }.getOrNull().orEmpty()
      val lower = (if (parsedText.isNotBlank()) parsedText else rawBody).lowercase()

      return when {
        httpCode == 429 -> "Jupiter is busy right now — wait a few seconds and retry."
        httpCode >= 500 -> "Jupiter swap service is temporarily unavailable — try again shortly."
        "no_route" in lower || "could not find any route" in lower ->
          "No Jupiter swap route found for this pair and amount."
        "not_tradable" in lower || "not tradable" in lower ->
          "One of these tokens isn't tradable on Jupiter right now."
        "too_small" in lower || "dust" in lower || "zero" in lower ->
          "Swap amount is too small to route — try a slightly larger amount."
        "slippage" in lower ->
          "Price moved faster than your slippage limit — raise slippage or refresh quote."
        "insufficient" in lower ->
          "Wallet balance is too low to cover this swap and SOL network fees."
        isSwapBuild -> "Could not build the Jupiter swap transaction — refresh the quote and retry."
        else -> "Unable to get a Jupiter quote right now — try a different amount or retry."
      }
    }

    internal fun friendlyNetworkError(e: Exception, fallback: String): String = when (e) {
      is UnknownHostException -> "No internet connection — check your network and retry."
      is SocketTimeoutException -> "Jupiter timed out — tap Get Quote to retry."
      is IOException -> e.message?.takeIf { it.isNotBlank() && !it.contains("{") } ?: fallback
      else -> fallback
    }
  }

  suspend fun getQuote(
    inputMint: String,
    outputMint: String,
    amountAtomic: Long,
    slippageBps: Int = 50
  ): Result<JupiterQuote> = withContext(Dispatchers.IO) {
    val cleanIn = inputMint.trim()
    val cleanOut = outputMint.trim()
    if (!Base58.isValidSolanaPublicKey(cleanIn) || !Base58.isValidSolanaPublicKey(cleanOut)) {
      return@withContext Result.failure(IllegalArgumentException("Invalid token mint address for swap quote."))
    }
    if (cleanIn == cleanOut) {
      return@withContext Result.failure(IllegalArgumentException("Choose two different tokens to swap."))
    }
    if (amountAtomic <= 0L) {
      return@withContext Result.failure(IllegalArgumentException("Enter a swap amount greater than 0."))
    }
    val safeSlippage = slippageBps.coerceIn(1, 5_000)

    try {
      val url = "$LITE_BASE/quote".toHttpUrl().newBuilder()
        .addQueryParameter("inputMint", cleanIn)
        .addQueryParameter("outputMint", cleanOut)
        .addQueryParameter("amount", amountAtomic.toString())
        .addQueryParameter("slippageBps", safeSlippage.toString())
        .build()

      val req = Request.Builder()
        .url(url)
        .header("Accept", "application/json")
        .build()

      httpClient.newCall(req).execute().use { resp ->
        val body = resp.body?.string().orEmpty()
        if (!resp.isSuccessful) {
          return@withContext Result.failure(
            IOException(friendlyHttpError(resp.code, body, isSwapBuild = false))
          )
        }
        val json = JSONObject(body)
        val outAmount = json.optString("outAmount", "0")
        if (outAmount == "0" || outAmount.isBlank()) {
          return@withContext Result.failure(
            IOException("No Jupiter swap route found for this pair and amount.")
          )
        }
        val routePlan = json.optJSONArray("routePlan")
        val labels = buildList {
          if (routePlan != null) {
            for (i in 0 until routePlan.length()) {
              val label = routePlan.optJSONObject(i)
                ?.optJSONObject("swapInfo")
                ?.optString("label")
                .orEmpty()
              if (label.isNotBlank()) add(label)
            }
          }
        }
        Result.success(
          JupiterQuote(
            inputMint = json.optString("inputMint", cleanIn),
            outputMint = json.optString("outputMint", cleanOut),
            inAmountAtomic = json.optString("inAmount", amountAtomic.toString()),
            outAmountAtomic = outAmount,
            priceImpactPct = json.optString("priceImpactPct").toDoubleOrNull()?.takeIf { it.isFinite() } ?: 0.0,
            slippageBps = json.optInt("slippageBps", safeSlippage),
            routeLabels = labels.distinct(),
            rawQuoteJson = body
          )
        )
      }
    } catch (e: Exception) {
      Result.failure(IOException(friendlyNetworkError(e, "Unable to fetch a live Jupiter quote."), e))
    }
  }

  suspend fun buildSwapTransactionBytes(
    quote: JupiterQuote,
    userPublicKeyBase58: String
  ): Result<ByteArray> = withContext(Dispatchers.IO) {
    val cleanUser = userPublicKeyBase58.trim()
    if (!Base58.isValidSolanaPublicKey(cleanUser)) {
      return@withContext Result.failure(IllegalArgumentException("Invalid Solana wallet address."))
    }
    try {
      val payload = JSONObject().apply {
        put("quoteResponse", JSONObject(quote.rawQuoteJson))
        put("userPublicKey", cleanUser)
        put("wrapAndUnwrapSol", true)
        put("dynamicComputeUnitLimit", true)
        put("prioritizationFeeLamports", "auto")
      }
      val req = Request.Builder()
        .url("$LITE_BASE/swap")
        .post(payload.toString().toRequestBody(JSON_MEDIA))
        .header("Accept", "application/json")
        .build()

      httpClient.newCall(req).execute().use { resp ->
        val body = resp.body?.string().orEmpty()
        if (!resp.isSuccessful) {
          return@withContext Result.failure(
            IOException(friendlyHttpError(resp.code, body, isSwapBuild = true))
          )
        }
        val json = JSONObject(body)
        val b64 = json.optString("swapTransaction")
        if (b64.isBlank()) {
          return@withContext Result.failure(
            IOException("Jupiter returned an empty transaction — refresh the quote and retry.")
          )
        }
        val txBytes = Base64.decode(b64, Base64.DEFAULT)
        Result.success(txBytes)
      }
    } catch (e: Exception) {
      Result.failure(IOException(friendlyNetworkError(e, "Could not build the Jupiter swap transaction."), e))
    }
  }
}
