package dev.ehssan.sportapp

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class Food(val id: Long, val date: String, val name: String, val calories: Int, val protein: Float, val carbs: Float, val fat: Float, val time: Long)
data class Totals(val calories: Int, val protein: Float, val carbs: Float, val fat: Float)
data class JournalEntry(val date: String, val text: String, val updated: Long)

class Db(ctx: Context) : SQLiteOpenHelper(ctx, "sport.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE food (id INTEGER PRIMARY KEY AUTOINCREMENT, date TEXT NOT NULL, " +
                "name TEXT NOT NULL, calories INTEGER NOT NULL, protein REAL NOT NULL, carbs REAL NOT NULL, " +
                "fat REAL NOT NULL, time INTEGER NOT NULL)"
        )
        db.execSQL("CREATE INDEX idx_food_date ON food(date)")
        db.execSQL(
            "CREATE TABLE journal (date TEXT PRIMARY KEY, text TEXT NOT NULL, updated INTEGER NOT NULL)"
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}

    // ---------- food ----------

    fun addFood(date: String, name: String, calories: Int, protein: Float, carbs: Float, fat: Float): Long {
        val cv = ContentValues()
        cv.put("date", date)
        cv.put("name", name)
        cv.put("calories", calories)
        cv.put("protein", protein)
        cv.put("carbs", carbs)
        cv.put("fat", fat)
        cv.put("time", System.currentTimeMillis())
        return writableDatabase.insert("food", null, cv)
    }

    fun deleteFood(id: Long) {
        writableDatabase.delete("food", "id=?", arrayOf(id.toString()))
    }

    fun foodForDate(date: String): List<Food> {
        val out = ArrayList<Food>()
        val c = readableDatabase.query(
            "food", arrayOf("id", "date", "name", "calories", "protein", "carbs", "fat", "time"),
            "date=?", arrayOf(date), null, null, "time ASC"
        )
        c.use {
            while (it.moveToNext()) {
                out.add(
                    Food(
                        it.getLong(0), it.getString(1), it.getString(2), it.getInt(3),
                        it.getFloat(4), it.getFloat(5), it.getFloat(6), it.getLong(7)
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
            return
        }
        val cv = ContentValues()
        cv.put("date", date)
        cv.put("text", text)
        cv.put("updated", System.currentTimeMillis())
        writableDatabase.insertWithOnConflict("journal", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun journalAll(): List<JournalEntry> {
        val out = ArrayList<JournalEntry>()
        val c = readableDatabase.query(
            "journal", arrayOf("date", "text", "updated"), null, null, null, null, "date DESC"
        )
        c.use { while (it.moveToNext()) out.add(JournalEntry(it.getString(0), it.getString(1), it.getLong(2))) }
        return out
    }
}
