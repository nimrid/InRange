package com.example.solana

enum class SolanaCluster(
  val displayName: String,
  val shortLabel: String,
  val defaultRpcUrl: String,
  val explorerClusterParam: String?
) {
  DEVNET(
    displayName = "Solana Devnet",
    shortLabel = "Devnet",
    defaultRpcUrl = "https://api.devnet.solana.com",
    explorerClusterParam = "devnet"
  ),
  TESTNET(
    displayName = "Solana Testnet",
    shortLabel = "Testnet",
    defaultRpcUrl = "https://api.testnet.solana.com",
    explorerClusterParam = "testnet"
  ),
  MAINNET(
    displayName = "Mainnet Beta",
    shortLabel = "Mainnet",
    defaultRpcUrl = "https://api.mainnet-beta.solana.com",
    explorerClusterParam = null
  );

  fun explorerTxUrl(signature: String): String {
    val base = "https://explorer.solana.com/tx/$signature"
    return if (explorerClusterParam != null) "$base?cluster=$explorerClusterParam" else base
  }

  companion object {
    fun fromName(name: String?): SolanaCluster =
      entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: MAINNET
  }
}

data class SplTokenHolding(
  val tokenAccountAddress: String,
  val mintAddress: String,
  val uiAmountString: String,
  val rawAmount: String,
  val decimals: Int,
  val symbolHint: String
)
