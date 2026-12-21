package com.rejeweled.hd

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * Installs the player's own copy of Re-Jeweled (title ID 58410A57) from a ZIP of the game folder.
 *
 * The game files are not in this repository and are never downloaded. The ZIP must contain
 * Default.xex, blitz.pak, blitzgfx.pak, blitztitle.pak, blitz.xpr and the loc/, properties/ and video/
 * folders. Four of the content files ship XCTD-compressed; they are decoded once, after extraction.
 */
object GameImporter {
    private val REQUIRED_FILES = listOf("Default.xex", "blitz.pak", "blitzgfx.pak", "blitztitle.pak", "blitz.xpr")
    private val REQUIRED_DIRS = listOf("loc", "properties", "video")
    private val XCTD_MAGIC = byteArrayOf(0x0F, 0xF5.toByte(), 0x12, 0xED.toByte())

    /** True when every required file and folder is in [gameDir]. */
    fun isInstalled(gameDir: File): Boolean =
        REQUIRED_FILES.all { File(gameDir, it).isFile } && REQUIRED_DIRS.all { File(gameDir, it).isDirectory }

    /**
     * Extracts [zip] into a staging folder, finds the game root inside it, decodes the XCTD files and
     * replaces [gameDir] with the result. [progress] receives a short status line for the screen.
     */
    fun importZip(zip: InputStream, gameDir: File, progress: (String) -> Unit) {
        val staging = File(gameDir.parentFile, "game-import").apply { deleteRecursively(); mkdirs() }
        try {
            progress("Extrayendo el ZIP...")
            extract(zip, staging)

            val root = staging.walkTopDown().firstOrNull { it.isFile && it.name == "Default.xex" }?.parentFile
                ?: throw IOException("El ZIP no contiene Default.xex")
            if (!isInstalled(root)) {
                throw IOException("Faltan archivos del juego en el ZIP (blitz.pak, blitzgfx.pak, blitztitle.pak, blitz.xpr, loc/, properties/, video/)")
            }

            progress("Descomprimiendo los archivos XCTD...")
            decodeXctdFiles(root, progress)

            progress("Instalando...")
            gameDir.deleteRecursively()
            gameDir.parentFile?.mkdirs()
            if (!root.renameTo(gameDir)) root.copyRecursively(gameDir, overwrite = true)
            if (!isInstalled(gameDir)) throw IOException("La instalación quedó incompleta")
            ensureEntryAlias(gameDir)
        } finally {
            staging.deleteRecursively()
        }
    }

    /**
     * The runtime looks for the entry file as "default.xex" (lowercase), but the ZIP has "Default.xex". Android's
     * file system is case-sensitive, so the runtime does not find it and stops with "Entrypoint XEX not found".
     * Keeps a lowercase copy next to it. Returns a line for the log.
     */
    fun ensureEntryAlias(gameDir: File): String {
        val original = File(gameDir, "Default.xex")
        val alias = File(gameDir, "default.xex")
        if (!original.isFile) return "Default.xex no está en la carpeta del juego"
        if (alias.isFile && alias.length() == original.length()) return "default.xex ya existe"
        if (alias.canonicalPath == original.canonicalPath) return "el sistema de archivos no distingue mayúsculas"
        original.copyTo(alias, overwrite = true)
        return "default.xex creado (copia de Default.xex, ${original.length()} bytes)"
    }

    private fun extract(zip: InputStream, into: File) {
        val base = into.canonicalPath + File.separator
        ZipInputStream(zip).use { stream ->
            var entry = stream.nextEntry
            while (entry != null) {
                val target = File(into, entry.name)
                // Blocks entries that climb out of the staging folder ("../").
                if (!target.canonicalPath.startsWith(base)) throw IOException("Entrada no válida en el ZIP: ${entry.name}")
                if (entry.isDirectory) {
                    target.mkdirs()
                } else {
                    target.parentFile?.mkdirs()
                    target.outputStream().use { stream.copyTo(it) }
                }
                stream.closeEntry()
                entry = stream.nextEntry
            }
        }
    }

    private fun decodeXctdFiles(root: File, progress: (String) -> Unit) {
        for (file in root.walkTopDown().filter { it.isFile }) {
            if (!hasXctdMagic(file)) continue
            progress("Descomprimiendo ${file.name}...")
            val plain = File(file.parentFile, file.name + ".plain")
            val rc = NativeBridge.decodeXctd(file.absolutePath, plain.absolutePath)
            if (rc != 0) {
                plain.delete()
                throw IOException("No se pudo descomprimir ${file.name} (código $rc)")
            }
            if (!file.delete() || !plain.renameTo(file)) throw IOException("No se pudo reemplazar ${file.name}")
        }
    }

    private fun hasXctdMagic(file: File): Boolean {
        if (file.length() < XCTD_MAGIC.size) return false
        val head = ByteArray(XCTD_MAGIC.size)
        file.inputStream().use { input ->
            var read = 0
            while (read < head.size) {
                val n = input.read(head, read, head.size - read)
                if (n < 0) return false
                read += n
            }
        }
        return head.contentEquals(XCTD_MAGIC)
    }
}
