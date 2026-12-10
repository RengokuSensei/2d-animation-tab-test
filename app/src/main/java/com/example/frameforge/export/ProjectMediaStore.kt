package com.example.frameforge.export

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import java.io.File
import java.io.FileOutputStream

/**
 * Persistent app-private media asset storage under `filesDir/frameforge_media/<projectId>/`.
 * Replaces ephemeral `cacheDir` copies so imported video clips and Drawing Stickers survive
 * Android cache trimming and app force-stops across `.ffproj` v3 reloads.
 */
object ProjectMediaStore {

    private const val MEDIA_ROOT = "frameforge_media"

    fun projectMediaDir(context: Context, projectId: String): File {
        val safeId = sanitizeSegment(projectId.ifBlank { "default" })
        return File(File(context.filesDir, MEDIA_ROOT), safeId).apply { mkdirs() }
    }

    fun persistImportedVideo(
        context: Context,
        projectId: String,
        sourceUri: Uri,
        displayName: String
    ): File? {
        val dir = projectMediaDir(context, projectId)
        val ext = displayName.substringAfterLast('.', "mp4")
            .lowercase()
            .filter { it.isLetterOrDigit() }
            .ifBlank { "mp4" }
        val base = sanitizeSegment(displayName.substringBeforeLast('.').ifBlank { "clip" }).take(28)
        val outFile = File(dir, "vid_${base}_${System.currentTimeMillis()}.$ext")
        return try {
            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                FileOutputStream(outFile).use { output ->
                    input.copyTo(output)
                }
            } ?: return null
            if (outFile.exists() && outFile.length() > 0L) outFile else {
                outFile.delete()
                null
            }
        } catch (_: Throwable) {
            outFile.delete()
            null
        }
    }

    fun persistLocalVideoFile(
        context: Context,
        projectId: String,
        sourceFile: File
    ): File? {
        if (!sourceFile.exists() || sourceFile.length() <= 0L) return null
        val dir = projectMediaDir(context, projectId)
        if (sourceFile.parentFile?.absolutePath == dir.absolutePath) return sourceFile
        val ext = sourceFile.extension.ifBlank { "mp4" }
        val base = sanitizeSegment(sourceFile.nameWithoutExtension).take(28)
        val dest = File(dir, "vid_${base}_${System.currentTimeMillis()}.$ext")
        return try {
            sourceFile.copyTo(dest, overwrite = true)
            dest
        } catch (_: Throwable) {
            dest.delete()
            null
        }
    }

    fun persistStickerBitmap(
        context: Context,
        projectId: String,
        stickerId: String,
        bitmap: Bitmap
    ): File? {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return null
        val dir = projectMediaDir(context, projectId)
        val safeStickerId = sanitizeSegment(stickerId.ifBlank { "sticker_${System.currentTimeMillis()}" })
        val target = File(dir, "sticker_${safeStickerId}.png")
        val tmp = File(dir, "sticker_${safeStickerId}.png.tmp")
        return try {
            FileOutputStream(tmp).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
            if (target.exists() && target.length() > 0L) target else null
        } catch (_: Throwable) {
            tmp.delete()
            null
        }
    }

    fun persistImportedAudio(
        context: Context,
        projectId: String,
        sourceUri: Uri,
        displayName: String
    ): File? {
        val dir = projectMediaDir(context, projectId)
        val ext = displayName.substringAfterLast('.', "mp3")
            .lowercase()
            .filter { it.isLetterOrDigit() }
            .ifBlank { "mp3" }
        val base = sanitizeSegment(displayName.substringBeforeLast('.').ifBlank { "audio" }).take(28)
        val outFile = File(dir, "aud_${base}_${System.currentTimeMillis()}.$ext")
        return try {
            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                FileOutputStream(outFile).use { output ->
                    input.copyTo(output)
                }
            } ?: return null
            if (outFile.exists() && outFile.length() > 0L) outFile else {
                outFile.delete()
                null
            }
        } catch (_: Throwable) {
            outFile.delete()
            null
        }
    }

    fun createVoiceoverWavFile(context: Context, projectId: String): File {
        val dir = projectMediaDir(context, projectId)
        return File(dir, "vo_${System.currentTimeMillis()}.wav")
    }

    fun deleteProjectMedia(context: Context, projectId: String): Boolean {
        val safeId = sanitizeSegment(projectId.ifBlank { "default" })
        val dir = File(File(context.filesDir, MEDIA_ROOT), safeId)
        return if (dir.exists()) dir.deleteRecursively() else true
    }

    fun isPersistentMediaPath(context: Context, path: String?): Boolean {
        if (path.isNullOrBlank()) return false
        val root = File(context.filesDir, MEDIA_ROOT).absolutePath
        return path.startsWith(root)
    }

    private fun sanitizeSegment(raw: String): String {
        return raw.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "item" }
    }
}
