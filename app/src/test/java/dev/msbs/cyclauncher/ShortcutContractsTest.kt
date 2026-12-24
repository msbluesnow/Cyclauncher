package dev.msbs.cyclauncher

import dev.msbs.cyclauncher.model.PinnedShortcutJsonCodec
import dev.msbs.cyclauncher.model.PinnedShortcutRecord
import dev.msbs.cyclauncher.model.ProfileType
import dev.msbs.cyclauncher.model.isVisible
import dev.msbs.cyclauncher.model.ShortcutKey
import dev.msbs.cyclauncher.model.canPersistShortcutPin
import dev.msbs.cyclauncher.model.computeTargetOsPinnedIds

/**
 * Pure-JVM contract test suite for Cyclauncher app shortcuts (zero external test dependencies).
 *
 * Covers:
 * 1. [ShortcutKey] encoding/parsing bijection, canonical Base64url/UTF-8 strictness, and security bounds.
 * 2. [computeTargetOsPinnedIds] authoritative per-launcher pin set math and overwrite-trap prevention.
 * 3. [canPersistShortcutPin] Android 15+ Private Space launcher-managed pin policy and non-private strictness.
 * 4. [PinnedShortcutJsonCodec] round-trip serialization, control/escape handling, canonical key recomputation, and bounds.
 */
object ShortcutContractsTest {
    private var assertionCount = 0

    private fun check(condition: Boolean, message: String) {
        assertionCount++
        if (!condition) {
            throw AssertionError("Assertion #$assertionCount failed: $message")
        }
    }

    private fun <T> checkEquals(expected: T, actual: T, label: String) {
        assertionCount++
        if (expected != actual) {
            throw AssertionError("Assertion #$assertionCount failed ($label): expected <$expected>, actual <$actual>")
        }
    }

    private fun checkNull(actual: Any?, label: String) {
        assertionCount++
        if (actual != null) {
            throw AssertionError("Assertion #$assertionCount failed ($label): expected null, actual <$actual>")
        }
    }

    private fun checkThrowsIllegalArgument(label: String, block: () -> Unit) {
        assertionCount++
        val threw = try {
            block()
            false
        } catch (_: IllegalArgumentException) {
            true
        }
        if (!threw) {
            throw AssertionError("Assertion #$assertionCount failed ($label): expected IllegalArgumentException")
        }
    }

    fun runAll(): Int {
        assertionCount = 0
        testProfileVisibility()
        testShortcutKeyRoundTrips()
        testShortcutKeyRejections()
        testComputeTargetOsPinnedIds()
        testCanPersistShortcutPinPolicy()
        testPinnedShortcutJsonCodecRoundTripAndEscaping()
        testPinnedShortcutJsonCodecRecomputationAndBounds()
        return assertionCount
    }

    private fun testProfileVisibility() {
        val records = listOf(0L to ProfileType.PERSONAL, 10L to ProfileType.WORK, 11L to ProfileType.PRIVATE)
        fun visible(unlocked: Set<Long>, privateSerial: Long?, locked: Boolean) = records
            .filter { (serial, type) -> type.isVisible(serial, unlocked, privateSerial, locked) }
            .map { (serial, _) -> ShortcutKey.encode(serial, "com.example.same", "same") }
        val all = visible(setOf(10L, 11L), 11L, false)
        checkEquals(3, all.distinct().size, "separate shortcuts with identical package and ID")
        checkEquals(all.take(1), visible(emptySet(), 11L, true), "both profiles paused")
        checkEquals(all.take(2), visible(setOf(10L, 11L), 11L, true), "private lock beats stale availability")
        checkEquals(all.take(2), visible(setOf(10L, 11L), null, false), "unknown private serial")
        checkEquals(all.take(2), visible(setOf(10L, 11L), 12L, false), "previous private space")
        checkEquals(listOf(all.first(), all.last()), visible(setOf(11L), 11L, false), "work pause")
        checkEquals(all, visible(setOf(10L, 11L), 11L, false), "resume restores retained pins")
    }

