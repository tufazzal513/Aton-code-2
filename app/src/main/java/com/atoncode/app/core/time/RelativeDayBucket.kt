package com.atoncode.app.core.time

import java.util.Calendar
import java.util.TimeZone

/**
 * Relative day buckets for the drawer chat list (v2 STEP 4, part 4a).
 *
 * Deliberately plain Java (`java.util.Calendar`) rather than
 * `android.text.format.DateUtils`: this file must run in a **plain JVM unit
 * test**, and the Android date helper is not available there. Day boundaries
 * are derived from the calendar year/month/day fields, so a DST day (23 or 25
 * hours long) still counts as exactly one day.
 */
enum class RelativeDayBucket {
    TODAY,
    YESTERDAY,
    PREVIOUS_7_DAYS,
    OLDER
}

/** A non-empty [bucket] with its [items] kept in their original order. */
data class BucketGroup<T>(
    val bucket: RelativeDayBucket,
    val items: List<T>
)

/**
 * Pure, Android-free bucketing helpers. No composable state, no `DateUtils`,
 * no side effects — everything is a function of its arguments, which is what
 * makes the drawer grouping testable on the JVM.
 */
object RelativeDayBuckets {

    /** Display order, newest first. */
    val ordered: List<RelativeDayBucket> = listOf(
        RelativeDayBucket.TODAY,
        RelativeDayBucket.YESTERDAY,
        RelativeDayBucket.PREVIOUS_7_DAYS,
        RelativeDayBucket.OLDER
    )

    /**
     * Classifies [timestamp] (epoch millis) relative to [now] (epoch millis) in
     * [zone]:
     *
     * - same local day as [now], **or later** (future / clock skew) → [TODAY]
     * - 1 day earlier → [YESTERDAY]
     * - 2–7 days earlier → [PREVIOUS_7_DAYS]
     * - 8+ days earlier → [OLDER]
     */
    fun bucketFor(
        timestamp: Long,
        now: Long,
        zone: TimeZone = TimeZone.getDefault()
    ): RelativeDayBucket {
        val days = daysBetween(timestamp, now, zone)
        return when {
            days <= 0L -> RelativeDayBucket.TODAY
            days == 1L -> RelativeDayBucket.YESTERDAY
            days <= 7L -> RelativeDayBucket.PREVIOUS_7_DAYS
            else -> RelativeDayBucket.OLDER
        }
    }

    /**
     * Whole local days from the start of [timestamp]'s day to the start of
     * [now]'s day. Negative when [timestamp] is later than [now].
     */
    fun daysBetween(
        timestamp: Long,
        now: Long,
        zone: TimeZone = TimeZone.getDefault()
    ): Long = localDayNumber(now, zone) - localDayNumber(timestamp, zone)

    /**
     * Groups [items] into [ordered] buckets using [updatedAtOf], dropping empty
     * buckets and preserving the input order inside each bucket. An empty input
     * yields an empty result (so the caller can render its own empty state).
     */
    fun <T> group(
        items: List<T>,
        now: Long,
        zone: TimeZone = TimeZone.getDefault(),
        updatedAtOf: (T) -> Long
    ): List<BucketGroup<T>> {
        if (items.isEmpty()) return emptyList()
        val byBucket = LinkedHashMap<RelativeDayBucket, MutableList<T>>()
        for (item in items) {
            val bucket = bucketFor(updatedAtOf(item), now, zone)
            byBucket.getOrPut(bucket) { mutableListOf() }.add(item)
        }
        return ordered.mapNotNull { bucket ->
            byBucket[bucket]?.let { BucketGroup(bucket, it.toList()) }
        }
    }

    /** Continuous day number for the calendar date of [epochMillis] in [zone]. */
    private fun localDayNumber(epochMillis: Long, zone: TimeZone): Long {
        val calendar = Calendar.getInstance(zone)
        calendar.timeInMillis = epochMillis
        return epochDay(
            calendar.get(Calendar.YEAR),
            calendar.get(Calendar.MONTH),
            calendar.get(Calendar.DAY_OF_MONTH)
        )
    }

    /**
     * Howard Hinnant's `days_from_civil`: a DST-proof day count from the
     * (year, 0-based month, day-of-month) calendar fields. Pure integer maths,
     * so it is identical at every time of day and on every platform.
     */
    private fun epochDay(year: Int, month0: Int, dayOfMonth: Int): Long {
        val y = if (month0 <= 1) year - 1 else year
        val era = (if (y >= 0) y else y - 399) / 400
        val yearOfEra = y - era * 400
        val monthPrime = (month0 + 10) % 12
        val dayOfYear = (153 * monthPrime + 2) / 5 + dayOfMonth - 1
        val dayOfEra = yearOfEra * 365 + yearOfEra / 4 - yearOfEra / 100 + dayOfYear
        return era.toLong() * 146097L + dayOfEra.toLong() - 719468L
    }
}
