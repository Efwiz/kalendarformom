package com.efwiz.kalendar

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.util.Locale

data class ScheduleAnchor(val date: LocalDate, val working: Boolean)

data class CalendarEvent(
    val id: Long = 0L,
    val title: String,
    val type: String = "Мероприятие",
    val startDate: LocalDate,
    val endDate: LocalDate = startDate,
    val startTime: String = "09:00",
    val endTime: String = "10:00",
    val allDay: Boolean = false,
    val repeat: String = "Никогда",
    val reminderMinutes: Int = 0,
    val melody: Boolean = false,
    val description: String = ""
) {
    fun occursOn(day: LocalDate): Boolean {
        if (day.isBefore(startDate)) return false
        return when (repeat) {
            "Каждый день" -> true
            "Каждую неделю" -> day.dayOfWeek == startDate.dayOfWeek
            "Каждый год" -> day.month == startDate.month && day.dayOfMonth == startDate.dayOfMonth
            else -> !day.isAfter(endDate)
        }
    }
}

class CalendarStore(context: Context) : SQLiteOpenHelper(context.applicationContext, "kalendar.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE events (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT NOT NULL,
                type TEXT NOT NULL,
                start_date TEXT NOT NULL,
                end_date TEXT NOT NULL,
                start_time TEXT NOT NULL,
                end_time TEXT NOT NULL,
                all_day INTEGER NOT NULL,
                repeat_mode TEXT NOT NULL,
                reminder_minutes INTEGER NOT NULL,
                melody INTEGER NOT NULL,
                description TEXT NOT NULL
            )"""
        )
        db.execSQL("CREATE TABLE day_overrides (day TEXT PRIMARY KEY NOT NULL, is_working INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE settings (key TEXT PRIMARY KEY NOT NULL, value TEXT NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun allEvents(): List<CalendarEvent> {
        val result = mutableListOf<CalendarEvent>()
        readableDatabase.rawQuery("SELECT * FROM events ORDER BY start_date, start_time", null).use { c ->
            while (c.moveToNext()) {
                result += CalendarEvent(
                    id = c.getLong(c.getColumnIndexOrThrow("id")),
                    title = c.getString(c.getColumnIndexOrThrow("title")),
                    type = c.getString(c.getColumnIndexOrThrow("type")),
                    startDate = LocalDate.parse(c.getString(c.getColumnIndexOrThrow("start_date"))),
                    endDate = LocalDate.parse(c.getString(c.getColumnIndexOrThrow("end_date"))),
                    startTime = c.getString(c.getColumnIndexOrThrow("start_time")),
                    endTime = c.getString(c.getColumnIndexOrThrow("end_time")),
                    allDay = c.getInt(c.getColumnIndexOrThrow("all_day")) == 1,
                    repeat = c.getString(c.getColumnIndexOrThrow("repeat_mode")),
                    reminderMinutes = c.getInt(c.getColumnIndexOrThrow("reminder_minutes")),
                    melody = c.getInt(c.getColumnIndexOrThrow("melody")) == 1,
                    description = c.getString(c.getColumnIndexOrThrow("description"))
                )
            }
        }
        return result
    }

    fun eventsOn(day: LocalDate): List<CalendarEvent> = allEvents().filter { it.occursOn(day) }

    fun saveEvent(event: CalendarEvent): CalendarEvent {
        val values = ContentValues().apply {
            put("title", event.title)
            put("type", event.type)
            put("start_date", event.startDate.toString())
            put("end_date", event.endDate.toString())
            put("start_time", event.startTime)
            put("end_time", event.endTime)
            put("all_day", if (event.allDay) 1 else 0)
            put("repeat_mode", event.repeat)
            put("reminder_minutes", event.reminderMinutes)
            put("melody", if (event.melody) 1 else 0)
            put("description", event.description)
        }
        val id = if (event.id == 0L) {
            writableDatabase.insertOrThrow("events", null, values)
        } else {
            writableDatabase.update("events", values, "id=?", arrayOf(event.id.toString()))
            event.id
        }
        return event.copy(id = id)
    }

    fun deleteEvent(id: Long) {
        writableDatabase.delete("events", "id=?", arrayOf(id.toString()))
    }

    fun anchor(): ScheduleAnchor {
        val date = getSetting("anchor_date")?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            ?: CalendarRules.BASE_ANCHOR
        val working = getSetting("anchor_working")?.toBooleanStrictOrNull() ?: true
        return ScheduleAnchor(date, working)
    }

    fun setAnchor(date: LocalDate, working: Boolean) {
        setSetting("anchor_date", date.toString())
        setSetting("anchor_working", working.toString())
    }

    fun soundsEnabled(): Boolean = getSetting("sounds")?.toBooleanStrictOrNull() ?: true
    fun setSoundsEnabled(enabled: Boolean) = setSetting("sounds", enabled.toString())

    private fun getSetting(key: String): String? =
        readableDatabase.rawQuery("SELECT value FROM settings WHERE key=?", arrayOf(key)).use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }

    private fun setSetting(key: String, value: String) {
        val values = ContentValues().apply {
            put("key", key)
            put("value", value)
        }
        writableDatabase.insertWithOnConflict("settings", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun overrides(): Map<LocalDate, Boolean> {
        val result = mutableMapOf<LocalDate, Boolean>()
        readableDatabase.rawQuery("SELECT day, is_working FROM day_overrides", null).use { c ->
            while (c.moveToNext()) {
                val date = runCatching { LocalDate.parse(c.getString(0)) }.getOrNull() ?: continue
                result[date] = c.getInt(1) == 1
            }
        }
        return result
    }

    fun setOverride(day: LocalDate, working: Boolean) {
        val values = ContentValues().apply {
            put("day", day.toString())
            put("is_working", if (working) 1 else 0)
        }
        writableDatabase.insertWithOnConflict("day_overrides", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun resetDay(day: LocalDate) {
        writableDatabase.delete("day_overrides", "day=?", arrayOf(day.toString()))
    }

    fun resetMonth(day: LocalDate) {
        val month = YearMonth.from(day)
        val start = month.atDay(1).toString()
        val end = month.atEndOfMonth().toString()
        writableDatabase.delete("day_overrides", "day>=? AND day<=?", arrayOf(start, end))
    }

    fun resetOverridesFrom(day: LocalDate) {
        writableDatabase.delete("day_overrides", "day>=?", arrayOf(day.toString()))
    }

    fun resetAllSchedule() {
        writableDatabase.delete("day_overrides", null, null)
        setAnchor(CalendarRules.BASE_ANCHOR, true)
    }

    fun invertWeek(monday: LocalDate, anchor: ScheduleAnchor, overrides: Map<LocalDate, Boolean>) {
        repeat(7) { index ->
            val day = monday.plusDays(index.toLong())
            setOverride(day, !CalendarRules.isWorking(day, anchor, overrides))
        }
    }

    fun setWeek(monday: LocalDate, working: Boolean) {
        repeat(7) { index -> setOverride(monday.plusDays(index.toLong()), working) }
    }
}

object CalendarRules {
    val BASE_ANCHOR: LocalDate = LocalDate.of(2027, 1, 1)

    fun isWorking(day: LocalDate, anchor: ScheduleAnchor, overrides: Map<LocalDate, Boolean>): Boolean {
        overrides[day]?.let { return it }
        // Repeating 14-day cycle, matching the complete January 2027 pattern:
        // WWW OO WW OOO WW OO, then repeat without gaps.
        // The anchor is 2027-01-01, the first day of the first 3-day work block.
        val offset = ChronoUnit.DAYS.between(anchor.date, day)
        val phase = Math.floorMod(offset, 14L).toInt()
        val cycleWorking = phase in 0..2 || phase in 5..6 || phase in 10..11
        return if (anchor.working) cycleWorking else !cycleWorking
    }

    fun holiday(day: LocalDate): String? {
        val fixed = when (day.monthValue to day.dayOfMonth) {
            1 to 1, 1 to 2 -> "Новый год"
            1 to 7 -> "Рождество Христово (православное)"
            3 to 8 -> "День женщин"
            5 to 1 -> "Праздник труда"
            5 to 9 -> "День Победы"
            7 to 3 -> "День Независимости Республики Беларусь"
            11 to 7 -> "День Октябрьской революции"
            12 to 25 -> "Рождество Христово (католическое)"
            12 to 31 -> "Канун Нового года"
            else -> null
        }
        if (fixed != null) return fixed
        return if (day == orthodoxEaster(day.year).plusDays(9)) "Радуница" else null
    }

    fun orthodoxEaster(year: Int): LocalDate {
        val a = year % 4
        val b = year % 7
        val c = year % 19
        val d = (19 * c + 15) % 30
        val e = (2 * a + 4 * b - d + 34) % 7
        val month = (d + e + 114) / 31
        val day = (d + e + 114) % 31 + 1
        val gregorianOffset = Math.floorDiv(year, 100) - Math.floorDiv(year, 400) - 2
        return LocalDate.of(year, month, day).plusDays(gregorianOffset.toLong())
    }
}

fun mondayOfWeek(day: LocalDate): LocalDate = day.minusDays((day.dayOfWeek.value - 1).toLong())

fun parseCalendarDate(text: String): LocalDate? {
    val clean = text.trim()
    return runCatching { LocalDate.parse(clean) }.getOrNull()
        ?: runCatching {
            val parts = clean.split('.', '/', '-')
            if (parts.size == 3 && parts[0].length <= 2) {
                LocalDate.of(parts[2].toInt(), parts[1].toInt(), parts[0].toInt())
            } else null
        }.getOrNull()
}

fun formatRussianDate(date: LocalDate): String {
    val day = date.dayOfMonth.toString().padStart(2, '0')
    val month = date.monthValue.toString().padStart(2, '0')
    return "$day.$month.${date.year}"
}

fun formatRussianWeekday(date: LocalDate): String =
    date.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, Locale("ru"))
        .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale("ru")) else it.toString() }