    private fun testShortcutKeyRoundTrips() {
        val allowedCharsRegex = Regex("^[A-Za-z0-9_.:-]+$")
        val trickyIds = listOf(
            "a",
            "/",
            "#",
            ":",
            "|",
            "/#:/|",
            "https://example.com/path/to/item?foo=bar&baz=1+2#section-3",
            "id with spaces",
            "  leading_and_trailing  ",
            "line1\nline2\r\nline3\tindented",
            "\"quoted\" and 'single' and \\backslash\\",
            "中文快捷方式",
            "日本語ショートカット",
            "Быстрый запуск",
            "शॉर्टकट परीक्षण",
            "🚀🎉👨\u200D👩\u200D👧\u200D👦🇺🇸",
            "x".repeat(ShortcutKey.MAX_SHORTCUT_ID_LENGTH),
            "あ".repeat(ShortcutKey.MAX_SHORTCUT_ID_LENGTH)
        )

        val serials = listOf(0L, 10L, Long.MAX_VALUE)
        val packages = listOf("com.example.app", "org.foss_app.v2", "a.b")

        for (serial in serials) {
            for (pkg in packages) {
                for (id in trickyIds) {
                    val encoded = ShortcutKey.encode(serial, pkg, id)
                    check(ShortcutKey.isShortcutKey(encoded), "isShortcutKey for $encoded")
                    check(encoded.startsWith(ShortcutKey.profilePrefix(serial)), "profilePrefix for $encoded")
                    check(encoded.startsWith(ShortcutKey.packagePrefix(serial, pkg)), "packagePrefix for $encoded")
                    check(allowedCharsRegex.matches(encoded), "safe charset only for $encoded")
                    check(!encoded.contains('/'), "no '/' in $encoded")
                    check(!encoded.contains('#'), "no '#' in $encoded")
                    check(!encoded.contains('|'), "no '|' in $encoded")
                    check(!encoded.contains('='), "no '=' padding in $encoded")

                    val parsed = ShortcutKey.parse(encoded)
                    check(parsed != null, "parse returned null for valid key $encoded")
                    checkEquals(serial, parsed!!.userSerialNumber, "userSerialNumber")
                    checkEquals(pkg, parsed.packageName, "packageName")
                    checkEquals(id, parsed.shortcutId, "shortcutId")
                    checkEquals(encoded, parsed.encoded, "Parsed.encoded bijection")
                }
            }
        }
    }

