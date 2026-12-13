package com.example.solana

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Pure-Kotlin Solana Base58 codec and lamport conversion helpers.
 */
object Base58 {
  private const val ALPHABET = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz"
  private val INDEXES = IntArray(128) { -1 }.apply {
    for (i in ALPHABET.indices) {
      this[ALPHABET[i].code] = i
    }
  }

  fun encode(input: ByteArray): String {
    if (input.isEmpty()) return ""
    var zeros = 0
    while (zeros < input.size && input[zeros].toInt() == 0) {
      zeros++
    }
    val copy = input.copyOf()
    val encoded = CharArray(copy.size * 2)
    var outputStart = encoded.size
    var inputStart = zeros
    while (inputStart < copy.size) {
      val mod = divmod(copy, inputStart, 256, 58)
      encoded[--outputStart] = ALPHABET[mod]
      if (copy[inputStart].toInt() == 0) {
        inputStart++
      }
    }
    while (outputStart < encoded.size && encoded[outputStart] == ALPHABET[0]) {
      outputStart++
    }
    while (--zeros >= 0) {
      encoded[--outputStart] = ALPHABET[0]
    }
    return String(encoded, outputStart, encoded.size - outputStart)
  }

  fun decode(input: String): ByteArray {
    if (input.isEmpty()) return ByteArray(0)
    val input58 = ByteArray(input.length)
    for (i in input.indices) {
      val c = input[i].code
      val digit = if (c < 128) INDEXES[c] else -1
      require(digit >= 0) { "Invalid Base58 character '${input[i]}' at position $i" }
      input58[i] = digit.toByte()
    }
    var zeros = 0
    while (zeros < input58.size && input58[zeros].toInt() == 0) {
      zeros++
    }
    val decoded = ByteArray(input.length)
    var outputStart = decoded.size
    var inputStart = zeros
    while (inputStart < input58.size) {
      val mod = divmod(input58, inputStart, 58, 256)
      decoded[--outputStart] = mod.toByte()
      if (input58[inputStart].toInt() == 0) {
        inputStart++
      }
    }
    while (outputStart < decoded.size && decoded[outputStart].toInt() == 0) {
      outputStart++
    }
    return decoded.copyOfRange(outputStart - zeros, decoded.size)
  }

  private fun divmod(number: ByteArray, firstDigit: Int, base: Int, divisor: Int): Int {
    var remainder = 0
    for (i in firstDigit until number.size) {
      val digit = number[i].toInt() and 0xFF
      val temp = remainder * base + digit
      number[i] = (temp / divisor).toByte()
      remainder = temp % divisor
    }
    return remainder
  }

  fun isValidSolanaPublicKey(address: String): Boolean {
    val trimmed = address.trim()
    if (trimmed.length !in 32..44) return false
    return try {
      decode(trimmed).size == 32
    } catch (_: IllegalArgumentException) {
      false
    }
  }

  fun shortenAddress(address: String, prefix: Int = 5, suffix: Int = 5): String {
    if (address.length <= prefix + suffix + 3) return address
    return "${address.take(prefix)}...${address.takeLast(suffix)}"
  }

  fun bytesToHex(bytes: ByteArray): String =
    bytes.joinToString(separator = "") { byte -> "%02x".format(byte) }
}

object SolanaUnits {
  const val LAMPORTS_PER_SOL = 1_000_000_000L
  const val ESTIMATED_BASE_FEE_LAMPORTS = 5_000L

  fun lamportsToSolString(lamports: Long, maxDecimals: Int = 4): String {
    val sol = BigDecimal(lamports)
      .divide(BigDecimal(LAMPORTS_PER_SOL), maxDecimals, RoundingMode.DOWN)
      .stripTrailingZeros()
    val plain = sol.toPlainString()
    return if (plain.contains('.')) {
      val parts = plain.split('.')
      if (parts[1].length < 2) "${parts[0]}.${parts[1].padEnd(2, '0')}" else plain
    } else {
      "$plain.00"
    }
  }

  fun solStringToLamports(input: String): Long? {
    val cleaned = input.trim().replace(",", "")
    if (cleaned.isEmpty()) return null
    return try {
      val bd = BigDecimal(cleaned)
      if (bd <= BigDecimal.ZERO) return null
      bd.multiply(BigDecimal(LAMPORTS_PER_SOL))
        .setScale(0, RoundingMode.DOWN)
        .longValueExact()
    } catch (_: Exception) {
      null
    }
  }
}
