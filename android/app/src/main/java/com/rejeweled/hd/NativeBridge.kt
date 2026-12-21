package com.rejeweled.hd

import android.util.Log

/**
 * Calls into librejeweled_xctd.so: the offline XCTD decoder (tools/xctd) built for Android.
 *
 * This library is separate from the game (libmain.so, loaded by SDLActivity). The import screen can run
 * without the ReXGlue runtime, and the game library is not loaded until the player presses PLAY.
 */
object NativeBridge {
    private const val TAG = "RejeweledImport"

    private val loaded: Boolean by lazy {
        runCatching { System.loadLibrary("rejeweled_xctd") }
            .onFailure { Log.e(TAG, "librejeweled_xctd.so not loaded", it) }
            .isSuccess
    }

    /** Decodes one XCTD file to plain bytes. Returns 0 on success, otherwise the decoder's error code. */
    fun decodeXctd(input: String, output: String): Int =
        if (loaded) decodeXctdNative(input, output) else -1

    @JvmStatic private external fun decodeXctdNative(input: String, output: String): Int
}
