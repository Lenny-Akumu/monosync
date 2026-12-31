package ua.monosync.core

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** A PIN or a password for the lock; only a salted hash of it is kept. */
object Pass {
    const val MIN = 4
    const val MAX_PIN = 8
    const val MAX_WORD = 64
    private const val ROUNDS = 120_000

    fun fits(secret: String, pin: Boolean) =
        if (pin) secret.length in MIN..MAX_PIN && secret.all { it in '0'..'9' } else secret.length in MIN..MAX_WORD && secret.isNotBlank()

    fun make(secret: String, pin: Boolean): String {
        require(fits(secret, pin))
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        return listOf(if (pin) "pin${secret.length}" else "word", ROUNDS, text(salt), text(hash(secret, salt, ROUNDS))).joinToString(":")
    }

    fun isPin(stored: String) = stored.startsWith("pin")

    /** How many digits to wait for. */
    fun size(stored: String) = stored.substringBefore(':').removePrefix("pin").toIntOrNull() ?: MAX_WORD

    fun check(stored: String, secret: String): Boolean {
        if (secret.isEmpty()) return false
        val (_, rounds, salt, hash) = stored.split(":").takeIf { it.size == 4 } ?: return false
        return runCatching { MessageDigest.isEqual(bytes(hash), hash(secret, bytes(salt), rounds.toInt())) }.getOrDefault(false)
    }

    /** After five misses each next one costs more time, up to 15 minutes. */
    fun pause(misses: Int): Long = if (misses < 5) 0 else minOf(30_000L shl minOf(misses - 5, 5), 900_000L)

    private fun hash(secret: String, salt: ByteArray, rounds: Int): ByteArray {
        val spec = PBEKeySpec(secret.toCharArray(), salt, rounds, 256)
        return try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded } finally { spec.clearPassword() }
    }

    private fun text(b: ByteArray) = Base64.getEncoder().encodeToString(b)
    private fun bytes(s: String) = Base64.getDecoder().decode(s)
}
