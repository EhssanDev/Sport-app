package dev.ehssan.sportapp

import android.content.Context
import android.view.View

/** Tiny ar/en localization helper, same shape as the other kiosk apps. Arabic is the
 *  source language used as the map's keys and as the fallback when a key is missing. */
object L {
    private var lang = "ar"

    fun load(ctx: Context) {
        lang = ctx.getSharedPreferences("sa_cfg", Context.MODE_PRIVATE).getString("lang", "ar") ?: "ar"
    }

    fun set(ctx: Context, l: String) {
        lang = l
        ctx.getSharedPreferences("sa_cfg", Context.MODE_PRIVATE).edit().putString("lang", l).apply()
    }

    fun next(): String = if (lang == "ar") "en" else "ar"
    fun name(): String = if (lang == "ar") "العربية" else "English"
    fun dir(): Int = if (lang == "ar") View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
    fun isAr(): Boolean = lang == "ar"

    fun t(ar: String): String {
        if (lang == "ar") return ar
        return map[ar] ?: ar
    }

    fun dayName(weekday: Int) = if (lang == "ar")
        arrayOf("الإثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت", "الأحد")[weekday]
    else
        arrayOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")[weekday]

    /** Short day label for the week strip. Arabic day names all start with the
     *  definite article "ال", so a plain take(2) collapsed every day to the same
     *  two letters — this picks a distinguishing short form per day instead. */
    fun dayAbbrev(weekday: Int) = if (lang == "ar")
        arrayOf("إث", "ثلا", "أرب", "خم", "جم", "سب", "أح")[weekday]
    else
        arrayOf("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su")[weekday]

