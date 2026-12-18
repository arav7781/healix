package com.sahayak.health.app

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File

/**
 * Where model files live: the app's own folder on shared storage,
 * /sdcard/Android/data/com.sahayak.health/files/models/
 * You copy GGUF files there with `adb push` (the app has no internet permission).
 */
object ModelFiles {

    /**
     * Pages where the model files can be downloaded with the phone's browser.
     * The app itself has no internet permission, so it only opens these pages;
     * the browser downloads the file, and "Import a model file" copies it in.
     * Pick the file whose name ends in Q4_K_M.gguf.
     */
    val DOWNLOAD_PAGES = listOf(
        "Qwen3.5-2B UD-Q2_K_XL (recommended, about 1 GB)" to "https://huggingface.co/unsloth/Qwen3.5-2B-GGUF",
        "Qwen3.5-0.8B (smaller and faster, about 0.5 GB)" to "https://huggingface.co/unsloth/Qwen3.5-0.8B-GGUF",
    )

    /**
     * A model built into the APK. The build puts the GGUF file in the APK's native
     * library folder as libsahayak_model.so, so Android unpacks it at install time
     * and the app can open it straight away, with no copy on first start.
     */
    const val BUNDLED_FILE = "libsahayak_model.so"
    private var bundledName = "Built-in model"

    fun bundled(context: Context): File? {
        val f = File(context.applicationInfo.nativeLibraryDir, BUNDLED_FILE)
        if (!f.isFile) return null
        try {
            context.assets.open("bundled-model.txt").use { bundledName = it.readBytes().toString(Charsets.UTF_8).trim() }
        } catch (_: Exception) {
        }
        return f
    }

    /** The name to show: the real model name for the built-in file. */
    fun displayName(file: File): String = if (file.name == BUNDLED_FILE) bundledName else file.name

    /** The model to load on start: the one picked in the app, else the built-in one, then UD-Q2_K_XL, then any 2B file, then the first file. */
    fun preferred(context: Context): File? {
        val all = list(context)
        val picked = AppPrefs.modelName(context)
        if (picked.isNotEmpty()) all.firstOrNull { it.name == picked }?.let { return it }
        bundled(context)?.let { return it }
        return all.firstOrNull { it.name.contains("UD-Q2_K_XL", ignoreCase = true) }
            ?: all.firstOrNull { it.name.contains("2B", ignoreCase = true) }
            ?: all.firstOrNull()
    }

    /** A short, friendly label for the model picker: "Qwen3.5 2B · Q2_K_XL · 0.9 GB". */
    fun label(file: File): String {
        val n = displayName(file).removeSuffix(".gguf").removeSuffix(".GGUF")
        val gb = file.length() / 1e9
        val size = if (gb >= 1) String.format(java.util.Locale.US, "%.1f GB", gb) else "${file.length() / 1_000_000} MB"
        return "$n · $size"
    }

    fun dir(context: Context): File {
        val d = File(context.getExternalFilesDir(null), "models")
        if (!d.exists()) d.mkdirs()
        return d
    }

    fun list(context: Context): List<File> =
        listOfNotNull(bundled(context)) +
            dir(context).listFiles { f -> f.isFile && f.name.endsWith(".gguf", ignoreCase = true) }
                ?.sortedWith(Comparator { a, b -> a.length().compareTo(b.length()) })
                .orEmpty()

    /** The adb command that copies a model into this folder. */
    fun pushCommand(context: Context, fileName: String = "Qwen3.5-2B-UD-Q2_K_XL.gguf"): String =
        "adb push $fileName ${dir(context).absolutePath.replace("/storage/emulated/0", "/sdcard")}/"

    /**
     * Copies a model the user picked with the system file picker (for example from
     * Downloads) into the models folder. [onProgress] gets the MB copied so far.
     */
    fun import(context: Context, uri: Uri, onProgress: (Long) -> Unit): File {
        val name = displayName(context, uri)?.substringAfterLast('/')?.let { if (it.endsWith(".gguf", true)) it else "$it.gguf" }
            ?: "imported-model.gguf"
        val target = File(dir(context), name)
        val partial = File(dir(context), "$name.part")
        context.contentResolver.openInputStream(uri).use { input ->
            requireNotNull(input) { "Could not open the file" }
            partial.outputStream().use { out ->
                val buf = ByteArray(1 shl 20)
                var total = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    total += n
                    if (total % (32L shl 20) < n) onProgress(total shr 20)
                }
            }
        }
        if (target.exists()) target.delete()
        partial.renameTo(target)
        return target
    }

    private fun displayName(context: Context, uri: Uri): String? =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
}
