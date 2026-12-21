package com.rejeweled.hd

import android.content.Context
import android.content.SharedPreferences
import java.io.File

/** Folders and settings of the app. Everything lives in the app's private storage. */
object RjPaths {
    /** REX_APP_FOLDER: settings, logs, shader cache and the game folder. */
    fun appRoot(context: Context): File = File(context.filesDir, "rejeweled")

    /** Where the player's game files go (Default.xex, blitz.pak, ...). */
    fun gameDir(context: Context): File = File(appRoot(context), "game")

    fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences("rejeweled", Context.MODE_PRIVATE)

    /**
     * True: the original 16:9 picture with black bars (present_letterbox=true).
     * The unstretched ultrawide picture is not implemented yet, so this is the only mode.
     */
    const val PREF_LETTERBOX = "pantalla_bordes"
    fun letterbox(context: Context): Boolean = prefs(context).getBoolean(PREF_LETTERBOX, true)
}
