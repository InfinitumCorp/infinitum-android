package com.infinitum.architect

import android.app.Application
import com.infinitum.core.crashlog.CrashRecorder
import com.infinitum.core.crashlog.FileCrashReportStore
import java.io.File

/** Records crashes to app-private storage only; nothing is uploaded. No UI impact. */
class ArchitectApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashRecorder.install(FileCrashReportStore(File(filesDir, "crash")))
    }
}
