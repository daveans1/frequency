package com.daveans.frequency

import android.content.Context
import android.content.Intent
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Keeps the last crash on the phone so the person can send it on: the app writes the stack trace
 * to a file as it closes, and offers "Share report" the next time it opens. Nothing leaves the
 * phone unless the person shares it.
 */
object CrashReports {
    private const val FILE = "last-crash.txt"
    private const val MAX_CHARS = 12_000

    fun install(context: Context) {
        val file = File(context.filesDir, FILE)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { file.writeText(report(thread, error)) }
            previous?.uncaughtException(thread, error)
        }
    }

    /** The report from the last crash, read once: the file is removed as it is read. */
    fun takePending(context: Context): String? {
        val file = File(context.filesDir, FILE)
        if (!file.exists()) return null
        return runCatching { file.readText() }.getOrNull().also { file.delete() }?.ifBlank { null }
    }

    fun share(context: Context, report: String) {
        val send = Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.crash_report_subject))
            .putExtra(Intent.EXTRA_TEXT, report)
        context.startActivity(
            Intent.createChooser(send, context.getString(R.string.crash_report_share)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    private fun report(thread: Thread, error: Throwable): String = buildString {
        appendLine("Frequency ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        appendLine("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}")
        appendLine(SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US).format(Date()))
        appendLine("Thread: ${thread.name}")
        appendLine()
        append(error.stackTraceToString())
    }.take(MAX_CHARS)
}