    private fun testShortcutKeyRejections() {
        // Length > MAX_KEY_LENGTH (6000)
        val oversizedKey = "shortcut:0:com.example.app:" + "A".repeat(ShortcutKey.MAX_KEY_LENGTH)
        check(oversizedKey.length > ShortcutKey.MAX_KEY_LENGTH, "oversized key setup")
        checkNull(ShortcutKey.parse(oversizedKey), "reject length > MAX_KEY_LENGTH")

        // Empty and over-length (1025) shortcutId on encode & parse
        checkThrowsIllegalArgument("encode empty shortcutId") {
            ShortcutKey.encode(0L, "com.example.app", "")
        }
        checkThrowsIllegalArgument("encode 1025-char shortcutId") {
            ShortcutKey.encode(0L, "com.example.app", "a".repeat(ShortcutKey.MAX_SHORTCUT_ID_LENGTH + 1))
        }
        checkNull(ShortcutKey.parse("shortcut:0:com.example.app:"), "reject empty encoded shortcutId")
        val overlongEncoded = ShortcutKey.encodeBase64UrlNoPad("a".repeat(ShortcutKey.MAX_SHORTCUT_ID_LENGTH + 1).toByteArray())
        checkNull(ShortcutKey.parse("shortcut:0:com.example.app:$overlongEncoded"), "reject 1025-char decoded shortcutId")

        // Unpaired UTF-16 surrogate in encode
        checkThrowsIllegalArgument("encode unpaired high surrogate") {
            ShortcutKey.encode(0L, "com.example.app", "\uD800")
        }

        // Negative or non-canonical userSerialNumber
        checkThrowsIllegalArgument("encode negative userSerialNumber") {
            ShortcutKey.encode(-1L, "com.example.app", "id1")
        }
        val validOneByte = ShortcutKey.encodeBase64UrlNoPad(byteArrayOf('a'.code.toByte())) // "YQ"
        checkNull(ShortcutKey.parse("shortcut:-1:com.example.app:$validOneByte"), "reject negative serial -1")
        checkNull(ShortcutKey.parse("shortcut:-0:com.example.app:$validOneByte"), "reject negative zero serial -0")
        checkNull(ShortcutKey.parse("shortcut:00:com.example.app:$validOneByte"), "reject non-canonical leading zero 00")
        checkNull(ShortcutKey.parse("shortcut:+1:com.example.app:$validOneByte"), "reject +1 serial")
        checkNull(ShortcutKey.parse("shortcut:abc:com.example.app:$validOneByte"), "reject non-numeric serial")

        // Invalid packageName
        val badPackages = listOf("", "com", "a.", ".com.app", "com..app", "1com.app", "com.app-name", "com.app\$1", "a." + "b".repeat(260))
        for (badPkg in badPackages) {
            checkThrowsIllegalArgument("encode bad packageName '$badPkg'") {
                ShortcutKey.encode(0L, badPkg, "id1")
            }
            checkNull(ShortcutKey.parse("shortcut:0:$badPkg:$validOneByte"), "parse bad packageName '$badPkg'")
        }

        // Wrong prefix / part count
        checkNull(ShortcutKey.parse(""), "reject empty key")
        checkNull(ShortcutKey.parse("tag:0:com.example.app:$validOneByte"), "reject wrong prefix")
        checkNull(ShortcutKey.parse("shortcut:0:com.example.app"), "reject 3 parts")
        checkNull(ShortcutKey.parse("shortcut:0:com.example.app:$validOneByte:extra"), "reject 5 parts")

        // Padded Base64 and standard Base64 ('+' and '/')
        checkNull(ShortcutKey.parse("shortcut:0:com.example.app:YQ=="), "reject '=' padding")
        checkNull(ShortcutKey.parse("shortcut:0:com.example.app:ab+d"), "reject standard base64 '+'")
        checkNull(ShortcutKey.parse("shortcut:0:com.example.app:ab/d"), "reject standard base64 '/'")

        // len % 4 == 1
        checkNull(ShortcutKey.parse("shortcut:0:com.example.app:A"), "reject base64 len 1")
        checkNull(ShortcutKey.parse("shortcut:0:com.example.app:AAAAA"), "reject base64 len 5")

        // Non-canonical non-zero unused trailing bits in 2-char (rem==2) and 3-char (rem==3) tails
        // 'a' (0x61) -> "YQ" (Q=16=0b010000); "YR" has R=17=0b010001 (low 4 bits non-zero)
        checkEquals("YQ", ShortcutKey.encodeBase64UrlNoPad(byteArrayOf(0x61)), "canonical 1-byte b64url")
        checkNull(ShortcutKey.parse("shortcut:0:com.example.app:YR"), "reject non-zero unused bits in 2-char tail")
        checkNull(ShortcutKey.parse("shortcut:0:com.example.app:Yf"), "reject non-zero unused bits (0x0F) in 2-char tail")

        // "ab" (0x61, 0x62) -> "YWI" (I=8=0b001000); "YWJ" has J=9=0b001001 (low 2 bits non-zero)
        checkEquals("YWI", ShortcutKey.encodeBase64UrlNoPad(byteArrayOf(0x61, 0x62)), "canonical 2-byte b64url")
        checkNull(ShortcutKey.parse("shortcut:0:com.example.app:YWJ"), "reject non-zero unused bits in 3-char tail")
        checkNull(ShortcutKey.parse("shortcut:0:com.example.app:YWL"), "reject non-zero unused bits (0b11) in 3-char tail")

        // Invalid UTF-8 byte sequences (encoded as canonical Base64url)
        val invalidUtf8Sequences = listOf(
            "0xFF" to byteArrayOf(0xFF.toByte()),
            "lone continuation 0x80" to byteArrayOf(0x80.toByte()),
            "overlong 2-byte '/'" to byteArrayOf(0xC0.toByte(), 0xAF.toByte()),
            "overlong 3-byte '/'" to byteArrayOf(0xE0.toByte(), 0x80.toByte(), 0xAF.toByte()),
            "unpaired UTF-8 surrogate U+D800" to byteArrayOf(0xED.toByte(), 0xA0.toByte(), 0x80.toByte()),
            "unpaired UTF-8 surrogate U+DFFF" to byteArrayOf(0xED.toByte(), 0xBF.toByte(), 0xBF.toByte()),
            "truncated 3-byte UTF-8" to byteArrayOf(0xE2.toByte(), 0x82.toByte())
        )
        for ((label, bytes) in invalidUtf8Sequences) {
            val b64 = ShortcutKey.encodeBase64UrlNoPad(bytes)
            check(b64.isNotEmpty(), "b64 setup for $label")
            checkNull(ShortcutKey.parse("shortcut:0:com.example.app:$b64"), "reject invalid UTF-8 ($label)")
        }
    }

