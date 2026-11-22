package com.dayline.app.data.db

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

class ConvertersTest {
    private val converters = Converters()

    @Test
    fun localDateRoundTrips() {
        val date = LocalDate.of(2026, 11, 22)
        assertEquals(date, converters.toLocalDate(converters.fromLocalDate(date)))
        assertNull(converters.toLocalDate(null))
    }

    @Test
    fun localTimeRoundTrips() {
        val time = LocalTime.of(23, 59, 30)
        assertEquals(time, converters.toLocalTime(converters.fromLocalTime(time)))
        assertNull(converters.toLocalTime(null))
    }

    @Test
    fun instantRoundTrips() {
        val instant = Instant.ofEpochMilli(1_760_000_000_123)
        assertEquals(instant, converters.toInstant(converters.fromInstant(instant)))
        assertNull(converters.toInstant(null))
    }
}
