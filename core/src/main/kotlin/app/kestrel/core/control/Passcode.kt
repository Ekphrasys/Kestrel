package app.kestrel.core.control

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Code tenu par un proche (A5) : seule une empreinte salée est stockée (PBKDF2-HMAC-SHA256),
 * sous la forme `pbkdf2$<itérations>$<sel>$<empreinte>`.
 */
object Passcode {
    private const val ITERATIONS = 120_000
    private const val KEY_BITS = 256

    fun hash(code: String, random: SecureRandom = SecureRandom()): String {
        val salt = ByteArray(16).also(random::nextBytes)
        val b64 = Base64.getEncoder()
        return "pbkdf2\$$ITERATIONS\$${b64.encodeToString(salt)}\$${b64.encodeToString(derive(code, salt, ITERATIONS))}"
    }

    fun verify(code: String, stored: String): Boolean {
        val parts = stored.split('$')
        if (parts.size != 4 || parts[0] != "pbkdf2") return false
        val iterations = parts[1].toIntOrNull() ?: return false
        val b64 = Base64.getDecoder()
        val expected = b64.decode(parts[3])
        return MessageDigest.isEqual(expected, derive(code, b64.decode(parts[2]), iterations))
    }

    private fun derive(code: String, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(code.toCharArray(), salt, iterations, KEY_BITS)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }
}
