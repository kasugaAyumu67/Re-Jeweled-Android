package com.rejeweled.hd

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import androidx.core.content.FileProvider
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors

/**
 * First screen: status of the game files, PLAY, import of the player's ZIP, and the picture option.
 * Views are built in code; the screen has no layout XML.
 */
class LauncherActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    private lateinit var status: TextView
    private lateinit var playButton: Button
    private lateinit var importButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        RjLog.start(this)
        RjLog.note("LauncherActivity.onCreate, juego instalado: ${GameImporter.isInstalled(RjPaths.gameDir(this))}")
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.rgb(20, 24, 40))
            setPadding(dp(32), dp(24), dp(32), dp(24))
        }

        root.addView(text("Re-Jeweled", 30f, bold = true))
        status = text("", 16f).also { root.addView(it) }

        playButton = button("JUGAR") {
            RjLog.note("JUGAR pulsado, pantalla con bordes: ${RjPaths.letterbox(this)}")
            startActivity(Intent(this, GameActivity::class.java))
        }
        root.addView(playButton)

        importButton = button("IMPORTAR ZIP DEL JUEGO") { pickZip() }
        root.addView(importButton)

        root.addView(button("COMPARTIR LOG") { shareLog() })

        val bordes = Switch(this).apply {
            text = "Pantalla con bordes negros (16:9 original)"
            setTextColor(Color.WHITE)
            isChecked = RjPaths.letterbox(this@LauncherActivity)
            setOnCheckedChangeListener { _, on ->
                RjPaths.prefs(this@LauncherActivity).edit().putBoolean(RjPaths.PREF_LETTERBOX, on).apply()
            }
        }
        root.addView(bordes, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(16)
        })

        root.addView(
            text(
                "Pendiente: ultrawide sin estirar, controles táctiles sobre el tablero y remapeo de mandos.",
                13f
            ).apply { alpha = 0.7f; setPadding(0, dp(16), 0, 0) }
        )

        setContentView(root)
        refresh()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun onDestroy() {
        worker.shutdownNow()
        super.onDestroy()
    }

    private fun refresh() {
        val installed = GameImporter.isInstalled(RjPaths.gameDir(this))
        status.text = if (installed) "Listo para jugar" else "Faltan los archivos del juego. Importa tu ZIP."
        playButton.isEnabled = installed
        playButton.alpha = if (installed) 1f else 0.4f
    }

    private fun pickZip() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/zip"
        }
        @Suppress("DEPRECATION")
        startActivityForResult(intent, REQUEST_ZIP)
    }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (requestCode != REQUEST_ZIP || resultCode != RESULT_OK || uri == null) return
        setBusy(true, "Importando...")
        val gameDir: File = RjPaths.gameDir(this)
        worker.execute {
            val message = try {
                contentResolver.openInputStream(uri)?.use { input ->
                    GameImporter.importZip(input, gameDir) { line -> runOnUiThread { status.text = line } }
                } ?: throw IOException("No se pudo abrir el archivo")
                RjLog.note("importación correcta")
                "Juego importado"
            } catch (e: Exception) {
                RjLog.note("importación fallida: $e")
                e.message ?: "Error al importar"
            }
            runOnUiThread {
                setBusy(false, message)
                refresh()
            }
        }
    }

    private fun shareLog() {
        val file = RjLog.latest(this)
        if (file == null) {
            status.text = "Todavía no hay log"
            return
        }
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, file.name)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(send, "Compartir log"))
    }

    private fun setBusy(busy: Boolean, line: String) {
        status.text = line
        importButton.isEnabled = !busy
        playButton.isEnabled = !busy && GameImporter.isInstalled(RjPaths.gameDir(this))
    }

    private fun text(value: String, sp: Float, bold: Boolean = false) = TextView(this).apply {
        text = value
        setTextColor(Color.WHITE)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        gravity = Gravity.CENTER
        if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
        setPadding(0, dp(8), 0, dp(8))
    }

    private fun button(label: String, onClick: (View) -> Unit) = Button(this).apply {
        text = label
        setOnClickListener(onClick)
        layoutParams = LinearLayout.LayoutParams(dp(300), LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(12)
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private companion object {
        const val REQUEST_ZIP = 1
    }
}
