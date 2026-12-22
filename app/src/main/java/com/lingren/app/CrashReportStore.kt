package com.lingren.app

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import java.io.File
import java.io.FileOutputStream
import java.io.PrintWriter
import java.io.StringWriter
import java.time.Instant
import kotlin.system.exitProcess

internal object CrashReportStore {
    private const val FILE_NAME = "crash.log"

    fun install(context: Context) {
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                write(context, formatReport(context, error))
            } catch (_: Throwable) {
                // Preserve the platform's crash handling even if diagnostics cannot be saved.
            }

            if (previousHandler != null) {
                previousHandler.uncaughtException(thread, error)
            } else {
                Process.killProcess(Process.myPid())
                exitProcess(10)
            }
        }
    }

    fun read(context: Context): String? {
        for (file in candidateFiles(context)) {
            try {
                if (file.isFile) return file.readText(Charsets.UTF_8)
            } catch (_: Throwable) {
                // Try the fallback location if the preferred storage is unavailable.
            }
        }
        return null
    }

    fun clear(context: Context): Boolean {
        var cleared = true
        for (file in candidateFiles(context)) {
            try {
                if (file.exists() && !file.delete()) cleared = false
            } catch (_: Throwable) {
                cleared = false
            }
        }
        return cleared
    }

    private fun write(context: Context, report: String) {
        for (file in candidateFiles(context)) {
            try {
                file.parentFile?.mkdirs()
                FileOutputStream(file, false).bufferedWriter(Charsets.UTF_8).use { writer ->
                    writer.write(report)
                }
                return
            } catch (_: Throwable) {
                // Fall back to external cache if filesDir cannot be written.
            }
        }
    }

    private fun candidateFiles(context: Context): List<File> = buildList {
        try {
            add(File(context.filesDir, FILE_NAME))
        } catch (_: Throwable) {
            // External cache may still be available.
        }
        try {
            context.externalCacheDir?.let { add(File(it, FILE_NAME)) }
        } catch (_: Throwable) {
            // Keep any previously resolved location.
        }
    }

    private fun formatReport(context: Context, error: Throwable): String {
        val stackTrace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
        val packageInfo = try {
            if (Build.VERSION.SDK_INT >= 33) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(0),
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
        } catch (_: Throwable) {
            null
        }
        val versionCode = packageInfo?.let {
            if (Build.VERSION.SDK_INT >= 28) it.longVersionCode else {
                @Suppress("DEPRECATION")
                it.versionCode.toLong()
            }
        } ?: -1L
        val device = listOf(Build.MANUFACTURER, Build.MODEL)
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString(" ")
            .ifBlank { "unknown" }

        return buildString {
            appendLine("Time: ${Instant.now()}")
            appendLine("App version: ${packageInfo?.versionName ?: "unknown"} ($versionCode)")
            appendLine("Device: $device")
            appendLine("Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
            appendLine("Exception type: ${error.javaClass.name}")
            appendLine("Message: ${error.message ?: "(no message)"}")
            appendLine()
            append(stackTrace)
        }
    }
}
