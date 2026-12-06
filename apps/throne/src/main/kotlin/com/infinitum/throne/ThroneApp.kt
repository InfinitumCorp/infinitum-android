package com.infinitum.throne

import android.app.Application
import com.infinitum.core.crashlog.CrashRecorder
import com.infinitum.core.crashlog.FileCrashReportStore
import java.io.File

/** Records crashes to app-private storage only; nothing is uploaded. No UI impact. */
class ThroneApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashRecorder.install(FileCrashReportStore(File(filesDir, "crash")))
    }
}
