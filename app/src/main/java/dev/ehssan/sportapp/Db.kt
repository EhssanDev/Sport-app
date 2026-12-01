package dev.ehssan.sportapp

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class Food(val id: Long, val date: String, val name: String, val calories: Int, val protein: Float, val carbs: Float, val fat: Float, val time: Long, val photo: String? = null)
data class Totals(val calories: Int, val protein: Float, val carbs: Float, val fat: Float)
data class JournalEntry(val date: String, val text: String, val updated: Long)
data class Favorite(val id: Long, val name: String, val calories: Int, val protein: Float, val carbs: Float, val fat: Float, val photo: String? = null)
data class WeightEntry(val date: String, val kg: Float, val time: Long)

class Db(ctx: Context) : SQLiteOpenHelper(ctx, "sport.db", null, 4) {
    private val appCtx = ctx.applicationContext

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE food (id INTEGER PRIMARY KEY AUTOINCREMENT, date TEXT NOT NULL, " +
                "name TEXT NOT NULL, calories INTEGER NOT NULL, protein REAL NOT NULL, carbs REAL NOT NULL, " +
                "fat REAL NOT NULL, time INTEGER NOT NULL, photo TEXT)"
        )
        db.execSQL("CREATE INDEX idx_food_date ON food(date)")
        db.execSQL(
            "CREATE TABLE journal (date TEXT PRIMARY KEY, text TEXT NOT NULL, updated INTEGER NOT NULL)"
        )
        createFavorites(db)
        createWeightLog(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) createFavorites(db)
        if (oldVersion < 3) createWeightLog(db)
        if (oldVersion < 4) {
            db.execSQL("ALTER TABLE food ADD COLUMN photo TEXT")
            db.execSQL("ALTER TABLE favorites ADD COLUMN photo TEXT")
        }
    }

    private fun createFavorites(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS favorites (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, " +
                "calories INTEGER NOT NULL, protein REAL NOT NULL, carbs REAL NOT NULL, fat REAL NOT NULL, " +
                "added INTEGER NOT NULL, photo TEXT)"
        )
    }

    private fun createWeightLog(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS weight_log (date TEXT PRIMARY KEY, kg REAL NOT NULL, time INTEGER NOT NULL)"
        )
    }

    // ---------- food ----------

    fun addFood(date: String, name: String, calories: Int, protein: Float, carbs: Float, fat: Float, photo: String? = null, time: Long = System.currentTimeMillis()): Long {
        val cv = ContentValues()
        cv.put("date", date)
        cv.put("name", name)
        cv.put("calories", calories)
        cv.put("protein", protein)
        cv.put("carbs", carbs)
        cv.put("fat", fat)
        cv.put("time", time)
        cv.put("photo", photo)
        val id = writableDatabase.insert("food", null, cv)
        AutoBackup.schedule(appCtx)
        return id
    }

    /** Every food row ever logged, oldest first — used for full-data export/backup. */
    fun allFood(): List<Food> {
        val out = ArrayList<Food>()
        val c = readableDatabase.query(
            "food", arrayOf("id", "date", "name", "calories", "protein", "carbs", "fat", "time", "photo"),
            null, null, null, null, "time ASC"
        )
        c.use {
            while (it.moveToNext()) {
                out.add(
                    Food(
                        it.getLong(0), it.getString(1), it.getString(2), it.getInt(3),
                        it.getFloat(4), it.getFloat(5), it.getFloat(6), it.getLong(7), it.getString(8)
                    )
                )
            }
        }
        return out
    }

    /** The photo filename of a food row, if any — needed so deleteFood can also remove the file. */
    fun foodPhoto(id: Long): String? {
        val c = readableDatabase.query("food", arrayOf("photo"), "id=?", arrayOf(id.toString()), null, null, null)
        c.use { if (it.moveToFirst()) return it.getString(0) }
        return null
    }

    /** True if any food or favorite row still references this photo filename. The same photo is
     *  often saved on both a food entry and its favorite twin, so a row's file is only safe to
     *  delete from disk once nothing else points at it. */
    fun photoStillUsed(photo: String): Boolean {
        val c1 = readableDatabase.query("food", arrayOf("id"), "photo=?", arrayOf(photo), null, null, null, "1")
        c1.use { if (it.moveToFirst()) return true }
        val c2 = readableDatabase.query("favorites", arrayOf("id"), "photo=?", arrayOf(photo), null, null, null, "1")
        c2.use { if (it.moveToFirst()) return true }
        return false
    }

    fun deleteFood(id: Long) {
        writableDatabase.delete("food", "id=?", arrayOf(id.toString()))
        AutoBackup.schedule(appCtx)
    }

    fun foodForDate(date: String): List<Food> {
        val out = ArrayList<Food>()
        val c = readableDatabase.query(
            "food", arrayOf("id", "date", "name", "calories", "protein", "carbs", "fat", "time", "photo"),
            "date=?", arrayOf(date), null, null, "time ASC"
        )
        c.use {
            while (it.moveToNext()) {
                out.add(
                    Food(
                        it.getLong(0), it.getString(1), it.getString(2), it.getInt(3),
                        it.getFloat(4), it.getFloat(5), it.getFloat(6), it.getLong(7), it.getString(8)
                    )
                )
            }
        }
        return out
    }

    fun totalsForDate(date: String): Totals {
        val c = readableDatabase.rawQuery(
            "SELECT COALESCE(SUM(calories),0), COALESCE(SUM(protein),0), COALESCE(SUM(carbs),0), COALESCE(SUM(fat),0) " +
                "FROM food WHERE date=?",
            arrayOf(date)
        )
        c.use {
            if (it.moveToFirst()) return Totals(it.getInt(0), it.getFloat(1), it.getFloat(2), it.getFloat(3))
        }
        return Totals(0, 0f, 0f, 0f)
    }

    /** Calories eaten per day for a list of date keys, for the 7-day strip. Missing dates are omitted. */
    fun totalsForDates(dates: List<String>): Map<String, Int> {
        if (dates.isEmpty()) return emptyMap()
        val ph = dates.joinToString(",") { "?" }
        val out = HashMap<String, Int>()
        val c = readableDatabase.rawQuery(
            "SELECT date, SUM(calories) FROM food WHERE date IN ($ph) GROUP BY date", dates.toTypedArray()
        )
        c.use { while (it.moveToNext()) out[it.getString(0)] = it.getInt(1) }
        return out
    }

    /** Most recently used distinct food entries (by name+calories), for one-tap quick add. */
    fun recentFoods(limit: Int = 12): List<Food> {
        val out = ArrayList<Food>()
        val c = readableDatabase.rawQuery(
            "SELECT name, calories, protein, carbs, fat, MAX(time) AS t FROM food " +
                "GROUP BY name, calories ORDER BY t DESC LIMIT ?",
            arrayOf(limit.toString())
        )
        c.use {
            while (it.moveToNext()) {
                out.add(Food(0, "", it.getString(0), it.getInt(1), it.getFloat(2), it.getFloat(3), it.getFloat(4), it.getLong(5)))
            }
        }
        return out
    }

    // ---------- journal ----------

    fun journalGet(date: String): String {
        val c = readableDatabase.query("journal", arrayOf("text"), "date=?", arrayOf(date), null, null, null)
        c.use { if (it.moveToFirst()) return it.getString(0) }
        return ""
    }

    fun journalSet(date: String, text: String) {
        if (text.isBlank()) {
            writableDatabase.delete("journal", "date=?", arrayOf(date))
            AutoBackup.schedule(appCtx)
            return
        }
        val cv = ContentValues()
        cv.put("date", date)
        cv.put("text", text)
        cv.put("updated", System.currentTimeMillis())
        writableDatabase.insertWithOnConflict("journal", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        AutoBackup.schedule(appCtx)
    }

    fun journalAll(): List<JournalEntry> {
        val out = ArrayList<JournalEntry>()
        val c = readableDatabase.query(
            "journal", arrayOf("date", "text", "updated"), null, null, null, null, "date DESC"
        )
        c.use { while (it.moveToNext()) out.add(JournalEntry(it.getString(0), it.getString(1), it.getLong(2))) }
        return out
    }

    // ---------- favorites (foods eaten regularly, added once then one-tap every day) ----------

    fun addFavorite(name: String, calories: Int, protein: Float, carbs: Float, fat: Float, photo: String? = null): Long {
        val cv = ContentValues()
        cv.put("name", name)
        cv.put("calories", calories)
        cv.put("protein", protein)
        cv.put("carbs", carbs)
        cv.put("fat", fat)
        cv.put("added", System.currentTimeMillis())
        cv.put("photo", photo)
        val id = writableDatabase.insert("favorites", null, cv)
        AutoBackup.schedule(appCtx)
        return id
    }

    fun favoritePhoto(id: Long): String? {
        val c = readableDatabase.query("favorites", arrayOf("photo"), "id=?", arrayOf(id.toString()), null, null, null)
        c.use { if (it.moveToFirst()) return it.getString(0) }
        return null
    }

    fun deleteFavorite(id: Long) {
        writableDatabase.delete("favorites", "id=?", arrayOf(id.toString()))
        AutoBackup.schedule(appCtx)
    }

    fun favoritesAll(): List<Favorite> {
        val out = ArrayList<Favorite>()
        val c = readableDatabase.query(
            "favorites", arrayOf("id", "name", "calories", "protein", "carbs", "fat", "photo"),
            null, null, null, null, "added ASC"
        )
        c.use {
            while (it.moveToNext()) {
                out.add(Favorite(it.getLong(0), it.getString(1), it.getInt(2), it.getFloat(3), it.getFloat(4), it.getFloat(5), it.getString(6)))
            }
        }
        return out
    }

    fun favorite(id: Long): Favorite? {
        val c = readableDatabase.query(
            "favorites", arrayOf("id", "name", "calories", "protein", "carbs", "fat", "photo"),
            "id=?", arrayOf(id.toString()), null, null, null
        )
        c.use { if (it.moveToFirst()) return Favorite(it.getLong(0), it.getString(1), it.getInt(2), it.getFloat(3), it.getFloat(4), it.getFloat(5), it.getString(6)) }
        return null
    }

    // ---------- weight log (one entry per day; logging again the same day overwrites it) ----------

    fun logWeight(date: String, kg: Float) {
        val cv = ContentValues()
        cv.put("date", date)
        cv.put("kg", kg)
        cv.put("time", System.currentTimeMillis())
        writableDatabase.insertWithOnConflict("weight_log", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        AutoBackup.schedule(appCtx)
    }

    fun deleteWeightEntry(date: String) {
        writableDatabase.delete("weight_log", "date=?", arrayOf(date))
        AutoBackup.schedule(appCtx)
    }

    fun weightHistory(limit: Int = 200): List<WeightEntry> {
        val out = ArrayList<WeightEntry>()
        val c = readableDatabase.query(
            "weight_log", arrayOf("date", "kg", "time"), null, null, null, null, "date DESC", limit.toString()
        )
        c.use { while (it.moveToNext()) out.add(WeightEntry(it.getString(0), it.getFloat(1), it.getLong(2))) }
        return out
    }

    /** The most recently logged weight, if any. */
    fun latestWeight(): WeightEntry? {
        val c = readableDatabase.query(
            "weight_log", arrayOf("date", "kg", "time"), null, null, null, null, "date DESC", "1"
        )
        c.use { if (it.moveToFirst()) return WeightEntry(it.getString(0), it.getFloat(1), it.getLong(2)) }
        return null
    }

    /** The very first logged weight — the starting point progress is measured against. */
    fun firstWeight(): WeightEntry? {
        val c = readableDatabase.query(
            "weight_log", arrayOf("date", "kg", "time"), null, null, null, null, "date ASC", "1"
        )
        c.use { if (it.moveToFirst()) return WeightEntry(it.getString(0), it.getFloat(1), it.getLong(2)) }
        return null
    }
}
