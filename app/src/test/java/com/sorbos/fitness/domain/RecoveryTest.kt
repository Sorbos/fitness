package com.sorbos.fitness.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class RecoveryTest {
    private val zone = ZoneId.of("Europe/Stockholm")
    private fun at(day: Int, h: Int, m: Int = 0) = LocalDateTime.of(2026, 12, day, h, m).atZone(zone).toInstant()

    @Test fun `sleep counts on the wake-up day, minus awake stages`() {
        val night = SleepSpan(at(13, 23), at(14, 7), awake = listOf(at(14, 3) to at(14, 3, 20)))
        val map = Recovery.sleepByDay(listOf(night), zone)
        assertEquals(mapOf(LocalDate.of(2026, 12, 14) to 8 * 60 - 20), map)
    }

    @Test fun `a nap adds to the day, a duplicate night from another app does not`() {
        val watch = SleepSpan(at(13, 23), at(14, 7))
        val phone = SleepSpan(at(13, 23, 30), at(14, 6, 50))
        val nap = SleepSpan(at(14, 14), at(14, 14, 30))
        assertEquals(8 * 60 + 30, Recovery.sleepByDay(listOf(phone, watch, nap), zone)[LocalDate.of(2026, 12, 14)])
    }

    @Test fun `combine drops empty days and zero steps`() {
        val d1 = LocalDate.of(2026, 12, 1)
        val d2 = d1.plusDays(1)
        val rows = Recovery.combine(mapOf(d2 to 400), mapOf(d2 to 52), emptyMap(), mapOf(d1 to 0L, d2 to 8000L))
        assertEquals(listOf(DayHealth(d2, 400, 52, null, 8000)), rows)
    }

    @Test fun `summary compares today with the median of the 14 days before`() {
        val today = LocalDate.of(2026, 12, 15)
        val days = (1..14).map { DayHealth(today.minusDays(it.toLong()), sleepMin = 420 + it, restingHr = 50 + it % 3, steps = 9000L + it) } +
            DayHealth(today, sleepMin = 330, restingHr = 58)
        val s = Recovery.summary(days, today)!!
        assertEquals(330, s.today.sleepMin)
        assertEquals(428, s.sleepUsualMin) // median of 421..434 = 427.5, rounded half up
        assertEquals(51, s.restingHrUsual)
        assertEquals(9001L, s.stepsYesterday)
        assertNull(s.hrvUsual)
    }

    @Test fun `no summary without data`() {
        assertNull(Recovery.summary(emptyList(), LocalDate.of(2026, 12, 15)))
    }

    @Test fun `context export includes recovery only when connected`() {
        val today = LocalDate.of(2026, 12, 15)
        val base = ContextInput(today, null, null, null, null, emptyList(), emptyMap(), emptyList(), null)
        assertTrue("## Recovery" !in ContextExport.build(base))
        val text = ContextExport.build(
            base.copy(
                health = (0..5).map { DayHealth(today.minusDays(it.toLong()), sleepMin = 440, restingHr = 52, hrvMs = 47.6, steps = 9000) },
            ),
        )
        assertTrue(text, "## Recovery (watch via Health Connect, last 14 days)" in text)
        assertTrue(text, "Usual (14-day median): sleep 7 h 20 · resting HR 52 · HRV 48 ms" in text)
        assertTrue(text, "12-15: sleep 7 h 20 · RHR 52 · HRV 48 ms · steps 9000 (so far)" in text)
    }
}
