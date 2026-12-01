package dev.ehssan.sportapp

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * Looks up a scanned barcode against Open Food Facts — a free, public, crowd-sourced
 * product database with no API key and no account needed (not a Firebase/cloud-billed
 * service). Coverage is best for packaged products that are already in that database;
 * a barcode it doesn't recognize just falls back to manual entry or a label scan.
 *
 * Runs entirely on a background thread pool — Android forbids network calls on the
 * main thread — and the callback fires back on that same background thread, so any
 * caller touching views must hop back with runOnUiThread.
 */
object ProductLookup {
    private val pool = Executors.newCachedThreadPool()

    fun lookup(barcode: String, onResult: (ScannedNutrition?, productName: String?) -> Unit) {
        pool.execute {
            var conn: HttpURLConnection? = null
            try {
                val url = URL("https://world.openfoodfacts.org/api/v2/product/$barcode.json?fields=product_name,nutriments")
                conn = url.openConnection() as HttpURLConnection
                conn.connectTimeout = 8000
                conn.readTimeout = 8000
                conn.setRequestProperty("User-Agent", "SportApp-Android/1.0 (dev.ehssan.sportapp)")

                if (conn.responseCode != 200) {
                    onResult(null, null)
                    return@execute
                }
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val json = JSONObject(body)
                if (json.optInt("status", 0) != 1) {
                    onResult(null, null)
                    return@execute
                }
                val product = json.optJSONObject("product")
                if (product == null) {
                    onResult(null, null)
                    return@execute
                }
                val name = product.optString("product_name", "").ifBlank { null }
                val n = product.optJSONObject("nutriments")
                if (n == null) {
                    onResult(null, name)
                    return@execute
                }

                var kcal = n.optDouble("energy-kcal_100g", Double.NaN)
                if (kcal.isNaN()) {
                    val kj = n.optDouble("energy_100g", Double.NaN)
                    kcal = if (!kj.isNaN()) kj / 4.184 else Double.NaN
                }
                val protein = n.optDouble("proteins_100g", 0.0)
                val carbs = n.optDouble("carbohydrates_100g", 0.0)
                val fat = n.optDouble("fat_100g", 0.0)

                val hasKcal = !kcal.isNaN() && kcal > 0.0
                if (!hasKcal && protein <= 0.0 && carbs <= 0.0 && fat <= 0.0) {
                    onResult(null, name)
                } else {
                    onResult(
                        ScannedNutrition(
                            kcalPer100 = if (hasKcal) kcal.toFloat() else 0f,
                            proteinPer100 = protein.toFloat(),
                            carbsPer100 = carbs.toFloat(),
                            fatPer100 = fat.toFloat(),
                        ),
                        name,
                    )
                }
            } catch (e: Exception) {
                onResult(null, null)
            } finally {
                conn?.disconnect()
            }
        }
    }
}
