package dev.ehssan.sportapp

import android.graphics.Bitmap
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.Locale

/** Per-100g macros read off a nutrition-facts label (by OCR) or a product database (by barcode).
 *  Always a best-effort guess — the caller shows these in editable fields before anything is saved. */
data class ScannedNutrition(
    val kcalPer100: Float,
    val proteinPer100: Float,
    val carbsPer100: Float,
    val fatPer100: Float,
)

/**
 * Two on-device, offline, free recognizers (ML Kit — no network call, no account):
 * barcode detection, and text recognition for the nutrition-facts label itself. The
 * label parser is a heuristic that looks for numbers near the usual nutrition
 * keywords (English and Arabic); it will not be perfect on every label's layout,
 * which is exactly why the review screen that follows lets the person correct any
 * field before it's used.
 */
object Scan {

    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    private val barcodeScanner by lazy { BarcodeScanning.getClient() }

    fun recognize(bitmap: Bitmap, onResult: (ScannedNutrition?) -> Unit) {
        try {
            val image = InputImage.fromBitmap(bitmap, 0)
            recognizer.process(image)
                .addOnSuccessListener { visionText -> onResult(parse(visionText.text)) }
                .addOnFailureListener { onResult(null) }
        } catch (e: Exception) {
            onResult(null)
        }
    }

    /** Detects a product barcode (EAN/UPC etc.) in the photo, if any is visible. */
    fun recognizeBarcode(bitmap: Bitmap, onResult: (String?) -> Unit) {
        try {
            val image = InputImage.fromBitmap(bitmap, 0)
            barcodeScanner.process(image)
                .addOnSuccessListener { barcodes ->
                    onResult(barcodes.firstOrNull { !it.rawValue.isNullOrBlank() }?.rawValue)
                }
                .addOnFailureListener { onResult(null) }
        } catch (e: Exception) {
            onResult(null)
        }
    }

    private val numberRegex = Regex("[0-9]+(?:[.,][0-9]+)?")

    // More specific phrases are listed first so they win over a generic keyword
    // that would also match inside a different line (e.g. "saturated fat").
    private val kcalKeywords = listOf("kcal", "سعرة حرارية", "سعرات حرارية", "سعرات", "سعرة", "calories", "energy", "طاقة")
    private val kjKeywords = listOf("kj", "كيلوجول")
    private val proteinKeywords = listOf("protein", "بروتين")
    private val carbsKeywords = listOf(
        "total carbohydrate", "total carbs", "كربوهيدرات كلية", "إجمالي الكربوهيدرات",
        "carbohydrate", "carbs", "كربوهيدرات", "كاربوهيدرات", "نشويات",
    )
    private val fatKeywords = listOf("total fat", "دهون كلية", "إجمالي الدهون", "fat", "دهون", "دهن")

    /** Best-effort parse — returns null only if nothing nutrition-shaped was found at all. */
    fun parse(text: String): ScannedNutrition? {
        val lower = text.lowercase(Locale.US)
        var kcal = findNumberNear(lower, kcalKeywords)
        if (kcal == null) {
            findNumberNear(lower, kjKeywords)?.let { kcal = it / 4.184f }
        }
        val protein = findNumberNear(lower, proteinKeywords)
        val carbs = findNumberNear(lower, carbsKeywords)
        val fat = findNumberNear(lower, fatKeywords)
        if (kcal == null && protein == null && carbs == null && fat == null) return null
        return ScannedNutrition(
            kcalPer100 = kcal ?: 0f,
            proteinPer100 = protein ?: 0f,
            carbsPer100 = carbs ?: 0f,
            fatPer100 = fat ?: 0f,
        )
    }

    /** Looks for a number right after the keyword ("energy 250 kcal"), then right before it
     *  ("250 kcal energy"), trying every occurrence of the keyword in the text. Skips a number
     *  that's immediately followed by '%' — that's a %-daily-value figure, not an amount. */
    private fun findNumberNear(text: String, keywords: List<String>): Float? {
        for (kw in keywords) {
            var idx = text.indexOf(kw)
            while (idx >= 0) {
                val afterEnd = (idx + kw.length + 30).coerceAtMost(text.length)
                val after = text.substring((idx + kw.length).coerceAtMost(afterEnd), afterEnd)
                firstUsableNumber(after)?.let { return it }

                val beforeStart = (idx - 30).coerceAtLeast(0)
                val before = text.substring(beforeStart, idx)
                lastUsableNumber(before)?.let { return it }

                idx = text.indexOf(kw, idx + kw.length)
            }
        }
        return null
    }

    private fun isPercent(s: String, matchEnd: Int): Boolean {
        var i = matchEnd
        while (i < s.length && s[i] == ' ') i++
        return i < s.length && s[i] == '%'
    }

    private fun firstUsableNumber(s: String): Float? {
        for (m in numberRegex.findAll(s)) {
            if (isPercent(s, m.range.last + 1)) continue
            return m.value.replace(",", ".").toFloatOrNull()
        }
        return null
    }

    private fun lastUsableNumber(s: String): Float? {
        val all = numberRegex.findAll(s).toList()
        for (m in all.asReversed()) {
            if (isPercent(s, m.range.last + 1)) continue
            return m.value.replace(",", ".").toFloatOrNull()
        }
        return null
    }
}
