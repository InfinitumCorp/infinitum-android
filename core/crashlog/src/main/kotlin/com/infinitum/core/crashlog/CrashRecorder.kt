package com.infinitum.core.crashlog

/**
 * Default uncaught-exception handler that records the crash locally, then hands
 * the exception to the previous handler so the platform still shows its usual
 * crash behaviour. It never throws from inside the handler.
 *
 * Nothing is sent off the device. Install once from `Application.onCreate`
 * when an app opts in; no app is wired to it in this round.
 */
class CrashRecorder(
    private val store: CrashReportStore,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val delegate: Thread.UncaughtExceptionHandler? = null,
) : Thread.UncaughtExceptionHandler {

    override fun uncaughtException(thread: Thread, throwable: Throwable) {
        try {
            store.save(CrashReport.from(clock(), thread.name, throwable))
        } catch (_: Throwable) {
            // Recording must never mask the original crash.
        }
        delegate?.uncaughtException(thread, throwable)
    }

    companion object {
        /** Installs a recorder as the JVM default handler and returns it. */
        fun install(store: CrashReportStore): CrashRecorder {
            val recorder = CrashRecorder(store, delegate = Thread.getDefaultUncaughtExceptionHandler())
            Thread.setDefaultUncaughtExceptionHandler(recorder)
            return recorder
        }
    }
}
