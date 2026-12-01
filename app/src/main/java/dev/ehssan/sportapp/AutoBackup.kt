package dev.ehssan.sportapp

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import org.json.JSONObject
import java.util.concurrent.Executors

/**
 * Keeps an always-current copy of the user's data outside the app's own private sandbox,
 * with no account or login of any kind involved — so the data survives the app being
 * uninstalled and reinstalled, or its storage cleared from Android's own Settings screen.
 *
 * There are two layers, because Android's own cleanup rules make a single layer unreliable:
 *
 * 1. A **user-picked file** ([PREF_TARGET_URI]) — the file the user picked once, either by
 *    exporting a backup or by restoring one (see [MainActivity.exportBackup] /
 *    [MainActivity.readBackupFrom]). Once that exists, every change is silently re-saved to
 *    that same file, with zero further action from the user — and critically, a file the
 *    user picked through the system's own file/folder UI is treated by Android as the
 *    user's file, not the app's, so clearing the app's storage or uninstalling it does NOT
 *    delete it. This is the layer that actually survives everything asked for.
 *
 * 2. A **best-effort fallback** using MediaStore's public Downloads collection, for anyone
 *    who hasn't exported or restored a backup yet. This still helps in many cases, but
 *    Android treats files an app inserts directly into MediaStore (as opposed to ones the
 *    user picked by hand) as the app's own contributed media, and increasingly cleans those
 *    up too when the app's storage is cleared or it's uninstalled — exactly what happened
 *    when this was tried. It's kept as a safety net, not a guarantee.
 *
 * Writing the whole JSON (all photos re-encoded as base64 included) on every single change
 * is simple but not the cheapest possible approach — an accepted tradeoff for how small and
 * infrequent real-world usage of this app is, consistent with the rest of this codebase.
 */
object AutoBackup {
    private const val DISPLAY_NAME = "CalEasy_autosave.json"
    private const val RELATIVE_PATH = "Download/CalEasy"
    private const val PREF_URI = "autobackup_uri"
    private const val PREF_TARGET_URI = "autobackup_target_uri"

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

    /** Call once, right after the user exports or restores a backup to/from [uri] — makes
     *  that file the ongoing autosave target from now on, with no further prompts, by
     *  asking Android to remember this app's permission to it across restarts (and, unlike
     *  [save]'s MediaStore fallback, across the app being deleted and reinstalled too). */
    fun setTarget(ctx: Context, uri: Uri) {
        runCatching {
            ctx.contentResolver.takePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        }
        ctx.getSharedPreferences("sa_cfg", Context.MODE_PRIVATE).edit().putString(PREF_TARGET_URI, uri.toString()).apply()
    }

    /** True once the user has exported or restored a backup at least once, i.e. autosave is
     *  now writing to a file of their own choosing rather than just the best-effort fallback. */
    fun hasTarget(ctx: Context): Boolean =
        ctx.getSharedPreferences("sa_cfg", Context.MODE_PRIVATE).getString(PREF_TARGET_URI, null) != null

    /**
     * If this is a fresh install with no data of its own yet, and an autosave copy from a
     * previous install of this app is still sitting in the device's Downloads storage,
     * restores it and returns true. Meant to be called once at startup, before deciding
     * whether to show onboarding. This only ever finds the best-effort MediaStore copy —
     * the user-picked file (the reliable one) needs one tap to pick again after a
     * reinstall, since Android revokes this app's permission to it when the app is
     * uninstalled (the file itself is untouched; see [MainActivity.showFirstRunLanguagePicker]
     * for that one-tap restore entry point).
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

        // The reliable layer: a file the user picked by hand (export or restore). Try this first.
        val target = prefs.getString(PREF_TARGET_URI, null)?.let { runCatching { Uri.parse(it) }.getOrNull() }
        if (target != null) {
            val wrote = runCatching {
                resolver.openOutputStream(target, "wt")?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                true
            }.getOrDefault(false)
            if (wrote) return
            // Permission was revoked or the file is gone — fall through to the fallback below
            // for this save, but keep the stored target: a future export/import will fix it.
        }

        // The best-effort fallback: the app's own MediaStore contribution.
        val existing = prefs.getString(PREF_URI, null)?.let { runCatching { Uri.parse(it) }.getOrNull() }
        if (existing != null) {
            val wrote = runCatching {
                resolver.openOutputStream(existing, "wt")?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                true
            }.getOrDefault(false)
            if (wrote) return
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
     *  looks the file up by name and folder instead — on many devices a reinstalled app
     *  regains access to MediaStore entries it created before, by package name, without
     *  needing any storage permission; where that's not the case, this simply finds nothing
     *  and [restoreIfAvailable] returns false. */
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
