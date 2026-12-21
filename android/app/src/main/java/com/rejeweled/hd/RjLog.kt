package com.rejeweled.hd

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Process
import android.provider.MediaStore
import java.io.File
import java.io.OutputStream
import java.io.RandomAccessFile
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Log of the app, readable without adb.
 *
 * Each process writes one log, and every line goes to two places at once:
 *  - Download/Re-Jeweled/rejeweled-<fecha>.log: visible in the phone's Files app (no permission needed).
 *  - files/rejeweled/logs: the copy that the launcher's COMPARTIR LOG button shares.
 *
 * Lines, in order:
 *  - the device data and the game files found (or missing) in the game folder;
 *  - the fault the game recorded in the previous session (last-fault.txt), if any;
 *  - this process's logcat (SDL, the ReXGlue runtime and the app's tags);
 *  - the game's own log (runtime-<fecha>.txt, written by the runtime through --log_file), marked [juego];
 *  - a heartbeat every few seconds while the game runs: threads alive and the size of the game's log.
 *    If the heartbeat keeps the same numbers, the game is stuck at that point;
 *  - the app's notes ([note]) and any uncaught Java exception.
 *
 * Native crashes stop logcat with the process, so the last lines are the ones before the crash.
 */
object RjLog {
    private const val KEEP_PRIVATE_FILES = 8
    private const val PUBLIC_FOLDER = "Download/Re-Jeweled"
    private const val HEARTBEAT_MS = 5_000L
    private const val RUNTIME_POLL_MS = 500L

    private val clock = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    @Volatile private var privateFile: File? = null
    @Volatile private var publicOut: OutputStream? = null
    @Volatile private var previousHandler: Thread.UncaughtExceptionHandler? = null
    @Volatile private var sessionStamp: String = ""

    fun logsDir(context: Context): File = File(RjPaths.appRoot(context), "logs")

    /**
     * The log of the most recent session that was started, or null if none has been written. The name holds the
     * start time, so the newest name is the last one started. Not the last modified: the launcher keeps writing
     * after the game closes, which would hide the game's log.
     */
    fun latest(context: Context): File? =
        logsDir(context).listFiles { f -> f.name.endsWith(".log") }?.maxByOrNull { it.name }

    /** The game's own log for this session (the file the runtime writes through --log_file). */
    fun runtimeLog(context: Context): File = File(logsDir(context), "runtime-$sessionStamp.txt")

    /** Starts this process's log. Calls after the first one do nothing. */
    @Synchronized
    fun start(context: Context) {
        if (privateFile != null) return
        val dir = logsDir(context).apply { mkdirs() }
        for (suffix in listOf(".log", ".txt")) {
            dir.listFiles { f -> f.name.endsWith(suffix) }
                ?.sortedByDescending { it.lastModified() }
                ?.drop(KEEP_PRIVATE_FILES - 1)
                ?.forEach { it.delete() }
        }

        sessionStamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val name = "rejeweled-$sessionStamp.log"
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

    /**
     * Follows the game's own log into this log, and writes a heartbeat. Call it from the game's activity,
     * after [start]. It runs until the process ends.
     */
    fun followRuntime(context: Context) {
        val file = runtimeLog(context)
        Thread({ follow(file) }, "rj-runtime-log").apply { isDaemon = true }.start()
    }

    /** One line from the app itself, with its time. */
    fun note(message: String) = emit("${clock.format(Date())} APP $message")

    private fun follow(file: File) {
        var offset = 0L
        var pending = ""
        var lastChange = System.currentTimeMillis()
        var nextBeat = System.currentTimeMillis()
        while (true) {
            try {
                if (file.isFile && file.length() > offset) {
                    RandomAccessFile(file, "r").use { raf ->
                        raf.seek(offset)
                        val bytes = ByteArray((raf.length() - offset).toInt())
                        raf.readFully(bytes)
                        offset += bytes.size
                        pending += String(bytes, Charsets.UTF_8)
                    }
                    lastChange = System.currentTimeMillis()
                    // The last piece may be a line still being written: keep it until its newline arrives.
                    val parts = pending.split('\n')
                    parts.dropLast(1).forEach { emit("${clock.format(Date())} [juego] $it") }
                    pending = parts.last()
                }
            } catch (_: Exception) {
                // The game writes this file at the same time: try again on the next pass.
            }
            val now = System.currentTimeMillis()
            if (now >= nextBeat) {
                nextBeat = now + HEARTBEAT_MS
                val threads = File("/proc/self/task").list()?.size ?: -1
                val quietSeconds = (now - lastChange) / 1000
                note("latido: $threads hilos, log del juego ${file.length()} bytes, sin cambios desde hace ${quietSeconds}s")
            }
            Thread.sleep(RUNTIME_POLL_MS)
        }
    }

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

    /** Opens a new file in Download/Re-Jeweled. Null on Android versions before 10 or if the insert fails. */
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
            previousFault(context)?.let { fault ->
                appendLine("fallo del juego en la sesión anterior (last-fault.txt):")
                fault.lines().forEach { appendLine("  $it") }
            }
            append("----")
        }
    }

    /**
     * The fault the game recorded (SDK patch 0010), read once and removed so it is reported once.
     * The launcher and the game are different processes: whichever starts first reports it.
     */
    private fun previousFault(context: Context): String? {
        val file = File(RjPaths.appRoot(context), "last-fault.txt")
        if (!file.isFile) return null
        val text = runCatching { file.readText().trimEnd() }.getOrNull()
        file.delete()
        return text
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