    private fun testComputeTargetOsPinnedIds() {
        // Adding a new shortcut preserves existing persisted IDs in deterministic order without duplicates
        val afterAdd = computeTargetOsPinnedIds(
            persistedDesiredIdsForPkgAndUser = listOf("compose", "search"),
            addedId = "camera"
        )
        checkEquals(listOf("compose", "search", "camera"), afterAdd, "add preserves existing order")

        // Adding an already-present ID does not duplicate it
        val afterDupAdd = computeTargetOsPinnedIds(
            persistedDesiredIdsForPkgAndUser = listOf("compose", "search", "compose"),
            addedId = "search"
        )
        checkEquals(listOf("compose", "search"), afterDupAdd, "deduplicates persisted & added IDs")

        // Empty strings are filtered out
        val afterEmptyFilter = computeTargetOsPinnedIds(
            persistedDesiredIdsForPkgAndUser = listOf("", "compose", ""),
            addedId = ""
        )
        checkEquals(listOf("compose"), afterEmptyFilter, "ignores empty IDs")

        // Unpinning one shortcut removes ONLY that ID while preserving siblings
        val afterRemoveMiddle = computeTargetOsPinnedIds(
            persistedDesiredIdsForPkgAndUser = listOf("compose", "search", "camera"),
            removedId = "search"
        )
        checkEquals(listOf("compose", "camera"), afterRemoveMiddle, "unpin removes only target ID")

        // Unpinning the LAST shortcut returns emptyList()
        val afterRemoveLast = computeTargetOsPinnedIds(
            persistedDesiredIdsForPkgAndUser = listOf("compose"),
            removedId = "compose"
        )
        checkEquals(emptyList<String>(), afterRemoveLast, "unpinning last shortcut returns emptyList")
    }

    private fun testCanPersistShortcutPinPolicy() {
        // 1. OS pin success always permits persistence across every profile type
        for (profile in ProfileType.values()) {
            checkEquals(
                true,
                canPersistShortcutPin(
                    osPinSucceeded = true,
                    osPinRestrictedByPolicy = false,
                    profileType = profile,
                    hasLiveVerifiedShortcut = false,
                    isLiveShortcutEnabled = false
                ),
                "osPinSucceeded permits persistence for $profile"
            )
        }

        // 2. Android 15+ Private Space policy restriction permits persistence ONLY when live & enabled
        checkEquals(
            true,
            canPersistShortcutPin(
                osPinSucceeded = false,
                osPinRestrictedByPolicy = true,
                profileType = ProfileType.PRIVATE,
                hasLiveVerifiedShortcut = true,
                isLiveShortcutEnabled = true
            ),
            "PRIVATE policy-restricted pin allowed when live and enabled"
        )

        // 3. Private Space MUST reject when live verification fails, shortcut is disabled, or error is not policy restriction
        checkEquals(
            false,
            canPersistShortcutPin(
                osPinSucceeded = false,
                osPinRestrictedByPolicy = true,
                profileType = ProfileType.PRIVATE,
                hasLiveVerifiedShortcut = false,
                isLiveShortcutEnabled = true
            ),
            "PRIVATE policy-restricted pin rejected without live shortcut verification"
        )
        checkEquals(
            false,
            canPersistShortcutPin(
                osPinSucceeded = false,
                osPinRestrictedByPolicy = true,
                profileType = ProfileType.PRIVATE,
                hasLiveVerifiedShortcut = true,
                isLiveShortcutEnabled = false
            ),
            "PRIVATE policy-restricted pin rejected when live shortcut is disabled"
        )
        checkEquals(
            false,
            canPersistShortcutPin(
                osPinSucceeded = false,
                osPinRestrictedByPolicy = false,
                profileType = ProfileType.PRIVATE,
                hasLiveVerifiedShortcut = true,
                isLiveShortcutEnabled = true
            ),
            "PRIVATE pin rejected when failure is not OS policy restriction"
        )

        // 4. PERSONAL and WORK MUST NEVER bypass OS pin failure even if policy flag were set
        for (nonPrivate in listOf(ProfileType.PERSONAL, ProfileType.WORK)) {
            checkEquals(
                false,
                canPersistShortcutPin(
                    osPinSucceeded = false,
                    osPinRestrictedByPolicy = true,
                    profileType = nonPrivate,
                    hasLiveVerifiedShortcut = true,
                    isLiveShortcutEnabled = true
                ),
                "$nonPrivate pin rejected when OS pin fails"
            )
            checkEquals(
                false,
                canPersistShortcutPin(
                    osPinSucceeded = false,
                    osPinRestrictedByPolicy = false,
                    profileType = nonPrivate,
                    hasLiveVerifiedShortcut = true,
                    isLiveShortcutEnabled = true
                ),
                "$nonPrivate pin rejected on generic OS pin failure"
            )
        }
    }

