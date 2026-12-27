package com.example

import com.example.data.DateRangeSpec
import com.example.data.LocalCalendarDate
import com.example.data.LocalMonthDay
import com.example.data.SeasonalDrawerEffect
import com.example.data.SeasonalEventManager
import com.example.data.SeasonalEventStore
import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

class SeasonalEventManagerTest {

  private class InMemorySeasonalEventStore : SeasonalEventStore {
    private val map = mutableMapOf<String, String>()

    override fun getLastShownDateKey(eventId: String): String? = map[eventId]

    override fun markShownDateKey(eventId: String, dateKey: String) {
      map[eventId] = dateKey
    }
  }

  @Test
  fun winterSnowDateBoundariesAreInclusive() {
    assertEquals(SeasonalDrawerEffect.NONE, SeasonalEventManager.activeDrawerEffect(LocalCalendarDate(2026, 12, 19)))
    assertEquals(SeasonalDrawerEffect.WINTER_SNOW, SeasonalEventManager.activeDrawerEffect(LocalCalendarDate(2026, 12, 20)))
    assertEquals(SeasonalDrawerEffect.WINTER_SNOW, SeasonalEventManager.activeDrawerEffect(LocalCalendarDate(2026, 12, 25)))
    assertEquals(SeasonalDrawerEffect.WINTER_SNOW, SeasonalEventManager.activeDrawerEffect(LocalCalendarDate(2026, 12, 30)))
    assertEquals(SeasonalDrawerEffect.NONE, SeasonalEventManager.activeDrawerEffect(LocalCalendarDate(2026, 12, 31)))
  }

  @Test
  fun springSakuraDateBoundariesAreInclusive() {
    assertEquals(SeasonalDrawerEffect.NONE, SeasonalEventManager.activeDrawerEffect(LocalCalendarDate(2027, 3, 24)))
    assertEquals(SeasonalDrawerEffect.SPRING_SAKURA, SeasonalEventManager.activeDrawerEffect(LocalCalendarDate(2027, 3, 25)))
    assertEquals(SeasonalDrawerEffect.SPRING_SAKURA, SeasonalEventManager.activeDrawerEffect(LocalCalendarDate(2027, 3, 31)))
    assertEquals(SeasonalDrawerEffect.SPRING_SAKURA, SeasonalEventManager.activeDrawerEffect(LocalCalendarDate(2027, 4, 1)))
    assertEquals(SeasonalDrawerEffect.NONE, SeasonalEventManager.activeDrawerEffect(LocalCalendarDate(2027, 4, 2)))
  }

  @Test
  fun dateRangeSupportsYearWrapAround() {
    val wrapRange =
      DateRangeSpec(
        start = LocalMonthDay(12, 28),
        end = LocalMonthDay(1, 3),
      )

    assertFalse(wrapRange.contains(LocalMonthDay(12, 27)))
    assertTrue(wrapRange.contains(LocalMonthDay(12, 28)))
    assertTrue(wrapRange.contains(LocalMonthDay(12, 31)))
    assertTrue(wrapRange.contains(LocalMonthDay(1, 1)))
    assertTrue(wrapRange.contains(LocalMonthDay(1, 3)))
    assertFalse(wrapRange.contains(LocalMonthDay(1, 4)))
  }

  @Test
  fun launchGreetingsFireOncePerDayAndRepeatNextYear() {
    val store = InMemorySeasonalEventStore()

    // Non-event dates do not trigger greetings
    assertNull(SeasonalEventManager.consumeLaunchGreeting(store, LocalCalendarDate(2026, 12, 24)))
    assertNull(SeasonalEventManager.consumeLaunchGreeting(store, LocalCalendarDate(2026, 12, 26)))
    assertNull(SeasonalEventManager.consumeLaunchGreeting(store, LocalCalendarDate(2027, 1, 2)))

    // Christmas 2026: first launch shows, second launch on same day suppresses
    val xmas2026First = SeasonalEventManager.consumeLaunchGreeting(store, LocalCalendarDate(2026, 12, 25))
    assertNotNull(xmas2026First)
    assertEquals("christmas", xmas2026First?.id)
    assertNull(SeasonalEventManager.consumeLaunchGreeting(store, LocalCalendarDate(2026, 12, 25)))

    // New Year 2027: first launch shows, second launch suppresses
    val ny2027First = SeasonalEventManager.consumeLaunchGreeting(store, LocalCalendarDate(2027, 1, 1))
    assertNotNull(ny2027First)
    assertEquals("new_year", ny2027First?.id)
    assertNull(SeasonalEventManager.consumeLaunchGreeting(store, LocalCalendarDate(2027, 1, 1)))

    // Christmas 2027: automatically fires again next year
    val xmas2027First = SeasonalEventManager.consumeLaunchGreeting(store, LocalCalendarDate(2027, 12, 25))
    assertNotNull(xmas2027First)
    assertEquals("christmas", xmas2027First?.id)

    // New Year 2028: automatically fires again next year
    val ny2028First = SeasonalEventManager.consumeLaunchGreeting(store, LocalCalendarDate(2028, 1, 1))
    assertNotNull(ny2028First)
    assertEquals("new_year", ny2028First?.id)
  }

  @Test
  fun calendarConversionUsesOneBasedMonth() {
    val cal = Calendar.getInstance().apply {
      set(2026, Calendar.DECEMBER, 25, 0, 0, 0)
    }
    val date = LocalCalendarDate.today(cal)
    assertEquals(2026, date.year)
    assertEquals(12, date.month)
    assertEquals(25, date.day)
    assertEquals("2026-12-25", date.toIsoKey())
  }
}
