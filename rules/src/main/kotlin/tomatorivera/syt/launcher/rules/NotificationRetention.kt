package tomatorivera.syt.launcher.rules

import java.time.Duration
import java.time.Instant

/** How many days a filtered notification can be set to be kept. */
val RETENTION_DAY_OPTIONS = listOf(1, 3, 7, 14, 30)

const val DEFAULT_RETENTION_DAYS = 7

/** A notification stored at this instant or before it has expired at [now], with a retention of [days]. */
fun expiryCutoff(now: Instant, days: Int): Instant = now.minus(Duration.ofDays(days.toLong()))
