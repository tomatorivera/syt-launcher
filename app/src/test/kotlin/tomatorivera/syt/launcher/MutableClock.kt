package tomatorivera.syt.launcher

import java.time.Clock
import java.time.Instant
import java.time.ZoneId

/** A clock that tests move by hand, to be at the instant a slot starts or ends. Its zone is the default one, as in the app. */
class MutableClock(initial: Instant) : Clock() {
    @Volatile
    private var now: Instant = initial

    fun set(instant: Instant) {
        now = instant
    }

    override fun getZone(): ZoneId = ZoneId.systemDefault()

    override fun withZone(zone: ZoneId): Clock = Clock.fixed(now, zone)

    override fun instant(): Instant = now
}

/** Waits for [condition], which depends on work the app does in the background; fails with [message] if it never holds. */
fun awaitUntil(message: String, condition: () -> Boolean) {
    val deadline = System.currentTimeMillis() + TIMEOUT_MS
    while (!condition()) {
        if (System.currentTimeMillis() >= deadline) throw AssertionError("Timed out waiting for: $message")
        Thread.sleep(POLL_MS)
    }
}

private const val TIMEOUT_MS = 10_000L
private const val POLL_MS = 20L
