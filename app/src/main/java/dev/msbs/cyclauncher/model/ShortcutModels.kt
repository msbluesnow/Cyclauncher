package dev.msbs.cyclauncher.model

import androidx.compose.runtime.Immutable
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction

/**
 * Collision-proof, pure-Kotlin canonical identifier codec for Android App Shortcuts.
 *
 * Format: `shortcut:<userSerialNumber>:<packageName>:<base64UrlNoPad(utf8(shortcutId))>`
 *
 * Every serialized character is strictly in `[A-Za-z0-9_.:-]`, containing no `'/'`, `'#'`,
 * whitespace, quotes, or pipes so it can never collide with `"pkg/cls#serial"` component keys
 * or `"tag:<uuid>"` folder keys.
 *
 * Strictly free of `android.*` and `org.json.*` imports so contract tests execute on pure JVM.
 */
object ShortcutKey {
    const val PREFIX = "shortcut:"
    const val COIL_CACHE_PREFIX = "shortcuticon:"
    const val MAX_KEY_LENGTH = 6000
    const val MAX_SHORTCUT_ID_LENGTH = 1024

    private val PACKAGE_NAME_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z0-9_]+)+$")
    private const val BASE64URL_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
    private val BASE64URL_DECODE_TABLE = IntArray(128) { -1 }.apply {
        for (i in BASE64URL_ALPHABET.indices) {
            this[BASE64URL_ALPHABET[i].code] = i
        }
    }

    /**
     * Parsed components of a canonical [ShortcutKey].
     */
    @Immutable
    data class Parsed(
        val userSerialNumber: Long,
        val packageName: String,
        val shortcutId: String
    ) {
        val encoded: String
            get() = encode(userSerialNumber, packageName, shortcutId)
    }

    fun isShortcutKey(key: String): Boolean = key.startsWith(PREFIX)

    fun profilePrefix(userSerialNumber: Long): String = "$PREFIX$userSerialNumber:"

    fun packagePrefix(userSerialNumber: Long, packageName: String): String =
        "$PREFIX$userSerialNumber:$packageName:"

    fun isValidPackageName(packageName: String): Boolean {
        return packageName.length in 3..256 && PACKAGE_NAME_REGEX.matches(packageName)
    }

    /**
     * Encodes `(userSerialNumber, packageName, shortcutId)` into its canonical [ShortcutKey] string.
     *
     * @throws IllegalArgumentException if any component violates canonical key invariants.
     */
    fun encode(userSerialNumber: Long, packageName: String, shortcutId: String): String {
        require(userSerialNumber >= 0L) { "userSerialNumber must be >= 0, got $userSerialNumber" }
        require(isValidPackageName(packageName)) { "Invalid packageName: $packageName" }
        require(shortcutId.length in 1..MAX_SHORTCUT_ID_LENGTH) {
            "shortcutId length must be in 1..$MAX_SHORTCUT_ID_LENGTH, got ${shortcutId.length}"
        }

        val utf8Bytes = encodeStrictUtf8(shortcutId)
        val encodedId = encodeBase64UrlNoPad(utf8Bytes)
        val key = "$PREFIX$userSerialNumber:$packageName:$encodedId"
        require(key.length <= MAX_KEY_LENGTH) { "Encoded ShortcutKey exceeds MAX_KEY_LENGTH ($MAX_KEY_LENGTH)" }
        return key
    }

    /**
     * Strictly parses a canonical [ShortcutKey] string, returning `null` for any malformed,
     * non-canonical, oversized, or invalid-UTF-8 input.
     */
    fun parse(key: String): Parsed? {
        if (key.isEmpty() || key.length > MAX_KEY_LENGTH) return null
        if (!key.startsWith(PREFIX)) return null

        val parts = key.split(':')
        if (parts.size != 4 || parts[0] != "shortcut") return null

        val serialStr = parts[1]
        val serial = serialStr.toLongOrNull() ?: return null
        if (serial < 0L || serial.toString() != serialStr) return null

        val packageName = parts[2]
        if (!isValidPackageName(packageName)) return null

        val encodedId = parts[3]
        val decodedBytes = decodeBase64UrlNoPadStrict(encodedId) ?: return null
        val shortcutId = decodeStrictUtf8(decodedBytes) ?: return null
        if (shortcutId.length !in 1..MAX_SHORTCUT_ID_LENGTH) return null

        return Parsed(
            userSerialNumber = serial,
            packageName = packageName,
            shortcutId = shortcutId
        )
    }

    private fun encodeStrictUtf8(input: String): ByteArray {
        val encoder = Charsets.UTF_8.newEncoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        val buffer = try {
            encoder.encode(CharBuffer.wrap(input))
        } catch (e: CharacterCodingException) {
            throw IllegalArgumentException("shortcutId contains invalid UTF-16 sequence", e)
        }
        val bytes = ByteArray(buffer.remaining())
        buffer.get(bytes)
        return bytes
    }

    private fun decodeStrictUtf8(bytes: ByteArray): String? {
        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return try {
            decoder.decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: CharacterCodingException) {
            null
        }
    }

    internal fun encodeBase64UrlNoPad(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        val outLen = ((bytes.size * 4) + 2) / 3
        val sb = StringBuilder(outLen)
        var i = 0
        val fullLimit = bytes.size - (bytes.size % 3)
        while (i < fullLimit) {
            val b0 = bytes[i].toInt() and 0xFF
            val b1 = bytes[i + 1].toInt() and 0xFF
            val b2 = bytes[i + 2].toInt() and 0xFF
            sb.append(BASE64URL_ALPHABET[b0 ushr 2])
            sb.append(BASE64URL_ALPHABET[((b0 and 0x03) shl 4) or (b1 ushr 4)])
            sb.append(BASE64URL_ALPHABET[((b1 and 0x0F) shl 2) or (b2 ushr 6)])
            sb.append(BASE64URL_ALPHABET[b2 and 0x3F])
            i += 3
        }
        val remaining = bytes.size - fullLimit
        if (remaining == 1) {
            val b0 = bytes[i].toInt() and 0xFF
            sb.append(BASE64URL_ALPHABET[b0 ushr 2])
            sb.append(BASE64URL_ALPHABET[(b0 and 0x03) shl 4])
        } else if (remaining == 2) {
            val b0 = bytes[i].toInt() and 0xFF
            val b1 = bytes[i + 1].toInt() and 0xFF
            sb.append(BASE64URL_ALPHABET[b0 ushr 2])
            sb.append(BASE64URL_ALPHABET[((b0 and 0x03) shl 4) or (b1 ushr 4)])
            sb.append(BASE64URL_ALPHABET[(b1 and 0x0F) shl 2])
        }
        return sb.toString()
    }

    internal fun decodeBase64UrlNoPadStrict(encoded: String): ByteArray? {
        val len = encoded.length
        if (len == 0) return null
        val rem = len % 4
        if (rem == 1) return null

        val outLen = (len / 4) * 3 + when (rem) {
            2 -> 1
            3 -> 2
            else -> 0
        }
        val out = ByteArray(outLen)
        var outIdx = 0
        var i = 0
        val fullLimit = len - rem

        while (i < fullLimit) {
            val v0 = decodeBase64UrlChar(encoded[i])
            val v1 = decodeBase64UrlChar(encoded[i + 1])
            val v2 = decodeBase64UrlChar(encoded[i + 2])
            val v3 = decodeBase64UrlChar(encoded[i + 3])
            if ((v0 or v1 or v2 or v3) < 0) return null
            out[outIdx++] = ((v0 shl 2) or (v1 ushr 4)).toByte()
            out[outIdx++] = (((v1 and 0x0F) shl 4) or (v2 ushr 2)).toByte()
            out[outIdx++] = (((v2 and 0x03) shl 6) or v3).toByte()
            i += 4
        }

        if (rem == 2) {
            val v0 = decodeBase64UrlChar(encoded[i])
            val v1 = decodeBase64UrlChar(encoded[i + 1])
            if ((v0 or v1) < 0) return null
            if ((v1 and 0x0F) != 0) return null
            out[outIdx] = ((v0 shl 2) or (v1 ushr 4)).toByte()
        } else if (rem == 3) {
            val v0 = decodeBase64UrlChar(encoded[i])
            val v1 = decodeBase64UrlChar(encoded[i + 1])
            val v2 = decodeBase64UrlChar(encoded[i + 2])
            if ((v0 or v1 or v2) < 0) return null
            if ((v2 and 0x03) != 0) return null
            out[outIdx++] = ((v0 shl 2) or (v1 ushr 4)).toByte()
            out[outIdx] = (((v1 and 0x0F) shl 4) or (v2 ushr 2)).toByte()
        }

        return out
    }

    private fun decodeBase64UrlChar(c: Char): Int {
        val code = c.code
        return if (code < 128) BASE64URL_DECODE_TABLE[code] else -1
    }
}

