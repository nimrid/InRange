package com.example.solana

import java.math.BigInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SolanaPdaTest {

  @Test
  fun `findProgramAddress matches canonical Solana mainnet ATA PDA`() {
    val owner = Base58.decode("9WzDXwBbmkg8ZTbNMqUxvQRAyrZzDsGYdLVL9zYtAWWM")
    val tokenProgram = Base58.decode("TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA")
    val usdcMint = Base58.decode("EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v")
    val ataProgram = "ATokenGPvbdGVxr1b2hvZbsiqW5xWH25efTNsLJA8knL"

    val result = SolanaPda.findProgramAddress(
      seeds = listOf(owner, tokenProgram, usdcMint),
      programIdBase58 = ataProgram
    )

    assertNotNull(result)
    assertEquals("FGETo8T8wMcN2wCjav8VK6eh3dLk63evNDPxzLSJra8B", result!!.first)
    assertEquals(254, result.second)
    assertFalse("Derived PDA must be off the Ed25519 curve", SolanaPda.isOnEd25519Curve(Base58.decode(result.first)))
  }

  @Test
  fun `isOnEd25519Curve recognizes valid Solana keypair mints`() {
    assertTrue(SolanaPda.isOnEd25519Curve(Base58.decode("So11111111111111111111111111111111111111112")))
    assertTrue(SolanaPda.isOnEd25519Curve(Base58.decode("EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v")))
  }

  @Test
  fun `binary decoders and tickToHumanPrice handle signed ticks and u128 accurately`() {
    val buf = ByteArray(20)
    // i32 LE for -19500
    val tick = -19500
    buf[0] = (tick and 0xFF).toByte()
    buf[1] = ((tick ushr 8) and 0xFF).toByte()
    buf[2] = ((tick ushr 16) and 0xFF).toByte()
    buf[3] = ((tick ushr 24) and 0xFF).toByte()
    // u128 LE for 1_000_000_000_000L
    val liq = 1_000_000_000_000L
    for (i in 0 until 8) {
      buf[4 + i] = ((liq ushr (8 * i)) and 0xFFL).toByte()
    }

    assertEquals(-19500, SolanaPda.readInt32Le(buf, 0))
    assertEquals(BigInteger.valueOf(1_000_000_000_000L), SolanaPda.readUInt128Le(buf, 4))

    // SOL (9 dec) / USDC (6 dec) at tick -19500 -> ~142.3 USDC per SOL
    val price = SolanaPda.tickToHumanPrice(tick = -19500, decimalsA = 9, decimalsB = 6)
    assertEquals(142.28, price, 0.5)
  }
}
