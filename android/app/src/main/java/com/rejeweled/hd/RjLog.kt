package com.rejeweled.hd

import android.content.Context
import android.os.Build
import android.os.Process
import java.io.BufferedWriter
import java.io.File
import java.io.FileWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Log file of the app, readable without adb. It lives in files/rejeweled/logs and is shared from the launcher
 * ("COMPARTIR LOG").
 *
 * Each process writes one file. It starts with the device data, then gets the logcat lines of this process
 * (SDL, the ReXGlue runtime and the app's own tags), the app's notes ([note]) and any uncaught Java exception.
 * Native crashes stop logcat with the process, so their last lines are the ones before the crash.
 */
object RjLog {
    private const val KEEP_FILES = 8
    private val stamp = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    @Volatile private var file: File? = null

    fun logsDir(context: Context): File = File(RjPaths.appRoot(context), "logs")

    /** The newest log file, or null if none has been written. */
    fun latest(context: Context): File? =
        logsDir(context).listFiles { f -> f.name.endsWith(".log") }?.maxByOrNull { it.lastModified() }

    /** Starts this process's log. Calls after the first one do nothing. */
    @Synchronized
    fun start(context: Context) {
        if (file != null) return
        val dir = logsDir(context).apply { mkdirs() }
        dir.listFiles { f -> f.name.endsWith(".log") }
            ?.sortedByDescending { it.lastModified() }
            ?.drop(KEEP_FILES - 1)
            ?.forEach { it.delete() }

        val name = "rejeweled-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date()) + ".log"
        val target = File(dir, name)
        target.writeText(header(context))
        file = target

        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                target.appendText("\n${stamp.format(Date())} UNCAUGHT en el hilo ${thread.name}:\n" + error.stackTraceToString() + "\n")
            }
            previous?.uncaughtException(thread, error)
        }
        previous = Thread.getDefaultUncaughtExceptionHandler()

        Thread({ copyLogcat(target) }, "rj-logcat").apply { isDaemon = true }.start()
        note("log iniciado (pid ${Process.myPid()})")
    }

    /** One line from the app itself, with its time. */
    @Synchronized
    fun note(message: String) {
        val target = file ?: return
        runCatching { target.appendText("${stamp.format(Date())} APP $message\n") }
    }

    @Volatile private var previous: Thread.UncaughtExceptionHandler? = null

    private fun header(context: Context): String {
        val version = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull()
        return buildString {
            appendLine("Re-Jeweled, log de la app")
            appendLine("versión: ${version ?: "desconocida"}")
            appendLine("dispositivo: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})")
            appendLine("Android ${Build.VERSION.RELEASE}, API ${Build.VERSION.SDK_INT}")
            appendLine("ABI: ${Build.SUPPORTED_ABIS.joinToString()}")
            appendLine("carpeta de la app: ${RjPaths.appRoot(context).absolutePath}")
            appendLine("juego instalado: ${GameImporter.isInstalled(RjPaths.gameDir(context))}")
            appendLine("pantalla con bordes: ${RjPaths.letterbox(context)}")
            appendLine("----")
        }
    }

    /** Copies this process's logcat into [target] until the process ends. */
    private fun copyLogcat(target: File) {
        val process = try {
            ProcessBuilder("logcat", "-v", "threadtime", "--pid=${Process.myPid()}")
                .redirectErrorStream(true)
                .start()
        } catch (e: Exception) {
            runCatching { target.appendText("logcat no disponible: ${e.message}\n") }
            return
        }
        try {
            BufferedWriter(FileWriter(target, true)).use { out ->
                process.inputStream.bufferedReader().forEachLine { line ->
                    out.write(line)
                    out.newLine()
                    out.flush()
                }
            }
        } catch (_: Exception) {
            // The file is closed or the process ended: nothing else to do.
        } finally {
            process.destroy()
        }
    }
}
