package com.rejeweled.hd

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Process
import android.provider.MediaStore
import java.io.File
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Log of the app, readable without adb.
 *
 * Each process writes one log, and every line goes to two places at once:
 *  - Descargas/Re-Jeweled/rejeweled-<fecha>.log: visible in the phone's Files app (no permission needed).
 *  - files/rejeweled/logs: the copy that the launcher's COMPARTIR LOG button shares.
 *
 * Lines: the device data, this process's logcat (SDL, the ReXGlue runtime and the app's tags), the app's
 * notes ([note]) and any uncaught Java exception. Native crashes stop logcat with the process, so the last
 * lines are the ones before the crash.
 */
object RjLog {
    private const val KEEP_PRIVATE_FILES = 8
    private const val PUBLIC_FOLDER = "Download/Re-Jeweled"

    private val clock = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    @Volatile private var privateFile: File? = null
    @Volatile private var publicOut: OutputStream? = null
    @Volatile private var previousHandler: Thread.UncaughtExceptionHandler? = null

    fun logsDir(context: Context): File = File(RjPaths.appRoot(context), "logs")

    /** Newest private log file, or null if none has been written. */
    fun latest(context: Context): File? =
        logsDir(context).listFiles { f -> f.name.endsWith(".log") }?.maxByOrNull { it.lastModified() }

    /** Starts this process's log. Calls after the first one do nothing. */
    @Synchronized
    fun start(context: Context) {
        if (privateFile != null) return
        val dir = logsDir(context).apply { mkdirs() }
        dir.listFiles { f -> f.name.endsWith(".log") }
            ?.sortedByDescending { it.lastModified() }
            ?.drop(KEEP_PRIVATE_FILES - 1)
            ?.forEach { it.delete() }

        val name = "rejeweled-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date()) + ".log"
        val target = File(dir, name)
        target.writeText("")
        privateFile = target
        publicOut = openPublic(context, name)

        header(context).lines().forEach { emit(it) }

        previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            emit("${clock.format(Date())} UNCAUGHT en el hilo ${thread.name}:")
            error.stackTraceToString().lines().forEach { emit(it) }
            previousHandler?.uncaughtException(thread, error)
        }

        Thread({ copyLogcat() }, "rj-logcat").apply { isDaemon = true }.start()
        note("log iniciado (pid ${Process.myPid()}), también en $PUBLIC_FOLDER/$name")
    }

    /** One line from the app itself, with its time. */
    fun note(message: String) = emit("${clock.format(Date())} APP $message")

    @Synchronized
    private fun emit(line: String) {
        runCatching { privateFile?.appendText(line + "\n") }
        runCatching {
            publicOut?.apply {
                write((line + "\n").toByteArray())
                flush()
            }
        }
    }

    /** Opens a new file in Descargas/Re-Jeweled. Null on Android versions before 10 or if the insert fails. */
    private fun openPublic(context: Context, name: String): OutputStream? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, "text/plain")
            put(MediaStore.Downloads.RELATIVE_PATH, PUBLIC_FOLDER)
        }
        return runCatching {
            val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            uri?.let { context.contentResolver.openOutputStream(it, "w") }
        }.getOrNull()
    }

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
            append("----")
        }
    }

    /** Copies this process's logcat into the logs until the process ends. */
    private fun copyLogcat() {
        val process = try {
            ProcessBuilder("logcat", "-v", "threadtime", "--pid=${Process.myPid()}")
                .redirectErrorStream(true)
                .start()
        } catch (e: Exception) {
            emit("logcat no disponible: ${e.message}")
            return
        }
        try {
            process.inputStream.bufferedReader().forEachLine { emit(it) }
        } catch (_: Exception) {
            // The process is ending: nothing else to do.
        } finally {
            process.destroy()
        }
    }
}
