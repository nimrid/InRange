package com.example.wallet

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.solana.SolanaCluster
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.inRangeDataStore: DataStore<Preferences> by preferencesDataStore(
  name = "inrange_prefs"
)

enum class ConnectionMode {
  DISCONNECTED,
  MWA_CONNECTED
}

data class PersistedWalletSession(
  val publicKeyBase58: String? = null,
  val accountLabel: String? = null,
  val authToken: String? = null,
  val walletUriBase: String? = null,
  val connectionMode: ConnectionMode = ConnectionMode.DISCONNECTED,
  val cluster: SolanaCluster = SolanaCluster.MAINNET,
  val proxyBaseUrl: String = "",
  val pollIntervalMinutes: Int = 15,
  val defaultDepositUsd: Double = 1000.0
) {
  val effectiveRpcUrl: String
    get() {
      if (cluster == SolanaCluster.MAINNET) {
        val secretRpc = runCatching { com.example.BuildConfig.solana_rpc_url.trim() }
          .getOrDefault("")
          .takeIf { it.startsWith("http://") || it.startsWith("https://") }
        if (secretRpc != null) return secretRpc
      }
      return cluster.defaultRpcUrl
    }
}

class WalletSessionStore(private val context: Context) {
  private object Keys {
    val PUBLIC_KEY = stringPreferencesKey("public_key_base58")
    val ACCOUNT_LABEL = stringPreferencesKey("account_label")
    val AUTH_TOKEN = stringPreferencesKey("mwa_auth_token")
    val WALLET_URI_BASE = stringPreferencesKey("mwa_wallet_uri_base")
    val CONNECTION_MODE = stringPreferencesKey("connection_mode")
    val CLUSTER = stringPreferencesKey("solana_cluster")
    val PROXY_BASE_URL = stringPreferencesKey("coingecko_proxy_base_url")
    val POLL_INTERVAL_MIN = intPreferencesKey("alert_poll_interval_minutes")
    val DEFAULT_DEPOSIT_USD = doublePreferencesKey("default_deposit_usd")
  }

  val sessionFlow: Flow<PersistedWalletSession> = context.inRangeDataStore.data.map { prefs ->
    val modeName = prefs[Keys.CONNECTION_MODE]
    val mode = ConnectionMode.entries.firstOrNull { it.name == modeName }
      ?: ConnectionMode.DISCONNECTED

    PersistedWalletSession(
      publicKeyBase58 = prefs[Keys.PUBLIC_KEY],
      accountLabel = prefs[Keys.ACCOUNT_LABEL],
      authToken = prefs[Keys.AUTH_TOKEN],
      walletUriBase = prefs[Keys.WALLET_URI_BASE],
      connectionMode = mode,
      cluster = prefs[Keys.CLUSTER]?.let { SolanaCluster.fromName(it) } ?: SolanaCluster.MAINNET,
      proxyBaseUrl = prefs[Keys.PROXY_BASE_URL].orEmpty(),
      pollIntervalMinutes = (prefs[Keys.POLL_INTERVAL_MIN] ?: 15).coerceIn(15, 120),
      defaultDepositUsd = (prefs[Keys.DEFAULT_DEPOSIT_USD] ?: 1000.0).coerceAtLeast(100.0)
    )
  }

  suspend fun getSessionOnce(): PersistedWalletSession = sessionFlow.first()

  suspend fun saveMwaConnection(
    publicKeyBase58: String,
    accountLabel: String?,
    authToken: String?,
    walletUriBase: String?
  ) {
    context.inRangeDataStore.edit { prefs ->
      prefs[Keys.PUBLIC_KEY] = publicKeyBase58
      if (accountLabel != null) prefs[Keys.ACCOUNT_LABEL] = accountLabel else prefs.remove(Keys.ACCOUNT_LABEL)
      if (authToken != null) prefs[Keys.AUTH_TOKEN] = authToken else prefs.remove(Keys.AUTH_TOKEN)
      if (walletUriBase != null) prefs[Keys.WALLET_URI_BASE] = walletUriBase else prefs.remove(Keys.WALLET_URI_BASE)
      prefs[Keys.CONNECTION_MODE] = ConnectionMode.MWA_CONNECTED.name
    }
  }

  suspend fun clearConnection() {
    context.inRangeDataStore.edit { prefs ->
      prefs.remove(Keys.PUBLIC_KEY)
      prefs.remove(Keys.ACCOUNT_LABEL)
      prefs.remove(Keys.AUTH_TOKEN)
      prefs.remove(Keys.WALLET_URI_BASE)
      prefs[Keys.CONNECTION_MODE] = ConnectionMode.DISCONNECTED.name
    }
  }

  suspend fun setCluster(cluster: SolanaCluster) {
    context.inRangeDataStore.edit { prefs ->
      val previous = prefs[Keys.CLUSTER]
      prefs[Keys.CLUSTER] = cluster.name
      if (previous != cluster.name) {
        // MWA auth tokens are cluster-scoped; clear stale token so the wallet re-authorizes cleanly.
        prefs.remove(Keys.AUTH_TOKEN)
      }
    }
  }

  suspend fun setProxyBaseUrl(url: String) {
    context.inRangeDataStore.edit { prefs ->
      val cleaned = url.trim().trimEnd('/')
      if (cleaned.isEmpty()) prefs.remove(Keys.PROXY_BASE_URL) else prefs[Keys.PROXY_BASE_URL] = cleaned
    }
  }

  suspend fun setPollIntervalMinutes(minutes: Int) {
    context.inRangeDataStore.edit { prefs ->
      prefs[Keys.POLL_INTERVAL_MIN] = minutes.coerceIn(15, 120)
    }
  }

  suspend fun setDefaultDepositUsd(depositUsd: Double) {
    context.inRangeDataStore.edit { prefs ->
      prefs[Keys.DEFAULT_DEPOSIT_USD] = depositUsd.coerceIn(100.0, 1_000_000.0)
    }
  }
}
