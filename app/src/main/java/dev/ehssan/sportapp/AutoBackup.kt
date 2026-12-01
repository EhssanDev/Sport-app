package dev.ehssan.sportapp

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import org.json.JSONObject
import java.util.concurrent.Executors

/**
 * Keeps an always-current copy of the user's data in the device's own public Downloads
 * storage (through MediaStore), outside the app's private sandbox — so the data survives
 * even if the app itself is uninstalled and reinstalled later on the same phone. This runs
 * on its own after every change, with no action from the user.
 *
 * [Backup] (the manual export/import in Settings) is still there for moving data to a
 * different phone or keeping an extra copy somewhere of the user's choosing — this object
 * is the automatic, always-on safety net for "I deleted the app" / "I reinstalled it".
 *
 * Writing the whole JSON (all photos re-encoded as base64 included) on every single change
 * is simple but not the cheapest possible approach — an accepted tradeoff for how small and
 * infrequent real-world usage of this app is, consistent with the rest of this codebase.
 */
object AutoBackup {
    private const val DISPLAY_NAME = "CalEasy_autosave.json"
    private const val RELATIVE_PATH = "Download/CalEasy"
    private const val PREF_URI = "autobackup_uri"

    private val handler = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private var pending: Runnable? = null

    /** Call after any data change. Debounced so a burst of edits (typing, several quick
     *  taps) turns into one write a moment later instead of one per keystroke. */
    fun schedule(ctx: Context) {
        val appCtx = ctx.applicationContext
        pending?.let { handler.removeCallbacks(it) }
        val r = Runnable { io.execute { runCatching { save(appCtx) } } }
        pending = r
        handler.postDelayed(r, 1200)
    }

    /**
     * If this is a fresh install with no data of its own yet, and an autosave copy from a
     * previous install of this app is still sitting in the device's Downloads storage,
     * restores it and returns true. Meant to be called once at startup, before deciding
     * whether to show onboarding.
     */
    fun restoreIfAvailable(ctx: Context): Boolean {
        val appCtx = ctx.applicationContext
        val json = read(appCtx) ?: return false
        return runCatching { Backup.import(appCtx, json) }.getOrDefault(false)
    }

    private fun save(ctx: Context) {
        val json = Backup.export(ctx).toString()
        val resolver = ctx.contentResolver
        val prefs = ctx.getSharedPreferences("sa_cfg", Context.MODE_PRIVATE)
        val existing = prefs.getString(PREF_URI, null)?.let { runCatching { Uri.parse(it) }.getOrNull() }

        if (existing != null) {
            val wrote = runCatching {
                resolver.openOutputStream(existing, "wt")?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                true
            }.getOrDefault(false)
            if (wrote) return
            // The stored entry no longer exists (cleared storage, etc.) — fall through and recreate it.
        }

        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, DISPLAY_NAME)
            put(MediaStore.Downloads.MIME_TYPE, "application/json")
            put(MediaStore.Downloads.RELATIVE_PATH, RELATIVE_PATH)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return
        resolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
        prefs.edit().putString(PREF_URI, uri.toString()).apply()
    }

    private fun read(ctx: Context): JSONObject? {
        val text = findByName(ctx) ?: return null
        return runCatching { JSONObject(text) }.getOrNull()
    }

    /** A fresh install has no stored URI yet (SharedPreferences are gone too), so this
     *  looks the file up by name and folder instead — Android keeps a MediaStore entry's
     *  owning package by its package name, so a reinstalled app regains access to files it
     *  created before, without needing any storage permission. */
    private fun findByName(ctx: Context): String? {
        val resolver = ctx.contentResolver
        val projection = arrayOf(MediaStore.Downloads._ID)
        val selection = "${MediaStore.Downloads.DISPLAY_NAME}=? AND ${MediaStore.Downloads.RELATIVE_PATH}=?"
        val args = arrayOf(DISPLAY_NAME, "$RELATIVE_PATH/")
        return runCatching {
            resolver.query(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI, projection, selection, args,
                "${MediaStore.Downloads.DATE_MODIFIED} DESC"
            )?.use { c ->
                if (c.moveToFirst()) {
                    val uri = ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, c.getLong(0))
                    resolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
                } else null
            }
        }.getOrNull()
    }
}
