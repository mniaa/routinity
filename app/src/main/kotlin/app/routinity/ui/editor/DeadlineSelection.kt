package app.routinity.ui.editor

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

internal sealed interface DeadlineSelection {
    data class Valid(
        val instant: Instant,
        val hasTime: Boolean,
        val overlapOffset: ZoneOffset? = null,
        val keepsExistingTime: Boolean = false,
    ) : DeadlineSelection

    enum class Invalid : DeadlineSelection { SKIPPED_DATE, TIME_GAP, OUT_OF_RANGE }
}

internal fun datePickerMillis(date: LocalDate): Long =
    date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

internal fun dateFromPicker(millis: Long): LocalDate =
    Instant.ofEpochMilli(millis).atOffset(ZoneOffset.UTC).toLocalDate()

internal fun resolveDeadline(
    date: LocalDate,
    time: LocalTime?,
    zone: ZoneId,
    previous: ZonedDateTime? = null,
): DeadlineSelection {
    if (date.atStartOfDay(zone).toLocalDate() != date) return DeadlineSelection.Invalid.SKIPPED_DATE
    if (time == null) {
        return checkedDeadline(date.plusDays(1).atStartOfDay(zone).toInstant().minusMillis(1), hasTime = false)
    }

    val local = date.atTime(time)
    val offsets = zone.rules.getValidOffsets(local)
    val earlier = offsets.firstOrNull() ?: return DeadlineSelection.Invalid.TIME_GAP
    // The clock picker edits hours and minutes. An unchanged selection keeps the full instant.
    val unchanged = previous?.takeIf {
        it.toLocalDateTime().truncatedTo(ChronoUnit.MINUTES) == local.truncatedTo(ChronoUnit.MINUTES) &&
            it.offset in offsets
    }
    val offset = unchanged?.offset ?: earlier
    return checkedDeadline(
        instant = unchanged?.toInstant() ?: local.toInstant(offset),
        hasTime = true,
        overlapOffset = offset.takeIf { offsets.size > 1 },
        keepsExistingTime = unchanged != null,
    )
}

private val deadlineRange = Instant.ofEpochMilli(Long.MIN_VALUE)..Instant.ofEpochMilli(Long.MAX_VALUE)

private fun checkedDeadline(
    instant: Instant,
    hasTime: Boolean,
    overlapOffset: ZoneOffset? = null,
    keepsExistingTime: Boolean = false,
): DeadlineSelection =
    if (instant in deadlineRange) DeadlineSelection.Valid(instant, hasTime, overlapOffset, keepsExistingTime)
    else DeadlineSelection.Invalid.OUT_OF_RANGE
