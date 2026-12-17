package app.routinity.ui.editor

import app.routinity.model.TodoId
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeadlineTest {
    private val losAngeles = ZoneId.of("America/Los_Angeles")

    @Test
    fun `a UTC calendar selection keeps the same date in both local zones`() {
        val selected = LocalDate.of(2026, 12, 21)
        val pickerMillis = Instant.parse("2026-12-21T00:00:00Z").toEpochMilli()
        assertEquals(pickerMillis, datePickerMillis(selected))
        for (zone in listOf(ZoneId.of("America/Los_Angeles"), ZoneId.of("Asia/Yekaterinburg"))) {
            val resolution = resolveDeadline(dateFromPicker(pickerMillis), LocalTime.of(1, 15), zone)
                as DeadlineSelection.Valid
            val instant = resolution.instant
            assertEquals(selected, instant.atZone(zone).toLocalDate())
            assertEquals(LocalTime.of(1, 15), instant.atZone(zone).toLocalTime())
        }
    }

    @Test
    fun `date only uses the last millisecond even on a short day`() {
        val date = LocalDate.of(2026, 3, 8)
        val selected = resolveDeadline(date, null, losAngeles) as DeadlineSelection.Valid
        val instant = selected.instant
        assertEquals(Instant.parse("2026-03-09T06:59:59.999Z"), instant)
        assertEquals(date, instant.atZone(losAngeles).toLocalDate())
        assertEquals(date.plusDays(1), instant.plusMillis(1).atZone(losAngeles).toLocalDate())
    }

    @Test
    fun `spring gap rejects the entered time and allows a valid time on the same day`() {
        val date = LocalDate.of(2026, 3, 8)
        assertEquals(DeadlineSelection.Invalid.TIME_GAP, resolveDeadline(date, LocalTime.of(2, 30), losAngeles))
        val valid = resolveDeadline(date, LocalTime.of(3, 30), losAngeles) as DeadlineSelection.Valid
        assertEquals(Instant.parse("2026-03-08T10:30:00Z"), valid.instant)
    }

    @Test
    fun `new autumn overlap uses the first occurrence and reports its offset`() {
        val result = resolveDeadline(LocalDate.of(2026, 11, 1), LocalTime.of(1, 30), losAngeles)
            as DeadlineSelection.Valid
        assertEquals(Instant.parse("2026-11-01T08:30:00Z"), result.instant)
        assertEquals(ZoneOffset.ofHours(-7), result.overlapOffset)
        assertEquals(false, result.keepsExistingTime)
    }

    @Test
    fun `confirming the later autumn occurrence keeps the existing instant and offset`() {
        val original = Instant.parse("2026-11-01T09:30:00Z")
        val draft = draftWithDeadline(original)
        val clockSelection = draft.selectTime(LocalTime.of(1, 30), losAngeles) as DeadlineSelection.Valid
        val dateSelection = draft.selectDate(LocalDate.of(2026, 11, 1), losAngeles) as DeadlineSelection.Valid
        assertEquals(original, clockSelection.instant)
        assertEquals(original, dateSelection.instant)
        assertEquals(ZoneOffset.ofHours(-8), clockSelection.overlapOffset)
        assertTrue(clockSelection.keepsExistingTime)
        assertEquals(draft, draft.withDeadline(clockSelection))
    }

    @Test
    fun `Apia skipped date is rejected with or without a time`() {
        val date = dateFromPicker(datePickerMillis(LocalDate.of(2011, 12, 30)))
        val zone = ZoneId.of("Pacific/Apia")
        assertEquals(DeadlineSelection.Invalid.SKIPPED_DATE, resolveDeadline(date, null, zone))
        assertEquals(DeadlineSelection.Invalid.SKIPPED_DATE, resolveDeadline(date, LocalTime.NOON, zone))
    }

    @Test
    fun `confirming an unchanged time keeps seconds and millis but a new minute changes the instant`() {
        val original = Instant.parse("2026-12-21T09:30:45.123Z")
        val draft = draftWithDeadline(original)
        val unchanged = draft.selectTime(LocalTime.of(1, 30), losAngeles) as DeadlineSelection.Valid
        val changed = draft.selectTime(LocalTime.of(1, 31), losAngeles) as DeadlineSelection.Valid
        assertEquals(original, unchanged.instant)
        assertEquals(Instant.parse("2026-12-21T09:31:00Z"), changed.instant)
    }

    private fun draftWithDeadline(instant: Instant) =
        TaskDraft(TodoId(UUID.randomUUID()), deadlineMillis = instant.toEpochMilli(), hasTime = true)
}
