package tomatorivera.syt.launcher

import java.time.Clock
import java.time.Instant
import java.time.ZoneId

/** The system clock whose zone is read from the phone each time, so a time zone change applies without a restart. */
object SystemZoneClock : Clock() {
    override fun getZone(): ZoneId = ZoneId.systemDefault()

    override fun withZone(zone: ZoneId): Clock = Clock.system(zone)

    override fun instant(): Instant = Instant.now()
}
