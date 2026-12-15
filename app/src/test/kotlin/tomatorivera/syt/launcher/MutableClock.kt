package tomatorivera.syt.launcher

import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/** A clock that tests move by hand, to be at the instant a slot starts or ends. */
class MutableClock(initial: Instant, private val zone: ZoneId = ZoneOffset.UTC) : Clock() {
    @Volatile
    private var now: Instant = initial

    fun set(instant: Instant) {
        now = instant
    }

    override fun getZone(): ZoneId = zone

    override fun withZone(zone: ZoneId): Clock = MutableClock(now, zone)

    override fun instant(): Instant = now
}

/** Waits for [condition], which depends on work the app does in the background, for at most [TIMEOUT_MS]. */
fun awaitUntil(condition: () -> Boolean) {
    val deadline = System.currentTimeMillis() + TIMEOUT_MS
    while (!condition() && System.currentTimeMillis() < deadline) Thread.sleep(POLL_MS)
}

private const val TIMEOUT_MS = 10_000L
private const val POLL_MS = 20L
