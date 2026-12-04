package com.example.util

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

data class DerivedPasswordHash(
    val algorithm: String,
    val saltBase64: String,
    val hashBase64: String,
    val iterations: Int,
)

object PasswordHasher {
    const val ALGORITHM = "PBKDF2WithHmacSHA256"
    const val DEFAULT_ITERATIONS = 210_000
    private const val SALT_BYTES = 16
    private const val HASH_BITS = 256

    private val random = SecureRandom()

    fun hashPassword(password: CharArray, iterations: Int = DEFAULT_ITERATIONS): DerivedPasswordHash {
        val salt = ByteArray(SALT_BYTES)
        random.nextBytes(salt)
        val hash = derive(password, salt, iterations)
        return DerivedPasswordHash(
            algorithm = ALGORITHM,
            saltBase64 = Base64Codec.encode(salt),
            hashBase64 = Base64Codec.encode(hash),
            iterations = iterations,
        )
    }

    fun verifyPassword(password: CharArray, stored: DerivedPasswordHash): Boolean {
        if (stored.algorithm != ALGORITHM || stored.iterations <= 0) return false
        return try {
            val salt = Base64Codec.decode(stored.saltBase64)
            val expectedHash = Base64Codec.decode(stored.hashBase64)
            val candidateHash = derive(password, salt, stored.iterations)
            val matches = MessageDigest.isEqual(candidateHash, expectedHash)
            candidateHash.fill(0)
            matches
        } catch (_: Exception) {
            false
        }
    }

    private fun derive(password: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(password, salt, iterations, HASH_BITS)
        return try {
            SecretKeyFactory.getInstance(ALGORITHM).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}

/**
 * Pure-Kotlin RFC 4648 Base64 codec that works identically across Android API 24+ and JVM tests.
 */
object Base64Codec {
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
    private val DECODE_TABLE = IntArray(256) { -1 }.apply {
        ALPHABET.forEachIndexed { idx, c -> this[c.code] = idx }
    }

    fun encode(data: ByteArray): String {
        if (data.isEmpty()) return ""
        val sb = StringBuilder(((data.size + 2) / 3) * 4)
        var i = 0
        while (i < data.size) {
            val b0 = data[i].toInt() and 0xFF
            val hasB1 = i + 1 < data.size
            val hasB2 = i + 2 < data.size
            val b1 = if (hasB1) data[i + 1].toInt() and 0xFF else 0
            val b2 = if (hasB2) data[i + 2].toInt() and 0xFF else 0

            sb.append(ALPHABET[b0 ushr 2])
            sb.append(ALPHABET[((b0 and 0x03) shl 4) or (b1 ushr 4)])
            sb.append(if (hasB1) ALPHABET[((b1 and 0x0F) shl 2) or (b2 ushr 6)] else '=')
            sb.append(if (hasB2) ALPHABET[b2 and 0x3F] else '=')
            i += 3
        }
        return sb.toString()
    }

    fun decode(input: String): ByteArray {
        val clean = input.trim().filterNot { it == '\n' || it == '\r' || it == ' ' }
        if (clean.isEmpty()) return ByteArray(0)
        require(clean.length % 4 == 0) { "Invalid Base64 length" }
        val padding = when {
            clean.endsWith("==") -> 2
            clean.endsWith("=") -> 1
            else -> 0
        }
        val outLen = (clean.length / 4) * 3 - padding
        val out = ByteArray(outLen)
        var outIdx = 0
        var i = 0
        while (i < clean.length) {
            val c0 = decodeChar(clean[i])
            val c1 = decodeChar(clean[i + 1])
            val c2 = if (clean[i + 2] == '=') 0 else decodeChar(clean[i + 2])
            val c3 = if (clean[i + 3] == '=') 0 else decodeChar(clean[i + 3])

            val triple = (c0 shl 18) or (c1 shl 12) or (c2 shl 6) or c3
            out[outIdx++] = ((triple ushr 16) and 0xFF).toByte()
            if (clean[i + 2] != '=' && outIdx < outLen) {
                out[outIdx++] = ((triple ushr 8) and 0xFF).toByte()
            }
            if (clean[i + 3] != '=' && outIdx < outLen) {
                out[outIdx++] = (triple and 0xFF).toByte()
            }
            i += 4
        }
        return out
    }

    private fun decodeChar(c: Char): Int {
        val v = if (c.code < 256) DECODE_TABLE[c.code] else -1
        require(v >= 0) { "Invalid Base64 character" }
        return v
    }
}