    private fun testPinnedShortcutJsonCodecRoundTripAndEscaping() {
        val controlRange = buildString {
            for (code in 0x01..0x1F) {
                append(code.toChar())
            }
        }
        val trickyDisabledMsg = "Disabled \"quoted\" \\backslash\\\nnewline\rcarriage\ttab [$controlRange] 🚀 日本語 Привет"

        val records = listOf(
            PinnedShortcutRecord(
                shortcutKey = ShortcutKey.encode(0L, "com.example.personal", "id/1:a#b"),
                packageName = "com.example.personal",
                shortcutId = "id/1:a#b",
                userSerialNumber = 0L,
                profileType = ProfileType.PERSONAL,
                shortLabel = "Personal Shortcut",
                longLabel = null,
                parentActivityName = null,
                isEnabled = true,
                disabledMessage = null,
                pinnedAtMillis = 1734144000123L
            ),
            PinnedShortcutRecord(
                shortcutKey = ShortcutKey.encode(10L, "com.example.work", "work:compose"),
                packageName = "com.example.work",
                shortcutId = "work:compose",
                userSerialNumber = 10L,
                profileType = ProfileType.WORK,
                shortLabel = "New Email",
                longLabel = "Compose New Work Email",
                parentActivityName = "com.example.work.ComposeActivity",
                isEnabled = true,
                disabledMessage = null,
                pinnedAtMillis = 1734144000456L
            ),
            PinnedShortcutRecord(
                shortcutKey = ShortcutKey.encode(11L, "com.example.private", "vault_open 🚀"),
                packageName = "com.example.private",
                shortcutId = "vault_open 🚀",
                userSerialNumber = 11L,
                profileType = ProfileType.PRIVATE,
                shortLabel = "Open Vault",
                longLabel = "Open \"Private\" Vault \\2026",
                parentActivityName = "com.example.private.VaultActivity",
                isEnabled = false,
                disabledMessage = trickyDisabledMsg,
                pinnedAtMillis = 999L
            )
        )

        val encoded = PinnedShortcutJsonCodec.encodeList(records)
        val decoded = PinnedShortcutJsonCodec.decodeList(encoded)
        checkEquals(records.size, decoded.size, "round-trip record count")
        for (i in records.indices) {
            checkEquals(records[i], decoded[i], "round-trip record[$i]")
        }
    }

