package com.example.wallet

import android.net.Uri
import androidx.core.net.toUri
import com.example.solana.Base58
import com.example.solana.SolanaCluster
import com.solana.mobilewalletadapter.clientlib.ActivityResultSender
import com.solana.mobilewalletadapter.clientlib.Blockchain
import com.solana.mobilewalletadapter.clientlib.ConnectionIdentity
import com.solana.mobilewalletadapter.clientlib.MobileWalletAdapter
import com.solana.mobilewalletadapter.clientlib.Solana
import com.solana.mobilewalletadapter.clientlib.TransactionResult
import com.solana.mobilewalletadapter.common.signin.SignInWithSolana

sealed interface MwaResult<out T> {
  data class Success<T>(val data: T) : MwaResult<T>
  data class NoWalletFound(val message: String) : MwaResult<Nothing>
  data class Failure(val message: String, val cause: Throwable? = null) : MwaResult<Nothing>
}

data class MwaAuthAccount(
  val publicKeyBase58: String,
  val accountLabel: String?,
  val authToken: String,
  val walletUriBase: String?,
  val signedInViaSiws: Boolean = false
)

data class MwaSignedTransaction(
  val signatureBase58: String,
  val account: MwaAuthAccount
)

/**
 * Mobile Wallet Adapter 2.0 client for InRange supporting Connect, SIWS, Disconnect,
 * and Jupiter VersionedTransaction swap execution.
 */
class MwaWalletManager {
  companion object {
    private const val DAPP_DOMAIN = "inrange.solana.mobile"
    private val IDENTITY_URI: Uri = "https://$DAPP_DOMAIN".toUri()
    private val ICON_URI: Uri = "favicon.ico".toUri()
    private const val IDENTITY_NAME = "InRange"
  }

  private val walletAdapter: MobileWalletAdapter = MobileWalletAdapter(
    connectionIdentity = ConnectionIdentity(
      identityUri = IDENTITY_URI,
      iconUri = ICON_URI,
      identityName = IDENTITY_NAME
    )
  )

  private fun SolanaCluster.toMwaBlockchain(): Blockchain = when (this) {
    SolanaCluster.DEVNET -> Solana.Devnet
    SolanaCluster.TESTNET -> Solana.Testnet
    SolanaCluster.MAINNET -> Solana.Mainnet
  }

  private fun prepareAdapter(cluster: SolanaCluster, cachedAuthToken: String?) {
    walletAdapter.blockchain = cluster.toMwaBlockchain()
    walletAdapter.authToken = cachedAuthToken
  }

  private fun friendlyMwaError(e: Throwable, fallback: String): String {
    val raw = listOfNotNull(e.message, e.cause?.message).joinToString(" ").trim()
    val lower = raw.lowercase()
    return when {
      "cancel" in lower || "reject" in lower || "declined" in lower || "-4001" in lower || "user" in lower && "denied" in lower ->
        "Request was canceled in your Solana wallet."
      "timeout" in lower || "timed out" in lower ->
        "Wallet session timed out — open your wallet and try again."
      "authorization" in lower && ("invalid" in lower || "expired" in lower) ->
        "Wallet session expired — tap Connect to re-authorize."
      "simulation" in lower || "insufficient" in lower ->
        "Transaction simulation failed — check your token balance and SOL for network fees."
      raw.isNotBlank() && !raw.contains("{") && !raw.contains("Exception") && raw.length <= 120 ->
        raw
      else -> fallback
    }
  }

  suspend fun connect(
    sender: ActivityResultSender,
    cluster: SolanaCluster,
    cachedAuthToken: String? = null
  ): MwaResult<MwaAuthAccount> {
    prepareAdapter(cluster, cachedAuthToken)
    return when (val result = walletAdapter.connect(sender)) {
      is TransactionResult.Success -> {
        val auth = result.authResult
        val primary = auth.accounts.firstOrNull()
          ?: return MwaResult.Failure("Wallet returned no authorized Solana accounts.")
        MwaResult.Success(
          MwaAuthAccount(
            publicKeyBase58 = Base58.encode(primary.publicKey),
            accountLabel = primary.accountLabel,
            authToken = auth.authToken,
            walletUriBase = auth.walletUriBase?.toString()
          )
        )
      }

      is TransactionResult.NoWalletFound -> MwaResult.NoWalletFound(result.message)
      is TransactionResult.Failure -> MwaResult.Failure(
        message = friendlyMwaError(result.e, "Could not connect to your Solana wallet."),
        cause = result.e
      )
    }
  }

