package com.dayline.app

import java.time.Clock
import java.time.Instant
import java.time.ZoneId

/**
 * The wall clock in the device's *current* time zone. Unlike [Clock.systemDefaultZone], which fixes the zone
 * when it is created, this reads the zone on every use so a time-zone change is picked up.
 */
object DeviceClock : Clock() {
    override fun getZone(): ZoneId = ZoneId.systemDefault()

    override fun withZone(zone: ZoneId): Clock = system(zone)

    override fun instant(): Instant = Instant.now()
}