    private val map: Map<String, String> = mapOf(
        "اليوم" to "Today",
        "اليوميات" to "Journal",
        "الإعدادات" to "Settings",
        "الهدف اليومي" to "Daily goal",
        "المتبقي" to "Remaining",
        "متجاوَز" to "Over",
        "سعرة" to "kcal",
        "سعرة حرارية" to "calories",
        "أضف طعام" to "Add food",
        "اسم الطعام" to "Food name",
        "السعرات" to "Calories",
        "تفاصيل إضافية (اختياري)" to "Extra details (optional)",
        "بروتين (غ)" to "Protein (g)",
        "كارب (غ)" to "Carbs (g)",
        "دهون (غ)" to "Fat (g)",
        "حفظ" to "Save",
        "إلغاء" to "Cancel",
        "حذف" to "Delete",
        "إضافة سريعة" to "Quick add",
        "لا توجد وجبات اليوم" to "No food logged yet today",
        "لم تكتب شيئاً بعد" to "Nothing written yet",
        "اكتب كيف كان يومك..." to "Write how your day went...",
        "الملف الشخصي" to "Profile",
        "العمر" to "Age",
        "الطول (سم)" to "Height (cm)",
        "الوزن (كغ)" to "Weight (kg)",
        "الجنس" to "Sex",
        "ذكر" to "Male",
        "أنثى" to "Female",
        "مستوى النشاط" to "Activity level",
        "الهدف" to "Goal",
        "نقص الوزن" to "Lose weight",
        "ثبات الوزن" to "Maintain weight",
        "زيادة الوزن" to "Gain weight",
        "احفظ الملف الشخصي" to "Save profile",
        "اللغة" to "Language",
        "منطقة الخطر" to "Danger zone",
        "حذف كل البيانات" to "Delete all data",
        "مرحباً بك" to "Welcome",
        "لنجهز لك هدفك اليومي من السعرات بخطوة واحدة" to "Let's set up your daily calorie goal in one step",
        "ابدأ" to "Start",
        "هذا الأسبوع" to "This week",
        "قليل الحركة (عمل مكتبي، بدون رياضة)" to "Sedentary (desk job, no exercise)",
        "نشاط خفيف (رياضة 1-3 أيام/أسبوع)" to "Light (exercise 1-3 days/week)",
        "نشاط متوسط (رياضة 3-5 أيام/أسبوع)" to "Moderate (exercise 3-5 days/week)",
        "نشاط عالي (رياضة 6-7 أيام/أسبوع)" to "Active (exercise 6-7 days/week)",
        "نشاط عالي جداً (رياضي/عمل بدني)" to "Very active (athlete/physical job)",
        "يرجى تعبئة العمر والطول والوزن" to "Please fill in age, height and weight",
        "متأكد من حذف كل البيانات؟ هذا الإجراء لا يمكن التراجع عنه" to "Delete all data? This can't be undone",
        "المفضلة" to "Favorites",
        "أضف للمفضلة" to "Add favorite",
        "أضفها للمفضلة أيضاً" to "Also save as favorite",
        "لا توجد مفضلة بعد" to "No favorites yet",
        "لا توجد مفضلة بعد — أضف طعاماً للمفضلة أولاً من داخل التطبيق" to "No favorites yet — add one from inside the app first",
        "الإشعار والويدجت" to "Notification & widget",
        "إشعار متبقي السعرات" to "Remaining-calories notification",
        "مفعّل" to "On",
        "متوقف" to "Off",
        "اختر طعاماً من المفضلة ليُضاف مباشرة عند الضغط على الويدجت" to "Pick a favorite — tapping the widget will log it directly",
        "نُقل" to "Carried",
        "سعرة من تجاوز الأمس — هدف اليوم أخف شوي" to "kcal from yesterday's overage — today's goal is a bit lighter",
        "الوزن" to "Weight",
        "وزنك الحالي" to "Your current weight",
        "كغ" to "kg",
        "آخر تسجيل" to "Last logged",
        "تسجيل وزن اليوم" to "Log today's weight",
        "وصلت إلى هدفك 🎉" to "You reached your goal 🎉",
        "باقي على هدفك" to "Left to your goal",
        "البداية" to "Starting",
        "خسرت" to "Lost",
        "كغ حتى الآن" to "kg so far",
        "زدت" to "Gained",
        "لا تغيير بعد" to "No change yet",
        "حدد هدف الوزن" to "Set a weight goal",
        "سجل الوزن" to "Weight history",
        "أدخل وزناً صحيحاً" to "Enter a valid weight",
        "هدف الوزن (كغ)" to "Goal weight (kg)",
        "إضافة ويدجت السعرات المتبقية" to "Add the remaining-calories widget",
        "أضف الويدجت يدوياً من شاشة الهاتف الرئيسية" to "Add the widget manually from your home screen",
        "تعذّرت إضافة الويدجت" to "Couldn't add the widget",

        "مسح الملصق الغذائي" to "Scan nutrition label",
        "صورة الطبق" to "Food photo",
        "التقط صورة" to "Take a photo",
        "من المعرض" to "From gallery",
        "نحتاج إذن الكاميرا لهذه الميزة" to "This feature needs camera permission",
        "تعذّر فتح الكاميرا" to "Couldn't open the camera",
        "تعذّر فتح المعرض" to "Couldn't open the gallery",
        "تعذّر استيراد الصورة" to "Couldn't import the photo",
        "تعذّر قراءة الملصق — أدخل القيم يدوياً" to "Couldn't read the label — enter the values manually",
        "القيم لكل 100 غ تقريباً — راجعها وعدّلها إذا احتجت" to "Approximate values per 100g — review and adjust if needed",
        "سعرات / 100غ" to "Calories / 100g",
        "لكل 100 غرام" to "Per 100 grams",
        "كم غرام أكلت؟" to "How many grams did you eat?",
        "الكمية بالغرام" to "Amount in grams",
        "أدخل كمية صحيحة بالغرام" to "Enter a valid amount in grams",
        "مراجعة المسح" to "Review scan",
        "متابعة" to "Continue",

        "امسح المنتج" to "Scan product",
        "امسح الباركود (الأسرع)" to "Scan barcode (fastest)",
        "امسح ملصق المكونات" to "Scan ingredients label",
        "لم يتم العثور على باركود — جرّب مسح ملصق المكونات بدلاً من ذلك" to "No barcode found — try scanning the ingredients label instead",
        "جارِ البحث عن المنتج…" to "Looking up the product…",
        "لم يتم إيجاد بيانات لهذا المنتج — أدخلها يدوياً أو جرّب مسح الملصق" to "No data found for this product — enter it manually or try scanning the label",
        "سعرات بسرعة" to "Quick calories",
        "ملاحظة (اختياري)" to "Note (optional)",
        "مثلاً: وجبة خفيفة" to "e.g. a snack",
    )
}