/**
 * Lightweight UI model for a contextual (manifest or dynamic) app shortcut displayed inside `AppActionMenu`.
 * Holds zero `Bitmap`, `Drawable`, or Android framework `ShortcutInfo` references.
 */
@Immutable
data class AppShortcut(
    val shortcutKey: String,
    val packageName: String,
    val shortcutId: String,
    val userSerialNumber: Long,
    val profileType: ProfileType,
    val shortLabel: String,
    val longLabel: String?,
    val isStatic: Boolean,
    val rank: Int
)

/**
 * Persisted metadata record for a user-pinned app shortcut stored in `launcher_prefs` and launcher backups.
 */
@Immutable
data class PinnedShortcutRecord(
    val shortcutKey: String,
    val packageName: String,
    val shortcutId: String,
    val userSerialNumber: Long,
    val profileType: ProfileType = ProfileType.PERSONAL,
    val shortLabel: String,
    val longLabel: String? = null,
    val parentActivityName: String? = null,
    val isEnabled: Boolean = true,
    val disabledMessage: String? = null,
    val pinnedAtMillis: Long = 0L
)

/**
 * Computes Cyclauncher's authoritative target OS pinned shortcut ID list for a `(packageName, user)` pair.
 *
 * Android's `ShortcutService` tracks `FLAG_MATCH_PINNED` per host launcher package, and
 * `LauncherApps.pinShortcuts(pkg, ids, user)` replaces Cyclauncher's entire pinned set for that package.
 * This helper derives the exact target ID list solely from Cyclauncher's persisted desired IDs plus/minus
 * the pending mutation, returning `emptyList()` when unpinning the last shortcut for `(pkg, user)`.
 */
