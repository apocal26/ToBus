package com.tobus.data.model

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * Every GTT time (stop board, timetable, alert window, notice date) is a Turin time, wherever the phone is.
 * Never use the phone's default zone for them: abroad, the same bus would show two different clocks.
 * Only logs and crash reports follow the phone.
 */
val TurinTimeZone: TimeZone get() = TimeZone.getTimeZone("Europe/Rome") // a new copy each time: TimeZone is mutable

fun turinCalendar(epochMillis: Long): Calendar =
    Calendar.getInstance(TurinTimeZone).apply { timeInMillis = epochMillis }

/** `HH:mm` in Turin. Not thread-safe, like every SimpleDateFormat: do not share it between threads. */
fun turinClockFormat(): SimpleDateFormat =
    SimpleDateFormat("HH:mm", Locale.ITALY).apply { timeZone = TurinTimeZone }
