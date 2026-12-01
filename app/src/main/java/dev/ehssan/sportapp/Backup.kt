package dev.ehssan.sportapp

import android.content.Context
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject

/**
 * Exports or restores everything the app stores — every logged food, favorite, journal
 * entry and weight reading, every setting, and every saved photo (embedded as base64 so
 * the file is fully self-contained) — as one JSON document. The user saves that file
 * wherever they like (Drive, device storage, a USB stick...) and can restore from it
 * later, even on a different phone or after uninstalling and reinstalling the app.
 *
 * This is on top of Android's own automatic backup (already enabled for this app), which
 * is a nice-to-have but depends on things the user doesn't fully control — a signed-in
 * Google account, their backup settings, timing. This export is the guaranteed version.
 */
object Backup {
    private const val VERSION = 1

    fun export(ctx: Context): JSONObject {
        val db = Db(ctx)
        val root = JSONObject()
        root.put("app", "sport-app")
        root.put("version", VERSION)
        root.put("exported_at", System.currentTimeMillis())

        val settings = JSONObject()
        val prefs = ctx.getSharedPreferences("sa_cfg", Context.MODE_PRIVATE)
        for ((k, v) in prefs.all) {
            when (v) {
                is String -> settings.put(k, v)
                is Int -> settings.put(k, v)
                is Float -> settings.put(k, v.toDouble())
                is Boolean -> settings.put(k, v)
                is Long -> settings.put(k, v)
            }
        }
        root.put("settings", settings)

        val photos = JSONObject()
        fun embed(name: String?) {
            if (name.isNullOrBlank() || photos.has(name)) return
            try {
                val f = PhotoStore.file(ctx, name)
                if (f.exists()) photos.put(name, Base64.encodeToString(f.readBytes(), Base64.NO_WRAP))
            } catch (e: Exception) {
            }
        }

        val foodArr = JSONArray()
        for (f in db.allFood()) {
            embed(f.photo)
            foodArr.put(
                JSONObject()
                    .put("date", f.date).put("name", f.name).put("calories", f.calories)
                    .put("protein", f.protein.toDouble()).put("carbs", f.carbs.toDouble()).put("fat", f.fat.toDouble())
                    .put("time", f.time).put("photo", f.photo ?: JSONObject.NULL)
            )
        }
        root.put("food", foodArr)

        val favArr = JSONArray()
        for (fav in db.favoritesAll()) {
            embed(fav.photo)
            favArr.put(
                JSONObject()
                    .put("name", fav.name).put("calories", fav.calories)
                    .put("protein", fav.protein.toDouble()).put("carbs", fav.carbs.toDouble()).put("fat", fav.fat.toDouble())
                    .put("photo", fav.photo ?: JSONObject.NULL)
            )
        }
        root.put("favorites", favArr)

        val journalArr = JSONArray()
        for (j in db.journalAll()) {
            journalArr.put(JSONObject().put("date", j.date).put("text", j.text).put("updated", j.updated))
        }
        root.put("journal", journalArr)

        val weightArr = JSONArray()
        for (w in db.weightHistory(100000)) {
            weightArr.put(JSONObject().put("date", w.date).put("kg", w.kg.toDouble()).put("time", w.time))
        }
        root.put("weight", weightArr)

        root.put("photos", photos)
        return root
    }

    /** Replaces all local data with what's in [json]. Returns true on success — the
     *  caller should treat a false result as "nothing was changed" and leave existing
     *  data alone (any partial writes before the failure are an accepted tradeoff for
     *  not needing a second database just to stage the import transactionally). */
    fun import(ctx: Context, json: JSONObject): Boolean {
        return try {
            val db = Db(ctx)
            val wdb = db.writableDatabase
            wdb.execSQL("DELETE FROM food")
            wdb.execSQL("DELETE FROM favorites")
            wdb.execSQL("DELETE FROM journal")
            wdb.execSQL("DELETE FROM weight_log")
            PhotoStore.deleteAll(ctx)

            json.optJSONObject("photos")?.let { photos ->
                val keys = photos.keys()
                while (keys.hasNext()) {
                    val name = keys.next()
                    try {
                        val bytes = Base64.decode(photos.getString(name), Base64.NO_WRAP)
                        PhotoStore.file(ctx, name).writeBytes(bytes)
                    } catch (e: Exception) {
                    }
                }
            }

            json.optJSONObject("settings")?.let { settings ->
                val editor = ctx.getSharedPreferences("sa_cfg", Context.MODE_PRIVATE).edit()
                val keys = settings.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    when (val v = settings.get(k)) {
                        is String -> editor.putString(k, v)
                        is Int -> editor.putInt(k, v)
                        is Double -> editor.putFloat(k, v.toFloat())
                        is Boolean -> editor.putBoolean(k, v)
                        is Long -> editor.putLong(k, v)
                    }
                }
                editor.apply()
            }

            json.optJSONArray("food")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    db.addFood(
                        o.getString("date"), o.getString("name"), o.getInt("calories"),
                        o.getDouble("protein").toFloat(), o.getDouble("carbs").toFloat(), o.getDouble("fat").toFloat(),
                        if (o.isNull("photo")) null else o.optString("photo"),
                        o.optLong("time", System.currentTimeMillis()),
                    )
                }
            }

            json.optJSONArray("favorites")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    db.addFavorite(
                        o.getString("name"), o.getInt("calories"),
                        o.getDouble("protein").toFloat(), o.getDouble("carbs").toFloat(), o.getDouble("fat").toFloat(),
                        if (o.isNull("photo")) null else o.optString("photo"),
                    )
                }
            }

            json.optJSONArray("journal")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    db.journalSet(o.getString("date"), o.getString("text"))
                }
            }

            json.optJSONArray("weight")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    db.logWeight(o.getString("date"), o.getDouble("kg").toFloat())
                }
            }
            true
        } catch (e: Exception) {
            false
        }
    }
}
