package dev.ehssan.sportapp

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.Locale

/** Per-100g macros read off a nutrition-facts label. Always a best-effort guess —
 *  the caller shows these in editable fields before anything is saved. */
data class ScannedNutrition(
    val kcalPer100: Float,
    val proteinPer100: Float,
    val carbsPer100: Float,
    val fatPer100: Float,
)

/**
 * On-device OCR (ML Kit text recognition — no network call, no account, free)
 * plus a small heuristic parser that looks for numbers near the usual
 * nutrition-label keywords (English and Arabic). It will not be perfect on
 * every label's layout, which is exactly why the review screen that follows
 * lets the person correct any field before it's used.
 */
object Scan {

    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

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

    private val numberRegex = Regex("[0-9]+(?:[.,][0-9]+)?")

    private val kcalKeywords = listOf("kcal", "calories", "energy", "سعرة", "سعرات", "طاقة")
    private val proteinKeywords = listOf("protein", "بروتين")
    private val carbsKeywords = listOf("carbohydrate", "carbs", "كربوهيدرات", "نشويات", "كاربوهيدرات")
    private val fatKeywords = listOf("fat", "دهون", "دهن")

    /** Best-effort parse — returns null only if nothing nutrition-shaped was found at all. */
    fun parse(text: String): ScannedNutrition? {
        val lower = text.lowercase(Locale.US)
        val kcal = findNumberNear(lower, kcalKeywords)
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
     *  ("250 kcal energy"), trying every occurrence of the keyword in the text. */
    private fun findNumberNear(text: String, keywords: List<String>): Float? {
        for (kw in keywords) {
            var idx = text.indexOf(kw)
            while (idx >= 0) {
                val afterEnd = (idx + kw.length + 24).coerceAtMost(text.length)
                val after = text.substring((idx + kw.length).coerceAtMost(afterEnd), afterEnd)
                numberRegex.find(after)?.let { return it.value.replace(",", ".").toFloatOrNull() }

                val beforeStart = (idx - 24).coerceAtLeast(0)
                val before = text.substring(beforeStart, idx)
                numberRegex.findAll(before).lastOrNull()?.let { return it.value.replace(",", ".").toFloatOrNull() }

                idx = text.indexOf(kw, idx + kw.length)
            }
        }
        return null
    }
}
