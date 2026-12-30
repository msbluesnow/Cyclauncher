package dev.msbs.cyclauncher

import dev.msbs.cyclauncher.seasonal.SeasonalWinterPrefs
import java.time.Instant
import java.util.TimeZone

/** JVM contract tests. Each timestamp is an absolute instant, evaluated in the device zone. */
fun main() {
    val previous = TimeZone.getDefault()
    fun expect(iso: String, expected: Boolean) {
        val active = SeasonalWinterPrefs.isWithinSeasonalWindow(Instant.parse(iso).toEpochMilli())
        check(active == expected) { "$iso in ${TimeZone.getDefault().id}: expected $expected" }
        check(SeasonalWinterPrefs.shouldShowHomeSnowflake(isHidden = false, winterActive = active) == expected)
        check(!SeasonalWinterPrefs.shouldShowHomeSnowflake(isHidden = true, winterActive = active))
    }

    try {
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Moscow"))
        expect("2026-11-30T20:59:59.999Z", false)
        expect("2026-11-30T21:00:00Z", true)
        expect("2026-12-31T20:59:59.999Z", true)
        expect("2026-12-31T21:00:00Z", true)
        expect("2027-01-14T20:59:59.999Z", true)
        expect("2027-01-14T21:00:00Z", false)
        expect("2027-02-01T00:00:00Z", false)
        expect("2027-11-30T21:00:00Z", true)

        // Same instant as the Moscow cutoff, still January 14 in UTC.
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        expect("2027-01-14T21:00:00Z", true)
        expect("2027-01-15T00:00:00Z", false)
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Moscow"))
        expect("2027-01-14T21:00:00Z", false)
    } finally {
        TimeZone.setDefault(previous)
    }
    println("WinterSeasonTest: PASSED")
}