fun computeTargetOsPinnedIds(
    persistedDesiredIdsForPkgAndUser: Collection<String>,
    addedId: String? = null,
    removedId: String? = null
): List<String> {
    val result = LinkedHashSet<String>()
    for (id in persistedDesiredIdsForPkgAndUser) {
        if (id.isNotEmpty()) result.add(id)
    }
    if (!addedId.isNullOrEmpty()) result.add(addedId)
    if (!removedId.isNullOrEmpty()) result.remove(removedId)
    return result.toList()
}

/**
 * Pure policy decision determining whether Cyclauncher may persist a pinned shortcut record.
 *
 * On Android 15+ (API 35+), AOSP `LauncherAppsService.pinShortcuts` checks
 * `!mShortcutServiceInternal.areShortcutsSupportedOnHomeScreen(targetUserId)` (which is `true`
 * for Private Space profiles where `UserProperties.areItemsRestrictedOnHomeScreen()` is set)
 * and escalates from `ensureShortcutPermission` to `ensureStrictAccessShortcutsPermission`,
 * requiring the signature|privileged `ACCESS_SHORTCUTS` permission that third-party launchers
 * cannot hold even with `ROLE_HOME` and `ACCESS_HIDDEN_PROFILES`.
 *
 * Meanwhile `LauncherApps.getShortcuts`, `getShortcutIconDrawable`, and `startShortcut` still
 * succeed via `ensureShortcutPermission` for live manifest/dynamic shortcuts in an unlocked
 * Private Space. Accordingly, launcher-managed pinning without OS `FLAG_MATCH_PINNED` backing
 * is permitted strictly when:
 * 1. OS `pinShortcuts` was rejected specifically by OS policy (profile unlocked + host permission held),
 * 2. The target profile is [ProfileType.PRIVATE], and
 * 3. A live `LauncherApps.getShortcuts` query confirms the shortcut exists and is enabled.
 *
 * For [ProfileType.PERSONAL] and [ProfileType.WORK], OS pinning remains mandatory.
 */
