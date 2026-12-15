package com.example

import com.atoncode.app.core.time.BucketGroup
import com.atoncode.app.core.time.RelativeDayBucket
import com.atoncode.app.core.time.RelativeDayBuckets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

/**
 * Unit tests for the pure drawer chat-grouping logic (v2 STEP 4, part 4a).
 *
 * All cases run on the JVM with an explicit [TimeZone], so they never depend on
 * the machine's locale, clock or DST rules.
 */
class RelativeDayBucketTest {

    private val utc = TimeZone.getTimeZone("UTC")

    /** Local wall-clock instant in [zone] as epoch millis. */
    private fun at(
        zone: TimeZone,
        year: Int,
        month: Int,
        day: Int,
        hour: Int,
        minute: Int
    ): Long {
        val calendar = Calendar.getInstance(zone)
        calendar.clear()
        calendar.set(year, month - 1, day, hour, minute, 0)
        calendar.set(Calendar.MILLISECOND, 0)
        return calendar.timeInMillis
    }

    @Test
    fun bucketFor_dayBoundaryAtMidnight() {
        val now = at(utc, 2026, 12, 15, 0, 0)
        // One millisecond before midnight belongs to the previous day.
        assertEquals(
            RelativeDayBucket.YESTERDAY,
            RelativeDayBuckets.bucketFor(at(utc, 2026, 12, 14, 23, 59), now, utc)
        )
        // The very first instant of today is TODAY (boundary is inclusive).
        assertEquals(
            RelativeDayBucket.TODAY,
            RelativeDayBuckets.bucketFor(at(utc, 2026, 12, 15, 0, 0), now, utc)
        )
        // Midnight of yesterday is a full day behind.
        assertEquals(
            RelativeDayBucket.YESTERDAY,
            RelativeDayBuckets.bucketFor(at(utc, 2026, 12, 14, 0, 0), now, utc)
        )
    }

    @Test
    fun bucketFor_sameDayDifferentHours_isAlwaysToday() {
        val now = at(utc, 2026, 12, 15, 12, 0)
        assertEquals(
            RelativeDayBucket.TODAY,
            RelativeDayBuckets.bucketFor(at(utc, 2026, 12, 15, 0, 1), now, utc)
        )
        assertEquals(
            RelativeDayBucket.TODAY,
            RelativeDayBuckets.bucketFor(at(utc, 2026, 12, 15, 23, 59), now, utc)
        )
    }

    @Test
    fun bucketFor_futureTimestampsAreToday_clockSkew() {
        val now = at(utc, 2026, 12, 15, 12, 0)
        // A few minutes into the future (device clock skew) must not vanish.
        assertEquals(
            RelativeDayBucket.TODAY,
            RelativeDayBuckets.bucketFor(now + 60_000L, now, utc)
        )
        // Even days into the future are clamped to TODAY rather than a new bucket.
        val threeDaysAhead = at(utc, 2026, 12, 18, 12, 0)
        assertEquals(
            RelativeDayBucket.TODAY,
            RelativeDayBuckets.bucketFor(threeDaysAhead, now, utc)
        )
    }

    @Test
    fun bucketFor_exactlySevenDays_isPreviousSeven_eightIsOlder() {
        val now = at(utc, 2026, 12, 15, 12, 0)
        // 2 days back is still inside "previous 7 days".
        assertEquals(
            RelativeDayBucket.PREVIOUS_7_DAYS,
            RelativeDayBuckets.bucketFor(at(utc, 2026, 12, 13, 12, 0), now, utc)
        )
        // Exactly 7 days back is the inclusive edge.
        assertEquals(
            RelativeDayBucket.PREVIOUS_7_DAYS,
            RelativeDayBuckets.bucketFor(at(utc, 2026, 12, 8, 12, 0), now, utc)
        )
        // 8 days back falls out of the window.
        assertEquals(
            RelativeDayBucket.OLDER,
            RelativeDayBuckets.bucketFor(at(utc, 2026, 12, 7, 12, 0), now, utc)
        )
    }

    @Test
    fun bucketFor_dstSpringForwardDayIsOneDay() {
        // New York springs forward on 2026-03-08 (02:00 -> 03:00): that local day
        // is only 23 hours long. A naive millis / 86_400_000 would report 0 days
        // and label yesterday's chat "Today"; the calendar-based logic must not.
        val zone = TimeZone.getTimeZone("America/New_York")
        val yesterday = at(zone, 2026, 3, 8, 0, 30)
        val now = at(zone, 2026, 3, 9, 0, 30)
        assertTrue("expected a 23-hour wall-clock gap", now - yesterday == 23L * 60L * 60L * 1000L)
        assertEquals(
            RelativeDayBucket.YESTERDAY,
            RelativeDayBuckets.bucketFor(yesterday, now, zone)
        )
    }

    @Test
    fun bucketFor_dstFallBackDayIsStillOneDay() {
        // New York falls back on 2026-11-01 (02:00 -> 01:00): a 25-hour day.
        val zone = TimeZone.getTimeZone("America/New_York")
        val yesterday = at(zone, 2026, 11, 1, 0, 30)
        val now = at(zone, 2026, 11, 2, 0, 30)
        assertTrue("expected a 25-hour wall-clock gap", now - yesterday == 25L * 60L * 60L * 1000L)
        assertEquals(
            RelativeDayBucket.YESTERDAY,
            RelativeDayBuckets.bucketFor(yesterday, now, zone)
        )
    }

    @Test
    fun group_emptyListHasNoBuckets() {
        val groups = RelativeDayBuckets.group<String>(
            items = emptyList(),
            now = at(utc, 2026, 12, 15, 12, 0),
            zone = utc,
            updatedAtOf = { 0L }
        )
        assertTrue(groups.isEmpty())
    }

    @Test
    fun group_ordersBucketsNewestFirst_dropsEmptyAndKeepsInputOrder() {
        val now = at(utc, 2026, 12, 15, 12, 0)
        // Deliberately unsorted: two today, one yesterday, one old. No "previous
        // 7 days" item, so that bucket must be absent.
        val items = listOf(
            "older" to at(utc, 2026, 11, 1, 9, 0),
            "today-a" to at(utc, 2026, 12, 15, 8, 0),
            "yesterday" to at(utc, 2026, 12, 14, 20, 0),
            "today-b" to at(utc, 2026, 12, 15, 9, 0)
        )
        val groups: List<BucketGroup<Pair<String, Long>>> = RelativeDayBuckets.group(
            items = items,
            now = now,
            zone = utc,
            updatedAtOf = { it.second }
        )
        assertEquals(3, groups.size)
        assertEquals(RelativeDayBucket.TODAY, groups[0].bucket)
        assertEquals(listOf("today-a", "today-b"), groups[0].items.map { it.first })
        assertEquals(RelativeDayBucket.YESTERDAY, groups[1].bucket)
        assertEquals(listOf("yesterday"), groups[1].items.map { it.first })
        assertEquals(RelativeDayBucket.OLDER, groups[2].bucket)
        assertEquals(listOf("older"), groups[2].items.map { it.first })
    }
}
