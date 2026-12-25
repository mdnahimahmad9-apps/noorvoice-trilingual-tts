package com.noorvoice.tts.engine

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipInputStream

/**
 * Stores the voice model and the custom pronunciation dictionary in the app's
 * internal storage, so both survive restarts and need no APK rebuild.
 */
object ModelStore {

    private const val MODEL_DIR = "tts-model"
    private const val BUNDLED_DIR = "bundled-tts-model"
    private const val BUNDLED_ASSET_DIR = "tts-model"
    private const val CUSTOM_WORDS = "custom_words.txt"

    fun importedDir(context: Context): File = File(context.filesDir, MODEL_DIR)

    fun bundledDir(context: Context): File = File(context.filesDir, BUNDLED_DIR)

    fun customWordsFile(context: Context): File = File(context.filesDir, CUSTOM_WORDS)

    fun hasModel(dir: File): Boolean =
        File(dir, "model.onnx").isFile && File(dir, "tokens.txt").isFile

    /** Imported voice first, then a voice bundled with the APK. Null when none is ready. */
    fun activeModelDir(context: Context): File? {
        val imported = importedDir(context)
        if (hasModel(imported)) return imported
        val bundled = bundledDir(context)
        if (hasModel(bundled)) return bundled
        if (hasBundledAsset(context)) {
            return try {
                copyBundledAssets(context)
                if (hasModel(bundled)) bundled else null
            } catch (t: Throwable) {
                null
            }
        }
        return null
    }

    fun modelSource(context: Context): String = when {
        hasModel(importedDir(context)) -> "imported"
        hasModel(bundledDir(context)) -> "bundled"
        else -> "none"
    }

    fun hasBundledAsset(context: Context): Boolean = try {
        val list = context.assets.list(BUNDLED_ASSET_DIR)
        !list.isNullOrEmpty()
    } catch (t: Throwable) {
        false
    }

    private fun copyBundledAssets(context: Context): File {
        val target = bundledDir(context)
        target.mkdirs()
        val assets = context.assets
        val children = assets.list(BUNDLED_ASSET_DIR).orEmpty()
        for (name in children) {
            copyAsset(assets, "$BUNDLED_ASSET_DIR/$name", File(target, name))
        }
        return target
    }

    private fun copyAsset(
        assets: android.content.res.AssetManager,
        assetPath: String,
        target: File
    ) {
        assets.open(assetPath).use { input ->
            FileOutputStream(target).use { output -> input.copyTo(output) }
        }
    }

    /**
     * Copy the picked files into the model directory. Supports separate
     * model.onnx / tokens.txt / lexicon.txt files and a .zip that contains them.
     */
    fun import(context: Context, uris: List<Uri>): Boolean {
        val target = importedDir(context)
        val staging = File(context.cacheDir, "model-import")
        staging.deleteRecursively()
        staging.mkdirs()

        for (uri in uris) {
            val name = queryName(context, uri) ?: "model.onnx"
            val destination = File(staging, name)
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(destination).use { output -> input.copyTo(output) }
            } ?: continue
            if (name.endsWith(".zip", ignoreCase = true)) {
                unzip(destination, staging)
            }
        }

        val model = findFirst(staging, "model.onnx")
        val tokens = findFirst(staging, "tokens.txt")
        if (model == null || tokens == null) {
            staging.deleteRecursively()
            return false
        }

        target.deleteRecursively()
        target.mkdirs()
        model.copyTo(File(target, "model.onnx"), overwrite = true)
        tokens.copyTo(File(target, "tokens.txt"), overwrite = true)
        findFirst(staging, "lexicon.txt")?.copyTo(File(target, "lexicon.txt"), overwrite = true)
        findFirst(staging, "dict.txt")?.copyTo(File(target, "dict.txt"), overwrite = true)
        staging.deleteRecursively()
        return true
    }

    fun clearImportedModel(context: Context) {
        importedDir(context).deleteRecursively()
    }

    fun readCustomWords(context: Context): String {
        val file = customWordsFile(context)
        return if (file.isFile) file.readText() else ""
    }

    fun writeCustomWords(context: Context, text: String) {
        customWordsFile(context).writeText(text)
    }

    private fun queryName(context: Context, uri: Uri): String? {
        if (uri.scheme == "file") return uri.lastPathSegment
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (index >= 0) return cursor.getString(index)
            }
        }
        return uri.lastPathSegment
    }

    private fun findFirst(root: File, name: String): File? {
        if (!root.exists()) return null
        return root.walkTopDown().firstOrNull {
            it.isFile && it.name.equals(name, ignoreCase = true)
        }
    }

    private fun unzip(zip: File, target: File) {
        try {
            ZipInputStream(zip.inputStream().buffered()).use { input ->
                while (true) {
                    val entry = input.nextEntry ?: break
                    if (entry.isDirectory) continue
                    val safeName = entry.name.substringAfterLast('/')
                    if (safeName.isEmpty()) continue
                    val out = File(target, safeName)
                    FileOutputStream(out).use { output -> input.copyTo(output) }
                }
            }
        } catch (t: Throwable) {
            // Ignore a broken zip; the missing files are reported by the caller.
        }
    }
}
