package com.rejeweled.hd

import android.content.pm.ActivityInfo
import android.os.Build
import android.os.Bundle
import android.system.ErrnoException
import android.system.Os
import android.util.Log
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import java.io.File
import org.libsdl.app.SDLActivity

/**
 * The game runs in SDLActivity: SDL creates the window and the Vulkan surface, and the SDK's SDL_main in
 * libmain.so runs the game. This activity passes the game's folders and the picture option.
 *
 * Touch input on the board is not implemented yet: the Bluetooth or USB controller is read by SDL directly.
 */
// XINPUT_GAMEPAD_START: the title screen reads "Press Start" (not A).
private const val XINPUT_GAMEPAD_START = 0x0010

class GameActivity : SDLActivity() {
    private val tag = "Rejeweled"

    override fun onCreate(savedInstanceState: Bundle?) {
        RjLog.start(this)
        RjLog.followRuntime(this)
        RjLog.note("GameActivity.onCreate")
        probeLibraries()
        RjLog.note(runCatching { GameImporter.ensureEntryAlias(RjPaths.gameDir(this)) }.getOrElse { "alias default.xex: ${it.message}" })
        val appRoot = RjPaths.appRoot(this).apply { mkdirs() }
        try {
            // Settings, logs and the shader cache stay in the app's folder (the SDK reads this at startup).
            Os.setenv("REX_APP_FOLDER", appRoot.absolutePath, true)
            // App processes have no HOME, and the SDK looks there for its data folder.
            Os.setenv("HOME", filesDir.absolutePath, false)
            // SDL's event wait pushes a poll sentinel on every pass, so the UI thread spins a core.
            Os.setenv("SDL_POLL_SENTINEL", "0", true)
        } catch (e: ErrnoException) {
            Log.w(tag, "environment for the game not set", e)
        }
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        super.onCreate(savedInstanceState)
        hideSystemBars()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    /** Sets the buttons the guest reads from its pad (libmain, patch 0013). */
    private external fun setTouchButtons(buttons: Int)

    /**
     * Screen taps press START for the game, so the title and menus can be used by touch. SDL still gets
     * every event, so the rest of the input is unchanged.
     */
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> setTouchButtons(XINPUT_GAMEPAD_START)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL -> setTouchButtons(0)
        }
        return super.dispatchTouchEvent(event)
    }

    /** Diagnostic: the newest guest function names, from libmain (empty unless built with RJ_GUEST_TRACE). */
    private external fun guestTraceSnapshot(): Array<String>

    /**
     * Volume-up writes the guest function trace into the app log. Used with the diagnostic build: tap the piece,
     * then press volume-up, and share the log.
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_VOLUME_UP && event.action == KeyEvent.ACTION_UP) {
            dumpGuestTrace()
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    private fun dumpGuestTrace() {
        val names = runCatching { guestTraceSnapshot() }.getOrElse {
            RjLog.note("traza: no disponible (${it.message})")
            return
        }
        RjLog.note("traza de funciones: ${names.size} entradas, de la más antigua a la más reciente")
        for (name in names) RjLog.note("traza $name")
    }

    /** Libraries in load order: the C++ runtime, SDL3, the ReXGlue runtime, then the game (libmain.so, holds SDL_main). */
    override fun getLibraries(): Array<String> = arrayOf("c++_shared", "SDL3", "rexruntime", "main")

    /** The save and game folders come from REX_APP_FOLDER (native/main_android.cpp, OnConfigurePaths). */
    override fun getArguments(): Array<String> {
        // The runtime writes its own log to this file; RjLog follows it into the app's log (see RjLog.followRuntime).
        val args = arrayOf(
            "--present_letterbox=${RjPaths.letterbox(this)}",
            "--log_file=${RjLog.runtimeLog(this).absolutePath}",
        )
        RjLog.note("argumentos del juego: ${args.joinToString(" ")}")
        return args
    }

    /**
     * Loads each library in SDL's order, before SDL does, and logs the exact error of any that fails. Without this
     * the failure shows up only as a crash inside SDL with no reason attached.
     */
    private fun probeLibraries() {
        for (lib in getLibraries()) {
            try {
                System.loadLibrary(lib)
                RjLog.note("biblioteca $lib: cargada")
            } catch (e: Throwable) {
                RjLog.note("biblioteca $lib: FALLO: ${e.message}")
            }
        }
        val plugin = File(applicationInfo.nativeLibraryDir, "librexgpu-xenos.so")
        RjLog.note(
            "plugin de GPU librexgpu-xenos.so: " +
                if (plugin.isFile) "presente (${plugin.length()} bytes)" else "FALTA en ${applicationInfo.nativeLibraryDir}"
        )
    }

    private fun hideSystemBars() {
        window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.apply {
                hide(WindowInsets.Type.systemBars())
                systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY)
        }
    }
}
