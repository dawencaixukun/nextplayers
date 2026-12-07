package dev.anilbeesetti.nextplayer.crash

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/**
 * Writes the last uncaught exception to `files/crash/last-crash.txt` so a crash on a phone
 * without a cable can still be read from the report screen on the next launch.
 */
object CrashGuard {

    private const val DIR = "crash"
    private const val FILE_NAME = "last-crash.txt"
    private const val LAUNCHER = "dev.anilbeesetti.nextplayer.crash.CrashReportLauncher"

    fun install(context: Context) {
        val appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                write(
                    appContext,
                    thread,
                    error,
                )
            }
            runCatching {
                setLauncherEnabled(
                    appContext,
                    enabled = true,
                )
            }
            previous?.uncaughtException(
                thread,
                error,
            )
        }
    }

    fun pending(context: Context): String? = reportFile(context)
        .takeIf { it.exists() }
        ?.readText()
        ?.takeIf { it.isNotBlank() }

    fun dismiss(context: Context) {
        runCatching { reportFile(context).delete() }
        runCatching {
            setLauncherEnabled(
                context.applicationContext,
                enabled = false,
            )
        }
    }

    /** Shows/hides the desktop crash-report icon; the report screen is unreachable otherwise. */
    fun setLauncherEnabled(context: Context, enabled: Boolean) {
        context.packageManager.setComponentEnabledSetting(
            ComponentName(
                context,
                LAUNCHER,
            ),
            if (enabled) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } else {
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            },
            PackageManager.DONT_KILL_APP,
        )
    }

    private fun reportFile(context: Context): File = File(
        context.filesDir,
        "$DIR/$FILE_NAME",
    )

    private fun write(context: Context, thread: Thread, error: Throwable) {
        val trace = StringWriter().also { writer ->
            PrintWriter(writer).use { printer -> error.printStackTrace(printer) }
        }.toString()
        val file = reportFile(context)
        file.parentFile?.mkdirs()
        file.writeText("thread=${thread.name}\n\nfrozen=${error.javaClass.name}\n\n$trace")
    }
}
