package com.efwiz.kalendar

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class CalendarRulesTest {
    @Test
    fun anchorMatchesCompleteDecemberAndJanuarySchedule() {
        val anchor = ScheduleAnchor(LocalDate.of(2027, 1, 1), true)
        val overrides = emptyMap<LocalDate, Boolean>()

        // December 30-31 are off; January follows the user's exact sequence.
        val expected = listOf(
            false, false, // Dec 30-31
            true, true, true, // Jan 1-3
            false, false, // Jan 4-5
            true, true, // Jan 6-7
            false, false, false, // Jan 8-10
            true, true, // Jan 11-12
            false, false, // Jan 13-14
            true, true, true, // Jan 15-17
            false, false, // Jan 18-19
            true, true, // Jan 20-21
            false, false, false, // Jan 22-24
            true, true, // Jan 25-26
            false, false, // Jan 27-28
            true, true, true // Jan 29-31
        )
        expected.forEachIndexed { index, working ->
            val day = LocalDate.of(2026, 12, 30).plusDays(index.toLong())
            assertTrue("Unexpected schedule for $day", CalendarRules.isWorking(day, anchor, overrides) == working)
        }
    }

    @Test
    fun cycleRepeatsEveryFourteenDaysAndManualOverrideHasPriority() {
        val anchor = ScheduleAnchor(LocalDate.of(2027, 1, 1), true)
        val overrides = mapOf(LocalDate.of(2027, 1, 3) to false)

        assertFalse(CalendarRules.isWorking(LocalDate.of(2027, 1, 3), anchor, overrides))
        assertTrue(CalendarRules.isWorking(LocalDate.of(2027, 1, 3), anchor, emptyMap()))
        assertTrue(CalendarRules.isWorking(LocalDate.of(2027, 1, 15), anchor, emptyMap()))
        assertTrue(CalendarRules.isWorking(LocalDate.of(2027, 1, 29), anchor, emptyMap()))
        assertFalse(CalendarRules.isWorking(LocalDate.of(2027, 1, 4), anchor, emptyMap()))
        assertFalse(CalendarRules.isWorking(LocalDate.of(2027, 1, 18), anchor, emptyMap()))
    }

    @Test
    fun radunitsaIsNineDaysAfterOrthodoxEaster() {
        val easter = CalendarRules.orthodoxEaster(2027)
        assertTrue(CalendarRules.holiday(easter.plusDays(9)) == "Радуница")
    }
}
