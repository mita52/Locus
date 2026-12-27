package com.example.data

import android.content.Context
import androidx.annotation.StringRes
import com.example.R
import java.util.Calendar
import java.util.Locale

data class LocalMonthDay(
  val month: Int,
  val day: Int,
) : Comparable<LocalMonthDay> {
  init {
    require(month in 1..12) { "month must be in 1..12, was $month" }
    require(day in 1..31) { "day must be in 1..31, was $day" }
  }

  private val sortKey: Int
    get() = month * 100 + day

  override fun compareTo(other: LocalMonthDay): Int = sortKey.compareTo(other.sortKey)
}

data class LocalCalendarDate(
  val year: Int,
  val month: Int,
  val day: Int,
) {
  fun toMonthDay(): LocalMonthDay = LocalMonthDay(month = month, day = day)

  fun toIsoKey(): String = String.format(Locale.ROOT, "%04d-%02d-%02d", year, month, day)

  companion object {
    fun today(calendar: Calendar = Calendar.getInstance()): LocalCalendarDate =
      LocalCalendarDate(
        year = calendar.get(Calendar.YEAR),
        month = calendar.get(Calendar.MONTH) + 1,
        day = calendar.get(Calendar.DAY_OF_MONTH),
      )
  }
}

/**
 * Inclusive calendar date range supporting both same-year ranges (e.g. Mar 25 - Apr 1)
 * and year-wrapping ranges (e.g. Dec 28 - Jan 3).
 */
data class DateRangeSpec(
  val start: LocalMonthDay,
  val end: LocalMonthDay,
) {
  fun contains(date: LocalMonthDay): Boolean =
    if (start <= end) {
      date in start..end
    } else {
      date >= start || date <= end
    }
}

enum class SeasonalDrawerEffect {
  NONE,
  WINTER_SNOW,
  SPRING_SAKURA,
}

data class DrawerEffectEvent(
  val id: String,
  val effect: SeasonalDrawerEffect,
  val range: DateRangeSpec,
)

data class LaunchGreetingEvent(
  val id: String,
  val date: LocalMonthDay,
  @StringRes val messageResId: Int,
)

interface SeasonalEventStore {
  fun getLastShownDateKey(eventId: String): String?

  fun markShownDateKey(eventId: String, dateKey: String)
}

class SharedPreferencesSeasonalEventStore(context: Context) : SeasonalEventStore {
  private val prefs =
    context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  override fun getLastShownDateKey(eventId: String): String? =
    prefs.getString(keyFor(eventId), null)

  override fun markShownDateKey(eventId: String, dateKey: String) {
    prefs.edit().putString(keyFor(eventId), dateKey).apply()
  }

  private fun keyFor(eventId: String): String = "shown_$eventId"

  companion object {
    private const val PREFS_NAME = "locus_seasonal_events"
  }
}

/**
 * Central registry and date evaluator for all Locus seasonal events.
 * Add or adjust event periods here without touching UI or Activity code.
 */
object SeasonalEventManager {
  val drawerEffects: List<DrawerEffectEvent> =
    listOf(
      DrawerEffectEvent(
        id = "winter_snow",
        effect = SeasonalDrawerEffect.WINTER_SNOW,
        range = DateRangeSpec(
          start = LocalMonthDay(month = 12, day = 20),
          end = LocalMonthDay(month = 12, day = 30),
        ),
      ),
      DrawerEffectEvent(
        id = "spring_sakura",
        effect = SeasonalDrawerEffect.SPRING_SAKURA,
        range = DateRangeSpec(
          start = LocalMonthDay(month = 3, day = 25),
          end = LocalMonthDay(month = 4, day = 1),
        ),
      ),
    )

  val launchGreetings: List<LaunchGreetingEvent> =
    listOf(
      LaunchGreetingEvent(
        id = "new_year",
        date = LocalMonthDay(month = 1, day = 1),
        messageResId = R.string.seasonal_greeting_new_year,
      ),
      LaunchGreetingEvent(
        id = "christmas",
        date = LocalMonthDay(month = 12, day = 25),
        messageResId = R.string.seasonal_greeting_christmas,
      ),
    )

  fun activeDrawerEffect(
    date: LocalCalendarDate = LocalCalendarDate.today(),
    events: List<DrawerEffectEvent> = drawerEffects,
  ): SeasonalDrawerEffect {
    val monthDay = date.toMonthDay()
    return events.firstOrNull { it.range.contains(monthDay) }?.effect ?: SeasonalDrawerEffect.NONE
  }

  fun activeLaunchGreeting(
    date: LocalCalendarDate = LocalCalendarDate.today(),
    events: List<LaunchGreetingEvent> = launchGreetings,
  ): LaunchGreetingEvent? {
    val monthDay = date.toMonthDay()
    return events.firstOrNull { it.date == monthDay }
  }

  /**
   * Returns today's launch greeting and persists its date key if it has not been shown yet today.
   * Because the persisted key includes the calendar year (yyyy-MM-dd), events automatically
   * fire again each year without requiring manual resets.
   */
  fun consumeLaunchGreeting(
    store: SeasonalEventStore,
    date: LocalCalendarDate = LocalCalendarDate.today(),
    events: List<LaunchGreetingEvent> = launchGreetings,
  ): LaunchGreetingEvent? {
    val event = activeLaunchGreeting(date, events) ?: return null
    val todayKey = date.toIsoKey()
    if (store.getLastShownDateKey(event.id) == todayKey) {
      return null
    }
    store.markShownDateKey(event.id, todayKey)
    return event
  }
}
