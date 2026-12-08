package app.margin.core

import java.security.SecureRandom
import java.util.Random

/**
 * Permanent ids for articles and captures: 26 characters, the first 10 encode the time,
 * so ids sort by creation time to the millisecond (within one millisecond the order is random). Format: ULID (https://github.com/ulid/spec).
 */
object Ulid {
    private const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
    private val secureRandom = SecureRandom()

    fun generate(timeMillis: Long = System.currentTimeMillis(), random: Random = secureRandom): String {
        val chars = CharArray(26)
        var time = timeMillis
        for (i in 9 downTo 0) {
            chars[i] = ALPHABET[(time and 31).toInt()]
            time = time shr 5
        }
        for (i in 10 until 26) {
            chars[i] = ALPHABET[random.nextInt(32)]
        }
        return String(chars)
    }

    fun isValid(id: String): Boolean = id.length == 26 && id.all { it in ALPHABET }
}
