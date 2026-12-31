package com.efwiz.kalendar

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class CalendarRulesTest {
    @Test
    fun anchorMatchesRequestedDecemberAndJanuaryDays() {
        val anchor = ScheduleAnchor(LocalDate.of(2027, 1, 1), true)
        val overrides = emptyMap<LocalDate, Boolean>()
        assertFalse(CalendarRules.isWorking(LocalDate.of(2026, 12, 30), anchor, overrides))
        assertFalse(CalendarRules.isWorking(LocalDate.of(2026, 12, 31), anchor, overrides))
        assertTrue(CalendarRules.isWorking(LocalDate.of(2027, 1, 1), anchor, overrides))
        assertTrue(CalendarRules.isWorking(LocalDate.of(2027, 1, 2), anchor, overrides))
        assertFalse(CalendarRules.isWorking(LocalDate.of(2027, 1, 3), anchor, overrides))
        assertFalse(CalendarRules.isWorking(LocalDate.of(2027, 1, 4), anchor, overrides))
    }

    @Test
    fun manualOverrideHasPriorityAndCycleRepeatsEveryFourDays() {
        val anchor = ScheduleAnchor(LocalDate.of(2027, 1, 1), true)
        val overrides = mapOf(LocalDate.of(2027, 1, 3) to true)
        assertTrue(CalendarRules.isWorking(LocalDate.of(2027, 1, 3), anchor, overrides))
        assertTrue(CalendarRules.isWorking(LocalDate.of(2027, 1, 5), anchor, emptyMap()))
        assertFalse(CalendarRules.isWorking(LocalDate.of(2027, 1, 7), anchor, emptyMap()))
    }

    @Test
    fun radunitsaIsNineDaysAfterOrthodoxEaster() {
        val easter = CalendarRules.orthodoxEaster(2027)
        assertTrue(CalendarRules.holiday(easter.plusDays(9)) == "Радуница")
    }
}
