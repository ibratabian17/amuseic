package com.amuseic.app.crash

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.app.UiModeManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Process
import androidx.annotation.RequiresApi
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.system.exitProcess

internal object CrashReporter {
    private const val PREFS_NAME = "amuseic_crash_reporter"
    private const val KEY_LAST_REPORTED_EXIT_TS = "last_reported_exit_ts"
    private const val KEY_LAST_JAVA_CRASH_TS = "last_java_crash_ts"
    private const val CRASH_DIR_NAME = "crash"
    private const val LATEST_CRASH_FILE = "latest_crash.txt"
    private const val MAX_TRACE_BYTES = 256 * 1024

    private val handlingCrash = AtomicBoolean(false)

    fun install(application: Application) {
        if (isCrashProcess(application)) return
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            if (!handlingCrash.compareAndSet(false, true)) {
                previous?.uncaughtException(thread, throwable)
                return@setDefaultUncaughtExceptionHandler
            }
            try {
                val now = System.currentTimeMillis()
                val isTv = isTelevision(application)
                val summary = "${throwable.javaClass.simpleName}: ${throwable.message ?: "Uncaught exception"}"
                val report = buildJavaCrashReport(application, thread, throwable, now, isTv)
                val file = writeCrashReport(application, report)
                application.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putLong(KEY_LAST_JAVA_CRASH_TS, now)
                    .commit()
                launchCrashActivity(application, file.absolutePath, summary, isTv)
            } catch (_: Throwable) {
                previous?.uncaughtException(thread, throwable)
                return@setDefaultUncaughtExceptionHandler
            }
            Process.killProcess(Process.myPid())
            exitProcess(10)
        }
    }

    /**
     * Checks Android 11+ ApplicationExitInfo for a previous native crash / ANR / low-memory kill
     * that bypassed Thread.UncaughtExceptionHandler. Returns true if CrashActivity was launched.
     */
    fun checkAndLaunchPendingNativeCrash(activity: Activity, isTv: Boolean): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        return Api30ExitInfoChecker.checkAndLaunch(activity, isTv)
    }

    fun latestCrashFile(context: Context): File =
        File(File(context.filesDir, CRASH_DIR_NAME), LATEST_CRASH_FILE)

    fun isTelevision(context: Context): Boolean {
        val uiMode = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        return uiMode?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION ||
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
    }

    private fun isCrashProcess(context: Context): Boolean {
        val procName = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            Application.getProcessName()
        } else {
            runCatching { File("/proc/self/cmdline").readText().trim('\u0000', ' ', '\n') }.getOrNull()
        }
        return procName?.endsWith(":crash") == true
    }

    private fun writeCrashReport(context: Context, content: String): File {
        val dir = File(context.filesDir, CRASH_DIR_NAME).apply { mkdirs() }
        val file = File(dir, LATEST_CRASH_FILE)
        file.writeText(content, Charsets.UTF_8)
        return file
    }

    private fun launchCrashActivity(
        context: Context,
        reportPath: String,
        summary: String,
        isTv: Boolean,
    ) {
        val intent = Intent(context, CrashActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TASK or
                    Intent.FLAG_ACTIVITY_NO_ANIMATION,
            )
            putExtra(CrashActivity.EXTRA_REPORT_PATH, reportPath)
            putExtra(CrashActivity.EXTRA_SUMMARY, summary)
            putExtra(CrashActivity.EXTRA_IS_TV, isTv)
        }
        context.startActivity(intent)
    }

    private fun buildJavaCrashReport(
        context: Context,
        thread: Thread,
        throwable: Throwable,
        timestampMs: Long,
        isTv: Boolean,
    ): String {
        val sw = StringWriter()
        throwable.printStackTrace(PrintWriter(sw))
        return buildString {
            appendHeader(context, "Uncaught Java/Kotlin Exception", timestampMs, isTv)
            append("Thread: ").append(thread.name).append(" (id=").append(thread.id).append(")\n\n")
            append("=== Stack Trace ===\n")
            append(sw.toString())
            val tail = captureProcessLogcatTail()
            if (tail.isNotBlank()) {
                append("\n=== Recent App Logcat ===\n")
                append(tail)
            }
        }
    }

    private fun StringBuilder.appendHeader(
        context: Context,
        kind: String,
        timestampMs: Long,
        isTv: Boolean,
    ) {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.US)
        val pkgInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(0),
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
        }.getOrNull()
        val versionName = pkgInfo?.versionName ?: "unknown"
        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pkgInfo?.longVersionCode ?: -1L
        } else {
            @Suppress("DEPRECATION")
            pkgInfo?.versionCode?.toLong() ?: -1L
        }
        append("AMuseic Crash Report\n")
        append("Type: ").append(kind).append('\n')
        append("Time: ").append(fmt.format(Date(timestampMs))).append('\n')
        append("App: ").append(versionName).append(" (").append(versionCode).append(")\n")
        append("Android: ").append(Build.VERSION.RELEASE)
            .append(" (API ").append(Build.VERSION.SDK_INT).append(")\n")
        append("Device: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
            .append(" [").append(Build.DEVICE).append("]\n")
        append("ABIs: ").append(Build.SUPPORTED_ABIS.joinToString(", ")).append('\n')
        append("Form Factor: ").append(if (isTv) "Android TV" else "Phone/Tablet").append('\n')
    }

    private fun captureProcessLogcatTail(): String {
        return try {
            val proc = ProcessBuilder("logcat", "-d", "-v", "time", "-t", "120")
                .redirectErrorStream(true)
                .start()
            val text = proc.inputStream.bufferedReader().use { it.readText() }
            proc.destroy()
            text.takeLast(16_384)
        } catch (_: Throwable) {
            ""
        }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private object Api30ExitInfoChecker {
        fun checkAndLaunch(activity: Activity, isTv: Boolean): Boolean {
            val am = activity.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return false
            val prefs = activity.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val lastExitTs = prefs.getLong(KEY_LAST_REPORTED_EXIT_TS, 0L)
            val lastJavaTs = prefs.getLong(KEY_LAST_JAVA_CRASH_TS, 0L)

            val reasons = runCatching {
                am.getHistoricalProcessExitReasons(activity.packageName, 0, 5)
            }.getOrNull() ?: return false

            val candidate = reasons.firstOrNull { info ->
                if (info.processName != activity.packageName) return@firstOrNull false
                if (info.timestamp <= lastExitTs) return@firstOrNull false
                when (info.reason) {
                    ApplicationExitInfo.REASON_CRASH_NATIVE,
                    ApplicationExitInfo.REASON_ANR,
                    ApplicationExitInfo.REASON_LOW_MEMORY,
                    -> true
                    ApplicationExitInfo.REASON_CRASH -> kotlin.math.abs(info.timestamp - lastJavaTs) > 10_000L
                    else -> false
                }
            } ?: return false

            prefs.edit().putLong(KEY_LAST_REPORTED_EXIT_TS, candidate.timestamp).commit()

            val reasonLabel = when (candidate.reason) {
                ApplicationExitInfo.REASON_CRASH_NATIVE -> "Native Crash (${signalName(candidate.status)})"
                ApplicationExitInfo.REASON_ANR -> "ANR (Application Not Responding)"
                ApplicationExitInfo.REASON_LOW_MEMORY -> "Low Memory / OOM Kill"
                ApplicationExitInfo.REASON_CRASH -> "App Crash"
                else -> "Process Exit (${candidate.reason})"
            }
            val summary = buildString {
                append(reasonLabel)
                if (!candidate.description.isNullOrBlank()) {
                    append(": ").append(candidate.description)
                }
            }
            val traceText = readTraceSafely(candidate)
            val report = buildString {
                appendHeader(activity, reasonLabel, candidate.timestamp, isTv)
                append("Exit Status: ").append(candidate.status).append('\n')
                append("Description: ").append(candidate.description ?: "(none)").append('\n')
                append("PSS: ").append(candidate.pss).append(" KB, RSS: ").append(candidate.rss).append(" KB\n\n")
                append("=== Exit Record ===\n")
                append(candidate.toString()).append("\n\n")
                if (traceText.isNotBlank()) {
                    append("=== Native Tombstone / Trace ===\n")
                    append(traceText).append('\n')
                }
            }
            val file = writeCrashReport(activity, report)
            launchCrashActivity(activity, file.absolutePath, summary, isTv)
            return true
        }

        private fun signalName(status: Int): String = when (status) {
            4 -> "SIGILL"
            5 -> "SIGTRAP"
            6 -> "SIGABRT"
            7 -> "SIGBUS"
            8 -> "SIGFPE"
            9 -> "SIGKILL"
            11 -> "SIGSEGV"
            13 -> "SIGPIPE"
            else -> "signal $status"
        }

        private fun readTraceSafely(info: ApplicationExitInfo): String {
            return try {
                val raw = info.traceInputStream?.use { stream ->
                    val buf = ByteArray(MAX_TRACE_BYTES)
                    var total = 0
                    while (total < buf.size) {
                        val read = stream.read(buf, total, buf.size - total)
                        if (read <= 0) break
                        total += read
                    }
                    buf.copyOf(total)
                } ?: return ""
                if (raw.isEmpty()) return ""
                // Android 12+ REASON_CRASH_NATIVE traceInputStream may be protobuf-encoded tombstone bytes.
                val nonPrintable = raw.count { b ->
                    val c = b.toInt() and 0xFF
                    c < 0x09 || (c in 0x0E..0x1F) || c >= 0x7F
                }
                if (nonPrintable * 10 < raw.size) {
                    String(raw, Charsets.UTF_8)
                } else {
                    extractPrintableTombstoneStrings(raw)
                }
            } catch (_: Throwable) {
                ""
            }
        }

        private fun extractPrintableTombstoneStrings(raw: ByteArray): String {
            val out = StringBuilder()
            out.append("[Binary protobuf tombstone — extracted readable frames & messages]\n")
            val run = StringBuilder()
            var lines = 0
            for (b in raw) {
                val c = b.toInt() and 0xFF
                if (c in 0x20..0x7E) {
                    run.append(c.toChar())
                } else {
                    if (run.length >= 4) {
                        out.append(run).append('\n')
                        lines++
                        if (lines >= 600) break
                    }
                    run.setLength(0)
                }
            }
            if (run.length >= 4 && lines < 600) {
                out.append(run).append('\n')
            }
            return out.toString()
        }
    }
}
