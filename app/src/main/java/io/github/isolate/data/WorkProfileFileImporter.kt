package io.github.isolate.data

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * Copies a single user-selected file/photo descriptor into the isolated Work Profile's
 * own MediaStore (Pictures/Isolate or Download/Isolate) with zero broad storage permissions
 * and zero automatic cross-profile access.
 */
object WorkProfileFileImporter {

    fun sanitizeFileName(rawName: String?): String {
        val base = rawName
            ?.substringAfterLast('/')
            ?.substringAfterLast('\\')
            ?.replace(Regex("[^A-Za-z0-9._()\\- ]"), "_")
            ?.trim()
            ?.trimStart('.')
            .orEmpty()
        return base.take(120).ifBlank { "imported_${System.currentTimeMillis()}" }
    }

    fun importDescriptor(
        context: Context,
        rawFileName: String?,
        rawMimeType: String?,
        descriptor: ParcelFileDescriptor
    ): Result<String> {
        val safeName = sanitizeFileName(rawFileName)
        val mime = rawMimeType?.takeIf { it.isNotBlank() } ?: "application/octet-stream"
        val isImage = mime.startsWith("image/", ignoreCase = true)

        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = context.contentResolver
                val collection = if (isImage) {
                    MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                } else {
                    MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                }
                val relativePath = if (isImage) {
                    "${Environment.DIRECTORY_PICTURES}/Isolate"
                } else {
                    "${Environment.DIRECTORY_DOWNLOADS}/Isolate"
                }
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, safeName)
                    put(MediaStore.MediaColumns.MIME_TYPE, mime)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val targetUri = resolver.insert(collection, values)
                    ?: return Result.failure(IllegalStateException("Could not create destination in Work Space"))

                val copied = runCatching {
                    FileInputStream(descriptor.fileDescriptor).use { input ->
                        resolver.openOutputStream(targetUri)?.use { output ->
                            input.copyTo(output)
                        } ?: error("Work Space MediaStore output stream unavailable")
                    }
                    values.clear()
                    values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                    resolver.update(targetUri, values, null, null)
                }

                if (copied.isFailure) {
                    runCatching { resolver.delete(targetUri, null, null) }
                    return Result.failure(copied.exceptionOrNull() ?: IllegalStateException("Copy failed"))
                }

                val folderLabel = if (isImage) "Pictures/Isolate" else "Download/Isolate"
                Result.success("Copied $safeName to Work Space ($folderLabel)")
            } else {
                val dirType = if (isImage) Environment.DIRECTORY_PICTURES else Environment.DIRECTORY_DOWNLOADS
                val baseDir = context.getExternalFilesDir(dirType)
                    ?: context.filesDir
                val targetDir = File(baseDir, "Isolate").apply { mkdirs() }
                val dest = File(targetDir, safeName)
                FileInputStream(descriptor.fileDescriptor).use { input ->
                    FileOutputStream(dest).use { output ->
                        input.copyTo(output)
                    }
                }
                Result.success("Copied $safeName to Work Space (${targetDir.name})")
            }
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            runCatching { descriptor.close() }
        }
    }
}