    private fun testPinnedShortcutJsonCodecRecomputationAndBounds() {
        // 1. Canonical ShortcutKey recomputation when stored "key" mismatches (user_serial, package, shortcut_id)
        val expectedKey = ShortcutKey.encode(12L, "com.example.recompute", "real/id")
        val mismatchedKeyJson = """
            [
              {
                "key": "shortcut:0:com.wrong.pkg:ZmFrZQ",
                "package": "com.example.recompute",
                "shortcut_id": "real/id",
                "user_serial": 12,
                "profile_type": "WORK",
                "short_label": "Recomputed",
                "is_enabled": true,
                "pinned_at": 42
              }
            ]
        """.trimIndent()
        val recomputed = PinnedShortcutJsonCodec.decodeList(mismatchedKeyJson)
        checkEquals(1, recomputed.size, "recomputed record count")
        checkEquals(expectedKey, recomputed[0].shortcutKey, "canonical key recomputed on decode")
        checkEquals(ProfileType.WORK, recomputed[0].profileType, "profile_type parsed")

        // 2. Truncates labels exceeding MAX_LABEL_LENGTH (256)
        val overlongLabel = "L".repeat(PinnedShortcutJsonCodec.MAX_LABEL_LENGTH + 50)
        val overlongRecord = PinnedShortcutRecord(
            shortcutKey = ShortcutKey.encode(0L, "com.example.labels", "lbl"),
            packageName = "com.example.labels",
            shortcutId = "lbl",
            userSerialNumber = 0L,
            profileType = ProfileType.PERSONAL,
            shortLabel = overlongLabel,
            longLabel = overlongLabel,
            isEnabled = false,
            disabledMessage = overlongLabel,
            pinnedAtMillis = 1L
        )
        val decodedOverlong = PinnedShortcutJsonCodec.decodeList(PinnedShortcutJsonCodec.encodeList(listOf(overlongRecord)))
        checkEquals(1, decodedOverlong.size, "overlong label record retained")
        checkEquals(PinnedShortcutJsonCodec.MAX_LABEL_LENGTH, decodedOverlong[0].shortLabel.length, "shortLabel truncated to 256")
        checkEquals(PinnedShortcutJsonCodec.MAX_LABEL_LENGTH, decodedOverlong[0].longLabel!!.length, "longLabel truncated to 256")
        checkEquals(PinnedShortcutJsonCodec.MAX_LABEL_LENGTH, decodedOverlong[0].disabledMessage!!.length, "disabledMessage truncated to 256")

        // 3. Caps decoded list at MAX_IMPORTED_SHORTCUTS (500)
        val overCapacity = (1..520).map { idx ->
            val id = "s_$idx"
            PinnedShortcutRecord(
                shortcutKey = ShortcutKey.encode(0L, "com.example.cap", id),
                packageName = "com.example.cap",
                shortcutId = id,
                userSerialNumber = 0L,
                shortLabel = "Item $idx"
            )
        }
        val decodedCap = PinnedShortcutJsonCodec.decodeList(PinnedShortcutJsonCodec.encodeList(overCapacity))
        checkEquals(PinnedShortcutJsonCodec.MAX_IMPORTED_SHORTCUTS, decodedCap.size, "capped at MAX_IMPORTED_SHORTCUTS (500)")

        // 4. Skips invalid package, overlong shortcutId (1025), empty shortcutId, and negative serial while keeping valid sibling
        val tooLongId = "x".repeat(ShortcutKey.MAX_SHORTCUT_ID_LENGTH + 1)
        val mixedJson = """
            [
              {"package": "nodot", "shortcut_id": "id1", "user_serial": 0, "short_label": "BadPkg"},
              {"package": "com.example.ok", "shortcut_id": "$tooLongId", "user_serial": 0, "short_label": "TooLongId"},
              {"package": "com.example.ok", "shortcut_id": "", "user_serial": 0, "short_label": "EmptyId"},
              {"package": "com.example.ok", "shortcut_id": "id2", "user_serial": -1, "short_label": "NegSerial"},
              {"package": "com.example.ok", "shortcut_id": "valid_id", "user_serial": 0, "short_label": "Valid"}
            ]
        """.trimIndent()
        val decodedMixed = PinnedShortcutJsonCodec.decodeList(mixedJson)
        checkEquals(1, decodedMixed.size, "skips invalid records and keeps valid sibling")
        checkEquals("valid_id", decodedMixed[0].shortcutId, "valid sibling preserved")

        // 5. Graceful degradation to emptyList() on empty/corrupt JSON without throwing
        val deeplyNested = "[".repeat(20) + "]".repeat(20)
        val corruptInputs = listOf(
            "",
            "   \n\t  ",
            "{}",
            "null",
            "123",
            "\"just a string\"",
            "[{\"package\":\"com.example.ok\"",
            "[{\"package\":\"com.example.ok\",\"shortcut_id\":\"\\x\"}]",
            "[{\"package\":\"com.example.ok\",\"shortcut_id\":\"a\u0001b\"}]",
            deeplyNested
        )
        for (badJson in corruptInputs) {
            checkEquals(emptyList<PinnedShortcutRecord>(), PinnedShortcutJsonCodec.decodeList(badJson), "graceful emptyList on corrupt JSON")
        }
    }
}

fun main() {
    val passed = ShortcutContractsTest.runAll()
    println("ShortcutContractsTest: PASSED ($passed assertions)")
}