  suspend fun signInWithSolana(
    sender: ActivityResultSender,
    cluster: SolanaCluster
  ): MwaResult<MwaAuthAccount> {
    prepareAdapter(cluster, null)
    val payload = SignInWithSolana.Payload(
      DAPP_DOMAIN,
      "Sign in to InRange to track LP ranges and execute Jupiter rebalances."
    )
    return when (val result = walletAdapter.transact(sender, signInPayload = payload) { it }) {
      is TransactionResult.Success -> {
        val auth = result.authResult
        val primary = auth.accounts.firstOrNull()
          ?: return MwaResult.Failure("Wallet returned no accounts during Sign In With Solana.")
        MwaResult.Success(
          MwaAuthAccount(
            publicKeyBase58 = Base58.encode(primary.publicKey),
            accountLabel = primary.accountLabel,
            authToken = auth.authToken,
            walletUriBase = auth.walletUriBase?.toString(),
            signedInViaSiws = true
          )
        )
      }

      is TransactionResult.NoWalletFound -> MwaResult.NoWalletFound(result.message)
      is TransactionResult.Failure -> MwaResult.Failure(
        message = friendlyMwaError(result.e, "Sign In With Solana could not be completed."),
        cause = result.e
      )
    }
  }

  suspend fun disconnect(
    sender: ActivityResultSender,
    cluster: SolanaCluster,
    cachedAuthToken: String?
  ): MwaResult<Unit> {
    prepareAdapter(cluster, cachedAuthToken)
    return when (val result = walletAdapter.disconnect(sender)) {
      is TransactionResult.Success -> MwaResult.Success(Unit)
      is TransactionResult.NoWalletFound -> MwaResult.NoWalletFound(result.message)
      is TransactionResult.Failure -> MwaResult.Failure(
        message = friendlyMwaError(result.e, "Wallet disconnect did not complete."),
        cause = result.e
      )
    }
  }

  suspend fun signAndSendTransaction(
    sender: ActivityResultSender,
    cluster: SolanaCluster,
    cachedAuthToken: String?,
    buildSerializedTx: suspend (authorizedPubkeyBase58: String) -> ByteArray
  ): MwaResult<MwaSignedTransaction> {
    prepareAdapter(cluster, cachedAuthToken)
    return when (
      val result = walletAdapter.transact(sender) { authResult ->
        val primary = authResult.accounts.firstOrNull()
          ?: throw IllegalStateException("No authorized Solana account found.")
        val pubkeyBase58 = Base58.encode(primary.publicKey)
        val rawTxBytes = buildSerializedTx(pubkeyBase58)
        val sendResult = signAndSendTransactions(arrayOf(rawTxBytes))
        val sigBytes = sendResult.signatures.firstOrNull()
          ?: throw IllegalStateException("Wallet did not return a transaction signature.")
        Base58.encode(sigBytes)
      }
    ) {
      is TransactionResult.Success -> {
        val auth = result.authResult
        val primary = auth.accounts.firstOrNull()
          ?: return MwaResult.Failure("Wallet returned no authorized account after signing.")
        MwaResult.Success(
          MwaSignedTransaction(
            signatureBase58 = result.payload,
            account = MwaAuthAccount(
              publicKeyBase58 = Base58.encode(primary.publicKey),
              accountLabel = primary.accountLabel,
              authToken = auth.authToken,
              walletUriBase = auth.walletUriBase?.toString()
            )
          )
        )
      }

      is TransactionResult.NoWalletFound -> MwaResult.NoWalletFound(result.message)
      is TransactionResult.Failure -> MwaResult.Failure(
        message = friendlyMwaError(result.e, "Swap could not be signed in your wallet."),
        cause = result.e
      )
    }
  }
}
