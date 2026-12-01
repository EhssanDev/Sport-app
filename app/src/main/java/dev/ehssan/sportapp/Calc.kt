package dev.ehssan.sportapp

import android.content.Context
import kotlin.math.roundToInt

/** Local-only profile (age/sex/height/weight/activity/goal), kept in SharedPreferences —
 *  there's just one row of it, same pattern as the pairing config in the other kiosk apps. */
object Profile {
    private const val P = "sa_cfg"

    const val GOAL_LOSE = 0
    const val GOAL_MAINTAIN = 1
    const val GOAL_GAIN = 2

    private fun prefs(c: Context) = c.getSharedPreferences(P, Context.MODE_PRIVATE)

    fun isSet(c: Context): Boolean {
        val p = prefs(c)
        return p.getInt("age", 0) > 0 && p.getFloat("height", 0f) > 0f && p.getFloat("weight", 0f) > 0f
    }

    fun sex(c: Context) = prefs(c).getString("sex", "m") ?: "m"
    fun age(c: Context) = prefs(c).getInt("age", 30)
    fun heightCm(c: Context) = prefs(c).getFloat("height", 170f)
    fun weightKg(c: Context) = prefs(c).getFloat("weight", 70f)
    fun activity(c: Context) = prefs(c).getInt("activity", 1)
    fun goal(c: Context) = prefs(c).getInt("goal", GOAL_MAINTAIN)

    fun save(c: Context, sex: String, age: Int, heightCm: Float, weightKg: Float, activity: Int, goal: Int) {
        prefs(c).edit()
            .putString("sex", sex)
            .putInt("age", age)
            .putFloat("height", heightCm)
            .putFloat("weight", weightKg)
            .putInt("activity", activity)
            .putInt("goal", goal)
            .apply()
        AutoBackup.schedule(c)
    }

    fun notifEnabled(c: Context) = prefs(c).getBoolean("notif", true)
    fun setNotifEnabled(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean("notif", on).apply()
        AutoBackup.schedule(c)
    }

    // ---------- manual daily-goal override (kcal) — lets a user who wants a specific
    // number just set it directly instead of relying on the Mifflin-St Jeor estimate ----------

    fun hasManualGoal(c: Context): Boolean = prefs(c).getInt("goal_override", 0) > 0
    fun manualGoalKcal(c: Context): Int = prefs(c).getInt("goal_override", 0)
    fun setManualGoalKcal(c: Context, kcal: Int) {
        prefs(c).edit().putInt("goal_override", kcal.coerceIn(500, 10000)).apply()
        AutoBackup.schedule(c)
    }
    fun clearManualGoal(c: Context) {
        prefs(c).edit().remove("goal_override").apply()
        AutoBackup.schedule(c)
    }

    // ---------- weight goal (separate from the one-off height/weight used for the BMR calc) ----------

    fun isGoalWeightSet(c: Context): Boolean = prefs(c).getFloat("goal_weight", 0f) > 0f
    fun goalWeightKg(c: Context): Float = prefs(c).getFloat("goal_weight", 0f)
    fun setGoalWeightKg(c: Context, kg: Float) {
        prefs(c).edit().putFloat("goal_weight", kg).apply()
        AutoBackup.schedule(c)
    }
    fun clearGoalWeight(c: Context) {
        prefs(c).edit().remove("goal_weight").apply()
        AutoBackup.schedule(c)
    }
}

/** Mifflin-St Jeor BMR + activity multiplier + a simple goal offset. Deliberately simple —
 *  no body-fat % or fancy formulas, just a sane everyday estimate. */
object Calc {
    // sedentary, light, moderate, active, very active
    private val multipliers = doubleArrayOf(1.2, 1.375, 1.55, 1.725, 1.9)

    fun activityLabel(i: Int): String = when (i) {
        0 -> "قليل الحركة (عمل مكتبي، بدون رياضة)"
        1 -> "نشاط خفيف (رياضة 1-3 أيام/أسبوع)"
        2 -> "نشاط متوسط (رياضة 3-5 أيام/أسبوع)"
        3 -> "نشاط عالي (رياضة 6-7 أيام/أسبوع)"
        else -> "نشاط عالي جداً (رياضي/عمل بدني)"
    }

    fun goalLabel(i: Int): String = when (i) {
        Profile.GOAL_LOSE -> "نقص الوزن"
        Profile.GOAL_GAIN -> "زيادة الوزن"
        else -> "ثبات الوزن"
    }

    fun bmr(sex: String, age: Int, heightCm: Float, weightKg: Float): Double {
        val base = 10 * weightKg + 6.25 * heightCm - 5 * age
        return if (sex == "f") base - 161 else base + 5
    }

    fun tdee(sex: String, age: Int, heightCm: Float, weightKg: Float, activity: Int): Double =
        bmr(sex, age, heightCm, weightKg) * multipliers[activity.coerceIn(0, 4)]

    fun dailyGoal(c: Context): Int {
        if (Profile.hasManualGoal(c)) return Profile.manualGoalKcal(c)
        val tdee = tdee(Profile.sex(c), Profile.age(c), Profile.heightCm(c), Profile.weightKg(c), Profile.activity(c))
        val adj = when (Profile.goal(c)) {
            Profile.GOAL_LOSE -> -500.0
            Profile.GOAL_GAIN -> 300.0
            else -> 0.0
        }
        return (tdee + adj).roundToInt().coerceAtLeast(1200)
    }

    /**
     * The goal actually in effect for [dateKey]: the base daily goal, minus whatever
     * was eaten over goal the day before. Going over on a Monday means Tuesday's
     * budget is a little tighter instead of Monday just being a "failed" day — so
     * overeating once doesn't also mean feeling guilty, it just shifts the target.
     * Never drops below the same 1200 kcal floor as the base goal.
     */
    fun effectiveGoal(c: Context, db: Db, dateKey: String): Int {
        val base = dailyGoal(c)
        val yesterday = shiftDateKey(dateKey, -1)
        val yesterdayEaten = db.totalsForDate(yesterday).calories
        val overage = (yesterdayEaten - base).coerceAtLeast(0)
        return (base - overage).coerceAtLeast(1200)
    }

    /** How much of today's goal, if any, is a carried-over penalty from yesterday. */
    fun carryoverAmount(c: Context, db: Db, dateKey: String): Int {
        val base = dailyGoal(c)
        return base - effectiveGoal(c, db, dateKey)
    }

    private fun shiftDateKey(dateKey: String, days: Int): String {
        val fmt = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
        val cal = java.util.Calendar.getInstance()
        cal.time = fmt.parse(dateKey) ?: return dateKey
        cal.add(java.util.Calendar.DAY_OF_YEAR, days)
        return fmt.format(cal.time)
    }
}
