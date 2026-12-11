// FrameForge (AGPL-3.0-only).
// Phase 5C-1: System + custom SAF-imported (.ttf/.otf) FontLibrary.

package com.example.frameforge.text

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class FontSpec(
    val id: String,
    val displayName: String,
    val isCustom: Boolean = false,
    val filePath: String? = null
)

object FontLibrary {
    private const val FONTS_DIR = "frameforge_fonts"
    private const val INDEX_FILE = "fonts_index.json"

    val builtInFonts: List<FontSpec> = listOf(
        FontSpec(id = "sans_bold", displayName = "Sans Bold"),
        FontSpec(id = "sans", displayName = "Sans Regular"),
        FontSpec(id = "sans_condensed", displayName = "Sans Condensed"),
        FontSpec(id = "serif_bold", displayName = "Serif Bold"),
        FontSpec(id = "serif", displayName = "Serif Regular"),
        FontSpec(id = "mono", displayName = "Monospace")
    )

    private val typefaceCache = ConcurrentHashMap<String, Typeface>()

    @Volatile
    var fontEpoch: Int = 0
        private set

    fun listFonts(context: Context): List<FontSpec> {
        return builtInFonts + loadCustomFontSpecs(context)
    }

    fun importFontFromUri(context: Context, uri: Uri, rawDisplayName: String?): FontSpec? {
        val cleanName = (rawDisplayName ?: "Custom Font")
            .substringAfterLast('/')
            .trim()
            .ifEmpty { "CustomFont.ttf" }
        val lower = cleanName.lowercase()
        val ext = when {
            lower.endsWith(".otf") -> "otf"
            lower.endsWith(".ttf") -> "ttf"
            else -> "ttf"
        }
        val fontsDir = File(context.filesDir, FONTS_DIR).apply { mkdirs() }
        val fontId = "custom_${UUID.randomUUID().toString().take(8)}"
        val destFile = File(fontsDir, "$fontId.$ext")
        val copied = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                destFile.outputStream().use { output -> input.copyTo(output) }
            }
            destFile.exists() && destFile.length() > 128L
        }.getOrDefault(false)
        if (!copied) {
            runCatching { destFile.delete() }
            return null
        }

        // Validate that Android can actually parse the font file
        val tf = runCatching { Typeface.createFromFile(destFile) }.getOrNull()
        if (tf == null) {
            runCatching { destFile.delete() }
            return null
        }

        val label = cleanName.removeSuffix(".ttf").removeSuffix(".TTF")
            .removeSuffix(".otf").removeSuffix(".OTF")
            .ifBlank { "Custom Font" }
        val spec = FontSpec(
            id = fontId,
            displayName = label,
            isCustom = true,
            filePath = destFile.absolutePath
        )
        val existing = loadCustomFontSpecs(context).filterNot { it.id == fontId }
        saveCustomFontSpecs(context, existing + spec)
        typefaceCache[fontId] = tf
        fontEpoch++
        return spec
    }

    fun deleteCustomFont(context: Context, fontId: String): Boolean {
        val current = loadCustomFontSpecs(context)
        val target = current.firstOrNull { it.id == fontId } ?: return false
        target.filePath?.let { runCatching { File(it).delete() } }
        saveCustomFontSpecs(context, current.filterNot { it.id == fontId })
        typefaceCache.remove(fontId)
        fontEpoch++
        return true
    }

    fun resolveTypeface(context: Context, fontId: String): Typeface {
        typefaceCache[fontId]?.let { return it }

        val builtIn = when (fontId) {
            "sans_bold" -> Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            "sans" -> Typeface.SANS_SERIF
            "sans_condensed" -> Typeface.create("sans-serif-condensed", Typeface.BOLD)
            "serif_bold" -> Typeface.create(Typeface.SERIF, Typeface.BOLD)
            "serif" -> Typeface.SERIF
            "mono" -> Typeface.MONOSPACE
            else -> null
        }
        if (builtIn != null) {
            typefaceCache[fontId] = builtIn
            return builtIn
        }

        val customSpec = loadCustomFontSpecs(context).firstOrNull { it.id == fontId }
        val customTf = customSpec?.filePath?.let { path ->
            val f = File(path)
            if (f.exists()) runCatching { Typeface.createFromFile(f) }.getOrNull() else null
        }
        val resolved = customTf ?: Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        typefaceCache[fontId] = resolved
        return resolved
    }

    private fun loadCustomFontSpecs(context: Context): List<FontSpec> {
        val indexFile = File(File(context.filesDir, FONTS_DIR), INDEX_FILE)
        if (!indexFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(indexFile.readText())
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id", "")
                    val path = obj.optString("filePath", "")
                    if (id.isNotBlank() && path.isNotBlank() && File(path).exists()) {
                        add(
                            FontSpec(
                                id = id,
                                displayName = obj.optString("displayName", "Custom Font"),
                                isCustom = true,
                                filePath = path
                            )
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun saveCustomFontSpecs(context: Context, specs: List<FontSpec>) {
        val dir = File(context.filesDir, FONTS_DIR).apply { mkdirs() }
        val indexFile = File(dir, INDEX_FILE)
        val arr = JSONArray()
        specs.forEach { spec ->
            arr.put(JSONObject().apply {
                put("id", spec.id)
                put("displayName", spec.displayName)
                put("filePath", spec.filePath ?: "")
            })
        }
        runCatching { indexFile.writeText(arr.toString(2)) }
    }
}
