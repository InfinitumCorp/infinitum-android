package com.infinitum.core.crashlog

import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

/** Where crash reports are kept on this device. Nothing is uploaded. */
interface CrashReportStore {
    /** Saves one report. Returns false instead of throwing, because it runs inside a crash handler. */
    fun save(report: CrashReport): Boolean

    /** Saved report texts, newest first. */
    fun reports(): List<String>

    /** Deletes every saved report. Returns how many were removed. */
    fun clear(): Int
}

/**
 * Keeps at most [maxReports] files in [directory], named
 * `crash-<13-digit-millis>-<sequence>.txt` so lexical order equals time order.
 * Pass an app-private directory such as `context.filesDir/crash`.
 */
class FileCrashReportStore(
    private val directory: File,
    private val maxReports: Int = DEFAULT_MAX_REPORTS,
) : CrashReportStore {

    init {
        require(maxReports > 0) { "maxReports must be positive" }
    }

    private val sequence = AtomicInteger(0)

    override fun save(report: CrashReport): Boolean {
        return try {
            if (!directory.isDirectory && !directory.mkdirs() && !directory.isDirectory) {
                return false
            }
            val stamp = report.timestampMillis.toString().padStart(13, '0')
            val name = "$PREFIX$stamp-${sequence.incrementAndGet().toString().padStart(4, '0')}$SUFFIX"
            File(directory, name).writeText(report.toText(), Charsets.UTF_8)
            prune()
            true
        } catch (_: IOException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    override fun reports(): List<String> =
        reportFiles()
            .sortedByDescending { it.name }
            .mapNotNull { file -> runCatching { file.readText(Charsets.UTF_8) }.getOrNull() }

    override fun clear(): Int {
        val files = reportFiles()
        return files.count { it.delete() }
    }

    private fun prune() {
        val files = reportFiles().sortedByDescending { it.name }
        files.drop(maxReports).forEach { it.delete() }
    }

    private fun reportFiles(): List<File> =
        directory.listFiles { file ->
            file.isFile && file.name.startsWith(PREFIX) && file.name.endsWith(SUFFIX)
        }?.toList() ?: emptyList()

    companion object {
        const val DEFAULT_MAX_REPORTS = 10
        internal const val PREFIX = "crash-"
        internal const val SUFFIX = ".txt"
    }
}