fun canPersistShortcutPin(
    osPinSucceeded: Boolean,
    osPinRestrictedByPolicy: Boolean,
    profileType: ProfileType,
    hasLiveVerifiedShortcut: Boolean,
    isLiveShortcutEnabled: Boolean
): Boolean {
    if (osPinSucceeded) return true
    return osPinRestrictedByPolicy &&
        profileType == ProfileType.PRIVATE &&
        hasLiveVerifiedShortcut &&
        isLiveShortcutEnabled
}

/**
 * Dependency-free pure-Kotlin JSON array encoder and decoder for [PinnedShortcutRecord] collections.
 * Safe for both Android runtime persistence (`"pinned_shortcuts"`) and pure-JVM unit tests.
 */
object PinnedShortcutJsonCodec {
    const val MAX_IMPORTED_SHORTCUTS = 500
    const val MAX_LABEL_LENGTH = 256
    private const val MAX_ACTIVITY_NAME_LENGTH = 256
    private const val MAX_PARSE_DEPTH = 16

    fun encodeList(records: Collection<PinnedShortcutRecord>): String {
        val sb = StringBuilder(records.size * 160 + 2)
        sb.append('[')
        var first = true
        for (record in records) {
            if (!first) sb.append(',')
            first = false
            appendRecordJson(sb, record)
        }
        sb.append(']')
        return sb.toString()
    }

    fun decodeList(
        rawJson: String,
        maxCount: Int = MAX_IMPORTED_SHORTCUTS
    ): List<PinnedShortcutRecord> {
        if (rawJson.isBlank() || maxCount <= 0) return emptyList()
        val parsed = try {
            PureJsonParser(rawJson).parseRoot()
        } catch (_: IllegalArgumentException) {
            return emptyList()
        }
        val array = parsed as? List<*> ?: return emptyList()
        val deduped = LinkedHashMap<String, PinnedShortcutRecord>()
        for (item in array) {
            if (deduped.size >= maxCount) break
            val obj = item as? Map<*, *> ?: continue
            val record = parseRecordMap(obj) ?: continue
            deduped[record.shortcutKey] = record
        }
        return deduped.values.toList()
    }

    private fun parseRecordMap(obj: Map<*, *>): PinnedShortcutRecord? {
        val packageName = (obj["package"] as? String)?.trim() ?: return null
        if (!ShortcutKey.isValidPackageName(packageName)) return null

        val shortcutId = obj["shortcut_id"] as? String ?: return null
        if (shortcutId.length !in 1..ShortcutKey.MAX_SHORTCUT_ID_LENGTH) return null

        val userSerialNumber = when (val rawSerial = obj["user_serial"]) {
            null -> 0L
            is Long -> rawSerial
            is Number -> rawSerial.toLong()
            is String -> rawSerial.trim().toLongOrNull() ?: return null
            else -> return null
        }
        if (userSerialNumber < 0L) return null

        val profileType = when ((obj["profile_type"] as? String)?.trim()?.uppercase()) {
            "WORK" -> ProfileType.WORK
            "PRIVATE" -> ProfileType.PRIVATE
            else -> ProfileType.PERSONAL
        }

        val longLabel = (obj["long_label"] as? String)
            ?.trim()
            ?.take(MAX_LABEL_LENGTH)
            ?.takeIf { it.isNotEmpty() }

        val shortLabel = (obj["short_label"] as? String)
            ?.trim()
            ?.take(MAX_LABEL_LENGTH)
            ?.takeIf { it.isNotEmpty() }
            ?: longLabel
            ?: shortcutId.trim().take(MAX_LABEL_LENGTH).ifEmpty { packageName }

        val parentActivityName = ((obj["activity"] ?: obj["parent_activity"]) as? String)
            ?.trim()
            ?.take(MAX_ACTIVITY_NAME_LENGTH)
            ?.takeIf { it.isNotEmpty() }

        val isEnabled = when (val rawEnabled = obj["is_enabled"]) {
            is Boolean -> rawEnabled
            is String -> rawEnabled.lowercase().toBooleanStrictOrNull() ?: true
            else -> true
        }

        val disabledMessage = (obj["disabled_message"] as? String)
            ?.trim()
            ?.take(MAX_LABEL_LENGTH)
            ?.takeIf { it.isNotEmpty() }

        val pinnedAtMillis = when (val rawPinnedAt = obj["pinned_at"]) {
            is Long -> rawPinnedAt
            is Number -> rawPinnedAt.toLong()
            is String -> rawPinnedAt.trim().toLongOrNull() ?: 0L
            else -> 0L
        }.coerceAtLeast(0L)

        val canonicalKey = try {
            ShortcutKey.encode(userSerialNumber, packageName, shortcutId)
        } catch (_: IllegalArgumentException) {
            return null
        }

        return PinnedShortcutRecord(
            shortcutKey = canonicalKey,
            packageName = packageName,
            shortcutId = shortcutId,
            userSerialNumber = userSerialNumber,
            profileType = profileType,
            shortLabel = shortLabel,
            longLabel = longLabel,
            parentActivityName = parentActivityName,
            isEnabled = isEnabled,
            disabledMessage = disabledMessage,
            pinnedAtMillis = pinnedAtMillis
        )
    }

