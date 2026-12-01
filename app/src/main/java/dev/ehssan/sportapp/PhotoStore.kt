package dev.ehssan.sportapp

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream

/**
 * Stores food/favorite photos as small JPEGs in the app's own files dir
 * (dev.ehssan.sportapp/files/food_photos/). Only the filename is kept in
 * the database — resolve it against [dir] whenever loading.
 */
object PhotoStore {
    private const val SUBDIR = "food_photos"
    private const val MAX_DIM = 1024

    fun dir(ctx: Context): File {
        val d = File(ctx.filesDir, SUBDIR)
        if (!d.exists()) d.mkdirs()
        return d
    }

    fun newFile(ctx: Context): File = File(dir(ctx), "img_${System.currentTimeMillis()}.jpg")

    fun uriFor(ctx: Context, file: File): Uri =
        FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)

    fun file(ctx: Context, name: String): File = File(dir(ctx), name)

    fun delete(ctx: Context, name: String?) {
        if (name.isNullOrBlank()) return
        try {
            file(ctx, name).delete()
        } catch (e: Exception) {
            // best-effort — a missing file is not an error here
        }
    }

    fun deleteAll(ctx: Context) {
        try {
            dir(ctx).listFiles()?.forEach { it.delete() }
        } catch (e: Exception) {
        }
    }

    /** Downsamples a full-resolution camera capture in place, so a food photo doesn't cost several MB. */
    fun shrinkInPlace(file: File) {
        try {
            val bmp = decodeSampled(file, MAX_DIM) ?: return
            FileOutputStream(file).use { out -> bmp.compress(Bitmap.CompressFormat.JPEG, 85, out) }
            bmp.recycle()
        } catch (e: Exception) {
            // keep the original file if shrinking fails — better a large photo than none
        }
    }

    /** Copies a gallery-picked image (content:// Uri) into our own storage as a downsized JPEG. */
    fun importFromUri(ctx: Context, uri: Uri): String? {
        return try {
            val target = newFile(ctx)
            ctx.contentResolver.openInputStream(uri)?.use { input ->
                val bytes = input.readBytes()
                val opts = BitmapFactory.Options()
                opts.inJustDecodeBounds = true
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                var sample = 1
                while (opts.outWidth / sample > MAX_DIM || opts.outHeight / sample > MAX_DIM) sample *= 2
                val opts2 = BitmapFactory.Options()
                opts2.inSampleSize = sample
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts2) ?: return null
                FileOutputStream(target).use { out -> bmp.compress(Bitmap.CompressFormat.JPEG, 85, out) }
                bmp.recycle()
            } ?: return null
            target.name
        } catch (e: Exception) {
            null
        }
    }

    fun loadThumbnail(ctx: Context, name: String?, maxDimPx: Int): Bitmap? {
        if (name.isNullOrBlank()) return null
        val f = file(ctx, name)
        if (!f.exists()) return null
        return decodeSampled(f, maxDimPx)
    }

    private fun decodeSampled(file: File, maxDim: Int): Bitmap? {
        val opts = BitmapFactory.Options()
        opts.inJustDecodeBounds = true
        BitmapFactory.decodeFile(file.absolutePath, opts)
        if (opts.outWidth <= 0 || opts.outHeight <= 0) return null
        var sample = 1
        while (opts.outWidth / sample > maxDim || opts.outHeight / sample > maxDim) sample *= 2
        val opts2 = BitmapFactory.Options()
        opts2.inSampleSize = sample
        return BitmapFactory.decodeFile(file.absolutePath, opts2)
    }
}
