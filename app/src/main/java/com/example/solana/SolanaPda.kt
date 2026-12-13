package com.example.solana

import java.math.BigInteger
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import kotlin.math.pow

/**
 * Pure-Kotlin Solana Program Derived Address (PDA) derivation and binary account decoding.
 *
 * Implements exact Ed25519 curve decompression validation (`y^2 - x^2 = 1 + d*x^2*y^2 mod p`)
 * so `findProgramAddress` matches Solana's Rust `Pubkey::find_program_address` byte-for-byte.
 */
object SolanaPda {
  private val PDA_MARKER = "ProgramDerivedAddress".toByteArray(Charsets.UTF_8)

  // Ed25519 prime field p = 2^255 - 19
  private val P: BigInteger = BigInteger.ONE.shiftLeft(255).subtract(BigInteger.valueOf(19))
  // Twisted Edwards parameter d = -121665 * 121666^-1 mod p
  private val D: BigInteger = BigInteger.valueOf(-121665)
    .multiply(BigInteger.valueOf(121666).modInverse(P))
    .mod(P)
  // Exponent (p + 3) / 8 for square root check since p ≡ 5 (mod 8)
  private val EXP_P_PLUS_3_DIV_8: BigInteger = P.add(BigInteger.valueOf(3)).shiftRight(3)
  // sqrt(-1) = 2^((p - 1) / 4) mod p
  private val SQRT_MINUS_ONE: BigInteger = BigInteger.valueOf(2)
    .modPow(P.subtract(BigInteger.ONE).shiftRight(2), P)

  /**
   * Derives a canonical Solana PDA (32-byte address + bump) from [seeds] and [programIdBase58].
   */
  fun findProgramAddress(seeds: List<ByteArray>, programIdBase58: String): Pair<String, Int>? {
    val programBytes = runCatching { Base58.decode(programIdBase58) }.getOrNull() ?: return null
    if (programBytes.size != 32) return null

    val digest = MessageDigest.getInstance("SHA-256")
    for (bump in 255 downTo 0) {
      digest.reset()
      for (seed in seeds) {
        digest.update(seed)
      }
      digest.update(bump.toByte())
      digest.update(programBytes)
      digest.update(PDA_MARKER)
      val candidate = digest.digest()
      if (!isOnEd25519Curve(candidate)) {
        return Base58.encode(candidate) to bump
      }
    }
    return null
  }

  /**
   * Returns true iff the 32-byte compressed point decompresses to a valid Ed25519 curve point
   * (matching curve25519-dalek `CompressedEdwardsY::decompress`).
   */
  internal fun isOnEd25519Curve(bytes: ByteArray): Boolean {
    if (bytes.size != 32) return false
    val signBit = (bytes[31].toInt() and 0x80) != 0

    // Decode little-endian unsigned 255-bit y coordinate (clear bit 7 of byte 31)
    val be = ByteArray(32)
    for (i in 0 until 32) {
      be[31 - i] = bytes[i]
    }
    be[0] = (be[0].toInt() and 0x7F).toByte()
    val y = BigInteger(1, be)
    if (y >= P) return false

    val y2 = y.multiply(y).mod(P)
    val u = y2.subtract(BigInteger.ONE).mod(P)
    val v = D.multiply(y2).add(BigInteger.ONE).mod(P)
    if (v == BigInteger.ZERO) return false

    val x2 = u.multiply(v.modInverse(P)).mod(P)
    if (x2 == BigInteger.ZERO) {
      // curve25519-dalek rejects (x = 0, sign = 1) as non-canonical
      return !signBit
    }

    var x = x2.modPow(EXP_P_PLUS_3_DIV_8, P)
    val xSq = x.multiply(x).mod(P)
    if (xSq != x2) {
      val negX2 = P.subtract(x2).mod(P)
      if (xSq != negX2) {
        return false
      }
      x = x.multiply(SQRT_MINUS_ONE).mod(P)
      if (x.multiply(x).mod(P) != x2) {
        return false
      }
    }
    return true
  }

  fun readPubkeyBase58(data: ByteArray, offset: Int): String {
    require(offset >= 0 && offset + 32 <= data.size) { "Out of bounds pubkey read at $offset" }
    return Base58.encode(data.copyOfRange(offset, offset + 32))
  }

  fun readInt32Le(data: ByteArray, offset: Int): Int {
    require(offset >= 0 && offset + 4 <= data.size) { "Out of bounds i32 read at $offset" }
    return ByteBuffer.wrap(data, offset, 4).order(ByteOrder.LITTLE_ENDIAN).int
  }

  fun readUInt128Le(data: ByteArray, offset: Int): BigInteger {
    require(offset >= 0 && offset + 16 <= data.size) { "Out of bounds u128 read at $offset" }
    val be = ByteArray(16)
    for (i in 0 until 16) {
      be[15 - i] = data[offset + i]
    }
    return BigInteger(1, be)
  }

  /**
   * Converts a CLMM tick index into human-readable price of tokenA in terms of tokenB:
   * `price = 1.0001^tick * 10^(decimalsA - decimalsB)`.
   */
  fun tickToHumanPrice(tick: Int, decimalsA: Int, decimalsB: Int): Double {
    val raw = 1.0001.pow(tick.toDouble())
    val decimalShift = 10.0.pow((decimalsA - decimalsB).toDouble())
    return raw * decimalShift
  }
}