    private fun appendRecordJson(sb: StringBuilder, record: PinnedShortcutRecord) {
        sb.append('{')
        appendField(sb, "key", record.shortcutKey, first = true)
        appendField(sb, "package", record.packageName)
        appendField(sb, "shortcut_id", record.shortcutId)
        sb.append(",\"user_serial\":")
        sb.append(record.userSerialNumber)
        appendField(sb, "profile_type", record.profileType.name)
        appendField(sb, "short_label", record.shortLabel)
        if (record.longLabel != null) {
            appendField(sb, "long_label", record.longLabel)
        }
        if (record.parentActivityName != null) {
            appendField(sb, "activity", record.parentActivityName)
        }
        sb.append(",\"is_enabled\":")
        sb.append(record.isEnabled)
        if (record.disabledMessage != null) {
            appendField(sb, "disabled_message", record.disabledMessage)
        }
        sb.append(",\"pinned_at\":")
        sb.append(record.pinnedAtMillis)
        sb.append('}')
    }

    private fun appendField(sb: StringBuilder, name: String, value: String, first: Boolean = false) {
        if (!first) sb.append(',')
        appendJsonString(sb, name)
        sb.append(':')
        appendJsonString(sb, value)
    }

    internal fun appendJsonString(sb: StringBuilder, value: String) {
        sb.append('"')
        for (i in value.indices) {
            val c = value[i]
            when (c) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> {
                    val code = c.code
                    if (code < 0x20) {
                        sb.append("\\u00")
                        sb.append(HEX_DIGITS[(code ushr 4) and 0x0F])
                        sb.append(HEX_DIGITS[code and 0x0F])
                    } else {
                        sb.append(c)
                    }
                }
            }
        }
        sb.append('"')
    }

    private val HEX_DIGITS = charArrayOf(
        '0', '1', '2', '3', '4', '5', '6', '7',
        '8', '9', 'a', 'b', 'c', 'd', 'e', 'f'
    )

    private class PureJsonParser(private val src: String) {
        private var pos = 0

        fun parseRoot(): Any? {
            skipWhitespace()
            val value = parseValue(0)
            skipWhitespace()
            if (pos != src.length) throw IllegalArgumentException("Trailing characters at $pos")
            return value
        }

        private fun parseValue(depth: Int): Any? {
            if (depth > MAX_PARSE_DEPTH) throw IllegalArgumentException("JSON nesting too deep")
            skipWhitespace()
            if (pos >= src.length) throw IllegalArgumentException("Unexpected end of JSON")
            return when (src[pos]) {
                '{' -> parseObject(depth + 1)
                '[' -> parseArray(depth + 1)
                '"' -> parseString()
                't' -> parseLiteral("true", true)
                'f' -> parseLiteral("false", false)
                'n' -> parseLiteral("null", null)
                '-', in '0'..'9' -> parseNumber()
                else -> throw IllegalArgumentException("Unexpected character '${src[pos]}' at $pos")
            }
        }

        private fun parseObject(depth: Int): Map<String, Any?> {
            pos++ // '{'
            skipWhitespace()
            val map = LinkedHashMap<String, Any?>()
            if (pos < src.length && src[pos] == '}') {
                pos++
                return map
            }
            while (true) {
                skipWhitespace()
                if (pos >= src.length || src[pos] != '"') {
                    throw IllegalArgumentException("Expected string key at $pos")
                }
                val key = parseString()
                skipWhitespace()
                if (pos >= src.length || src[pos] != ':') {
                    throw IllegalArgumentException("Expected ':' at $pos")
                }
                pos++
                val value = parseValue(depth)
                map[key] = value
                skipWhitespace()
                if (pos >= src.length) throw IllegalArgumentException("Unterminated object")
                when (src[pos]) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return map
                    }
                    else -> throw IllegalArgumentException("Expected ',' or '}' at $pos")
                }
            }
        }

        private fun parseArray(depth: Int): List<Any?> {
            pos++ // '['
            skipWhitespace()
            val list = ArrayList<Any?>()
            if (pos < src.length && src[pos] == ']') {
                pos++
                return list
            }
            while (true) {
                list.add(parseValue(depth))
                skipWhitespace()
                if (pos >= src.length) throw IllegalArgumentException("Unterminated array")
                when (src[pos]) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return list
                    }
                    else -> throw IllegalArgumentException("Expected ',' or ']' at $pos")
                }
            }
        }

        private fun parseString(): String {
            pos++ // opening '"'
            val sb = StringBuilder()
            while (pos < src.length) {
                val c = src[pos++]
                when {
                    c == '"' -> return sb.toString()
                    c == '\\' -> {
                        if (pos >= src.length) throw IllegalArgumentException("Unterminated escape")
                        when (val esc = src[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > src.length) throw IllegalArgumentException("Incomplete unicode escape")
                                var codePoint = 0
                                for (k in 0 until 4) {
                                    val digit = hexValue(src[pos++])
                                    if (digit < 0) throw IllegalArgumentException("Invalid hex escape")
                                    codePoint = (codePoint shl 4) or digit
                                }
                                sb.append(codePoint.toChar())
                            }
                            else -> throw IllegalArgumentException("Invalid escape '\\$esc'")
                        }
                    }
                    c.code < 0x20 -> throw IllegalArgumentException("Unescaped control character in JSON string")
                    else -> sb.append(c)
                }
            }
            throw IllegalArgumentException("Unterminated JSON string")
        }

        private fun parseLiteral(expected: String, result: Any?): Any? {
            if (!src.startsWith(expected, pos)) {
                throw IllegalArgumentException("Expected '$expected' at $pos")
            }
            pos += expected.length
            return result
        }

        private fun parseNumber(): Number {
            val start = pos
            if (src[pos] == '-') pos++
            if (pos >= src.length) throw IllegalArgumentException("Invalid number")
            if (src[pos] == '0') {
                pos++
            } else if (src[pos] in '1'..'9') {
                while (pos < src.length && src[pos] in '0'..'9') pos++
            } else {
                throw IllegalArgumentException("Invalid number at $start")
            }
            var isFloating = false
            if (pos < src.length && src[pos] == '.') {
                isFloating = true
                pos++
                val fracStart = pos
                while (pos < src.length && src[pos] in '0'..'9') pos++
                if (pos == fracStart) throw IllegalArgumentException("Invalid fraction at $start")
            }
            if (pos < src.length && (src[pos] == 'e' || src[pos] == 'E')) {
                isFloating = true
                pos++
                if (pos < src.length && (src[pos] == '+' || src[pos] == '-')) pos++
                val expStart = pos
                while (pos < src.length && src[pos] in '0'..'9') pos++
                if (pos == expStart) throw IllegalArgumentException("Invalid exponent at $start")
            }
            val token = src.substring(start, pos)
            return if (isFloating) {
                token.toDoubleOrNull() ?: throw IllegalArgumentException("Number overflow: $token")
            } else {
                token.toLongOrNull() ?: token.toDoubleOrNull()
                    ?: throw IllegalArgumentException("Number overflow: $token")
            }
        }

        private fun skipWhitespace() {
            while (pos < src.length) {
                when (src[pos]) {
                    ' ', '\t', '\r', '\n' -> pos++
                    else -> return
                }
            }
        }

        private fun hexValue(c: Char): Int = when (c) {
            in '0'..'9' -> c - '0'
            in 'a'..'f' -> c - 'a' + 10
            in 'A'..'F' -> c - 'A' + 10
            else -> -1
        }
    }
}
