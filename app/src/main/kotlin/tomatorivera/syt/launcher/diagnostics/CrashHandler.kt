package tomatorivera.syt.launcher.diagnostics

/**
 * Saves every uncaught exception in the [log] and then hands it to the [previous] handler,
 * so Android closes the app as usual. Saving never gets in the way of that.
 */
class CrashHandler(
    private val log: DiagnosticLog,
    private val previous: Thread.UncaughtExceptionHandler?,
) : Thread.UncaughtExceptionHandler {

    override fun uncaughtException(thread: Thread, throwable: Throwable) {
        try {
            log.recordCrash(thread, throwable)
            log.error(LogComponent.App, "Uncaught exception on thread \"${thread.name}\"", throwable)
        } finally {
            previous?.uncaughtException(thread, throwable)
        }
    }

    companion object {
        /**
         * Installs a handler that keeps the one that was set before. Installing again replaces the
         * previous [CrashHandler] instead of wrapping it, so handlers never pile up.
         */
        fun install(log: DiagnosticLog) {
            val current = Thread.getDefaultUncaughtExceptionHandler()
            val original = if (current is CrashHandler) current.previous else current
            Thread.setDefaultUncaughtExceptionHandler(CrashHandler(log, original))
        }
    }
}
