package dev.ehssan.sportapp

import android.app.AlertDialog
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.card.MaterialCardView
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

private const val MATCH = MATCH_PARENT
private const val WRAP = WRAP_CONTENT
private val DATE_FMT = SimpleDateFormat("yyyy-MM-dd", Locale.US)

private const val REQ_CAMERA_PERM = 81
private const val REQ_PHOTO_CAMERA = 82
private const val REQ_PHOTO_GALLERY = 83
private const val REQ_SCAN_LABEL = 84
private const val REQ_SCAN_BARCODE = 85
private const val REQ_BACKUP_EXPORT = 86
private const val REQ_BACKUP_IMPORT = 87

private fun dateKey(c: Calendar): String = DATE_FMT.format(c.time)
private fun todayKey(): String = dateKey(Calendar.getInstance())

class MainActivity : Activity() {

    private lateinit var db: Db
    private lateinit var rootView: FrameLayout
    private var tab = 0 // 0 today, 1 journal, 2 weight, 3 settings
    private var viewDate: Calendar = Calendar.getInstance()
    private var refresh: (() -> Unit)? = null

    // ---------- photo capture / gallery pick / label scan plumbing ----------
    private var pendingCaptureFile: File? = null
    private var onPhotoPicked: ((String) -> Unit)? = null
    private var onLabelScanned: ((ScannedNutrition?, String) -> Unit)? = null
    private var onBarcodeScanned: ((String?, String) -> Unit)? = null
    private var pendingCameraAction: (() -> Unit)? = null

    // ---------- colors ----------
    private val cPrimary by lazy { color(R.color.primary) }
    private val cOnPrimary by lazy { color(R.color.on_primary) }
    private val cSurface by lazy { color(R.color.surface) }
    private val cSurfaceVariant by lazy { color(R.color.surface_variant) }
    private val cOutline by lazy { color(R.color.outline) }
    private val cOnSurface by lazy { color(R.color.on_surface) }
    private val cOnSurfaceVariant by lazy { color(R.color.on_surface_variant) }
    private val cOnSurfaceMuted by lazy { color(R.color.on_surface_muted) }
    private val cSuccess by lazy { color(R.color.success) }
    private val cSuccessBg by lazy { color(R.color.success_bg) }
    private val cDanger by lazy { color(R.color.danger) }
    private val cDangerBg by lazy { color(R.color.danger_bg) }
    private val cChipBg by lazy { color(R.color.chip_bg) }
    private val cChipText by lazy { color(R.color.chip_text) }
    private val cWindowBg by lazy { color(R.color.window_bg) }
    private val cProtein by lazy { color(R.color.protein) }
    private val cCarbs by lazy { color(R.color.carbs) }
    private val cFat by lazy { color(R.color.fat) }

    private fun color(res: Int) = androidx.core.content.ContextCompat.getColor(this, res)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        L.load(this)
        db = Db(this)
        rootView = FrameLayout(this)
        rootView.setBackgroundColor(cWindowBg)
        rootView.layoutDirection = L.dir()
        setContentView(rootView)

        requestNotifPermission()

        // Fresh install (or the app was deleted and reinstalled) with nothing set up yet —
        // check for an autosave copy left on the device from a previous install before
        // treating this as a brand-new user. If one restores successfully, go straight to
        // the main screen with everything back instead of showing onboarding again.
        if (!Profile.isSet(this) && AutoBackup.restoreIfAvailable(this)) {
            L.load(this)
            rootView.layoutDirection = L.dir()
            syncOutside()
            showMain()
            toast(L.t("تم استعادة بياناتك السابقة تلقائياً"))
            return
        }

        if (L.isFirstRun(this)) showFirstRunLanguagePicker()
        else if (!Profile.isSet(this)) showSetup() else showMain()
    }

    /** Shown once, before anything else, on a brand-new install — English is the
     *  default if the person just continues, but they can pick another language here
     *  right away instead of digging for it in Settings later. */
    private fun showFirstRunLanguagePicker() {
        val scroll = ScrollView(this)
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.gravity = Gravity.CENTER_HORIZONTAL
        col.setPadding(dp(28), dp(64), dp(28), dp(28))

        val iconBox = FrameLayout(this)
        iconBox.background = rounded(cSurfaceVariant, 20)
        val iconView = ImageView(this)
        iconView.setImageResource(R.drawable.ic_launcher_foreground)
        iconBox.addView(iconView, FrameLayout.LayoutParams(dp(48), dp(48)).also { it.gravity = Gravity.CENTER })
        col.addView(iconBox, lin(dp(84), dp(84)).also { it.bottomMargin = dp(20) })

        col.addView(label(getString(R.string.app_name), 22f, cOnSurface, true).also {
            it.gravity = Gravity.CENTER; it.setPadding(0, 0, 0, dp(4))
        }, lin(MATCH, WRAP))
        col.addView(label("Choose your language", 14.5f, cOnSurfaceVariant).also {
            it.gravity = Gravity.CENTER; it.setPadding(0, 0, 0, dp(28))
        }, lin(MATCH, WRAP))

        for ((code, display) in L.languages()) {
            val btn = label(display, 16f, cOnSurface, true)
            btn.gravity = Gravity.CENTER
            btn.background = rounded(cSurfaceVariant, 14)
            btn.setPadding(dp(16), dp(16), dp(16), dp(16))
            rippleBg(btn)
            btn.setOnClickListener {
                L.set(this, code)
                rootView.layoutDirection = L.dir()
                if (!Profile.isSet(this)) showSetup() else showMain()
            }
            col.addView(btn, lin(MATCH, WRAP).also { it.topMargin = dp(10) })
        }

        // Reinstalled the app and already have a backup file (exported earlier, or restored
        // from once before)? One tap here restores everything and makes that file the
        // ongoing autosave target again — no account, no login, just picking the file.
        val restoreLink = label(L.t("لديك نسخة محفوظة؟ استعدها الآن"), 13.5f, cOnSurfaceVariant, true)
        restoreLink.gravity = Gravity.CENTER
        restoreLink.setPadding(dp(12), dp(10), dp(12), dp(10))
        rippleBg(restoreLink)
        restoreLink.setOnClickListener { launchImportPicker() }
        col.addView(restoreLink, lin(MATCH, WRAP).also { it.topMargin = dp(18) })

        scroll.addView(col)
        rootView.removeAllViews()
        rootView.addView(scroll, FrameLayout.LayoutParams(MATCH, MATCH))
    }

    private fun requestNotifPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (androidx.core.content.ContextCompat.checkSelfPermission(
                this, android.Manifest.permission.POST_NOTIFICATIONS
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            @Suppress("DEPRECATION")
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 71)
        }
    }

    // ---------- photo capture / gallery / label scan ----------

    private fun ensureCameraPermission(andThen: () -> Unit): Boolean {
        if (androidx.core.content.ContextCompat.checkSelfPermission(this, android.Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            return true
        }
        pendingCameraAction = andThen
        @Suppress("DEPRECATION")
        requestPermissions(arrayOf(android.Manifest.permission.CAMERA), REQ_CAMERA_PERM)
        return false
    }

    @Suppress("DEPRECATION")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_CAMERA_PERM) {
            val action = pendingCameraAction
            pendingCameraAction = null
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                action?.invoke()
            } else {
                toast(L.t("نحتاج إذن الكاميرا لهذه الميزة"))
            }
        }
    }

    private fun showLanguagePicker(onPicked: () -> Unit) {
        val langs = L.languages()
        val labels = langs.map { it.second }.toTypedArray()
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(L.t("اختر اللغة"))
            .setItems(labels) { _, which ->
                L.set(this, langs[which].first)
                onPicked()
            }
            .show()
    }

    private fun choosePhotoSource(onDone: (String) -> Unit) {
        val options = arrayOf(L.t("التقط صورة"), L.t("من المعرض"))
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(L.t("صورة الطبق"))
            .setItems(options) { _, which ->
                if (which == 0) launchCameraForFoodPhoto(onDone) else launchGalleryForFoodPhoto(onDone)
            }
            .show()
    }

    private fun launchCameraForFoodPhoto(onDone: (String) -> Unit) {
        if (!ensureCameraPermission({ launchCameraForFoodPhoto(onDone) })) return
        try {
            val file = PhotoStore.newFile(this)
            pendingCaptureFile = file
            onPhotoPicked = onDone
            val uri = PhotoStore.uriFor(this, file)
            val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE)
            intent.putExtra(MediaStore.EXTRA_OUTPUT, uri)
            intent.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQ_PHOTO_CAMERA)
        } catch (e: Exception) {
            toast(L.t("تعذّر فتح الكاميرا"))
        }
    }

    private fun launchGalleryForFoodPhoto(onDone: (String) -> Unit) {
        onPhotoPicked = onDone
        try {
            val intent = Intent(Intent.ACTION_PICK, MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQ_PHOTO_GALLERY)
        } catch (e: Exception) {
            toast(L.t("تعذّر فتح المعرض"))
        }
    }

    private fun launchCameraForScan(onDone: (ScannedNutrition?, String) -> Unit) {
        if (!ensureCameraPermission({ launchCameraForScan(onDone) })) return
        try {
            val file = PhotoStore.newFile(this)
            pendingCaptureFile = file
            onLabelScanned = onDone
            val uri = PhotoStore.uriFor(this, file)
            val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE)
            intent.putExtra(MediaStore.EXTRA_OUTPUT, uri)
            intent.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQ_SCAN_LABEL)
        } catch (e: Exception) {
            toast(L.t("تعذّر فتح الكاميرا"))
        }
    }

    private fun launchCameraForBarcode(onDone: (String?, String) -> Unit) {
        if (!ensureCameraPermission({ launchCameraForBarcode(onDone) })) return
        try {
            val file = PhotoStore.newFile(this)
            pendingCaptureFile = file
            onBarcodeScanned = onDone
            val uri = PhotoStore.uriFor(this, file)
            val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE)
            intent.putExtra(MediaStore.EXTRA_OUTPUT, uri)
            intent.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQ_SCAN_BARCODE)
        } catch (e: Exception) {
            toast(L.t("تعذّر فتح الكاميرا"))
        }
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        when (requestCode) {
            REQ_PHOTO_CAMERA -> {
                val file = pendingCaptureFile
                pendingCaptureFile = null
                val cb = onPhotoPicked
                onPhotoPicked = null
                if (resultCode == RESULT_OK && file != null && file.exists()) {
                    PhotoStore.shrinkInPlace(file)
                    cb?.invoke(file.name)
                }
            }
            REQ_PHOTO_GALLERY -> {
                val cb = onPhotoPicked
                onPhotoPicked = null
                val uri: Uri? = data?.data
                if (resultCode == RESULT_OK && uri != null) {
                    val saved = PhotoStore.importFromUri(this, uri)
                    if (saved != null) cb?.invoke(saved)
                    else toast(L.t("تعذّر استيراد الصورة"))
                }
            }
            REQ_SCAN_LABEL -> {
                val file = pendingCaptureFile
                pendingCaptureFile = null
                val cb = onLabelScanned
                onLabelScanned = null
                if (resultCode == RESULT_OK && file != null && file.exists()) {
                    PhotoStore.shrinkInPlace(file)
                    val bmp = PhotoStore.loadThumbnail(this, file.name, 1600)
                    if (bmp != null) {
                        Scan.recognize(bmp) { nutrition -> cb?.invoke(nutrition, file.name) }
                    } else {
                        cb?.invoke(null, file.name)
                    }
                } else {
                    cb?.invoke(null, "")
                }
            }
            REQ_SCAN_BARCODE -> {
                val file = pendingCaptureFile
                pendingCaptureFile = null
                val cb = onBarcodeScanned
                onBarcodeScanned = null
                if (resultCode == RESULT_OK && file != null && file.exists()) {
                    PhotoStore.shrinkInPlace(file)
                    val bmp = PhotoStore.loadThumbnail(this, file.name, 1600)
                    if (bmp != null) {
                        Scan.recognizeBarcode(bmp) { barcode -> cb?.invoke(barcode, file.name) }
                    } else {
                        cb?.invoke(null, file.name)
                    }
                } else {
                    cb?.invoke(null, "")
                }
            }
            REQ_BACKUP_EXPORT -> {
                val uri = data?.data
                if (resultCode == RESULT_OK && uri != null) writeBackupTo(uri)
            }
            REQ_BACKUP_IMPORT -> {
                val uri = data?.data
                if (resultCode == RESULT_OK && uri != null) readBackupFrom(uri)
            }
        }
    }

    /** Keeps the notification + any home-screen widgets in sync with the latest totals/goal. */
    private fun syncOutside() {
        Notif.update(this)
        RemainingWidget.updateAll(this)
    }

    // ---------- small helpers ----------

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun lin(w: Int, h: Int, weight: Float = 0f) = LinearLayout.LayoutParams(w, h, weight)

    private fun rounded(c: Int, r: Int, strokeColor: Int? = null, strokeW: Int = 0): GradientDrawable {
        val g = GradientDrawable()
        g.setColor(c)
        g.cornerRadius = dp(r).toFloat()
        if (strokeColor != null) g.setStroke(dp(strokeW), strokeColor)
        return g
    }

    /** Adds a tap ripple WITHOUT touching the view's existing background — setBackgroundResource()
     *  would replace whatever color/shape was already drawn there (a card's fill, a chip's pill). */
    private fun rippleBg(view: View) {
        val out = TypedValue()
        theme.resolveAttribute(android.R.attr.selectableItemBackground, out, true)
        if (out.resourceId != 0) view.foreground = getDrawable(out.resourceId)
        view.isClickable = true
        view.isFocusable = true
    }

    private fun label(text: String, size: Float, c: Int, bold: Boolean = false): TextView {
        val t = TextView(this)
        t.text = text
        t.textSize = size
        t.setTextColor(c)
        if (bold) t.setTypeface(t.typeface, Typeface.BOLD)
        return t
    }

    private fun icon(res: Int, size: Int = 20, tint: Int = cOnSurfaceVariant): ImageView {
        val iv = ImageView(this)
        iv.setImageResource(res)
        iv.imageTintList = ColorStateList.valueOf(tint)
        iv.layoutParams = lin(dp(size), dp(size))
        return iv
    }

    /** A small rounded photo thumbnail for a food/favorite row, or a plate emoji placeholder when there's no photo. */
    private fun thumbView(photo: String?, sizeDp: Int): View {
        val bmp = if (photo != null) PhotoStore.loadThumbnail(this, photo, sizeDp * 2) else null
        if (bmp != null) {
            val iv = ImageView(this)
            iv.scaleType = ImageView.ScaleType.CENTER_CROP
            iv.setImageBitmap(bmp)
            iv.background = rounded(cSurfaceVariant, sizeDp / 2)
            iv.outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
            iv.clipToOutline = true
            return iv
        }
        val placeholder = label("🍽", sizeDp * 0.42f, cOnSurfaceMuted)
        placeholder.gravity = Gravity.CENTER
        placeholder.background = rounded(cSurfaceVariant, sizeDp / 2)
        return placeholder
    }

    private fun divider(): View {
        val v = View(this)
        v.setBackgroundColor(cOutline)
        return v
    }

    /** A row of short dashes — gives journal cards a "receipt/ticket" feel without a hand-drawn path. */
    private fun dashedDivider(): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        for (i in 0 until 40) {
            val dash = View(this)
            dash.setBackgroundColor(cOutline)
            row.addView(dash, lin(dp(3), dp(1)).also { it.marginEnd = dp(3) })
        }
        return row
    }

    private fun sectionHeader(text: String): TextView {
        val t = label(L.t(text), 12.5f, cOnSurfaceMuted, true)
        t.setPadding(dp(4), dp(18), dp(4), dp(8))
        return t
    }

    private fun card(): MaterialCardView {
        val c = MaterialCardView(this)
        c.radius = dp(16).toFloat()
        c.cardElevation = 0f
        c.strokeWidth = dp(1)
        c.strokeColor = cOutline
        c.setCardBackgroundColor(cSurface)
        return c
    }

    private fun primary(text: String, onClick: () -> Unit): TextView {
        val b = label(L.t(text), 16f, cOnPrimary, true)
        b.gravity = Gravity.CENTER
        b.background = rounded(cPrimary, 24)
        b.setPadding(dp(16), dp(14), dp(16), dp(14))
        b.setOnClickListener { onClick() }
        return b
    }

    private fun secondary(text: String, onClick: () -> Unit): TextView {
        val b = label(L.t(text), 15f, cChipText, true)
        b.gravity = Gravity.CENTER
        b.background = rounded(cChipBg, 24)
        b.setPadding(dp(16), dp(13), dp(16), dp(13))
        b.setOnClickListener { onClick() }
        return b
    }

    private fun iconRow(
        iconRes: Int, title: String, value: String? = null, showChevron: Boolean = false,
        danger: Boolean = false, onClick: (() -> Unit)? = null
    ): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(16), dp(14), dp(16), dp(14))
        row.addView(icon(iconRes, 20, if (danger) cDanger else cOnSurfaceVariant), lin(WRAP, WRAP).also { it.marginEnd = dp(14) })
        val t = label(L.t(title), 15f, if (danger) cDanger else cOnSurface)
        row.addView(t, lin(0, WRAP, 1f))
        if (value != null) row.addView(label(value, 13.5f, cOnSurfaceVariant), lin(WRAP, WRAP).also { it.marginEnd = dp(8) })
        if (showChevron) row.addView(icon(if (L.isRtl()) R.drawable.ic_chevron_left else R.drawable.ic_chevron_right, 16, cOnSurfaceMuted))
        if (onClick != null) {
            rippleBg(row)
            row.setOnClickListener { onClick() }
        }
        return row
    }

    private fun groupCard(rows: List<View>): View {
        val c = card()
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        for ((i, r) in rows.withIndex()) {
            col.addView(r, lin(MATCH, WRAP))
            if (i < rows.size - 1) col.addView(divider(), lin(MATCH, dp(1)).also { it.marginStart = dp(50) })
        }
        c.addView(col)
        return c
    }

    /** Generic N-option segmented control (used for sex and goal pickers). */
    private fun segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit): View {
        val wrap = LinearLayout(this)
        wrap.orientation = LinearLayout.HORIZONTAL
        wrap.background = rounded(cSurfaceVariant, 14)
        wrap.setPadding(dp(4), dp(4), dp(4), dp(4))
        for ((i, opt) in options.withIndex()) {
            val on = i == selected
            val t = label(opt, 13.5f, if (on) cOnPrimary else cOnSurfaceVariant, on)
            t.gravity = Gravity.CENTER
            t.background = if (on) rounded(cPrimary, 11) else null
            t.setPadding(dp(8), dp(11), dp(8), dp(11))
            t.setOnClickListener { onSelect(i) }
            wrap.addView(t, lin(0, WRAP, 1f))
        }
        return wrap
    }

    private fun radioRow(text: String, selected: Boolean, onClick: () -> Unit): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(14), dp(13), dp(14), dp(13))
        row.background = if (selected) rounded(cChipBg, 14, cPrimary, 1) else rounded(cSurfaceVariant, 14)
        val dot = View(this)
        dot.background = rounded(if (selected) cPrimary else cOutline, 7)
        row.addView(dot, lin(dp(14), dp(14)).also { it.marginEnd = dp(12) })
        row.addView(label(text, 13.5f, if (selected) cOnSurface else cOnSurfaceVariant), lin(0, WRAP, 1f))
        rippleBg(row)
        row.setOnClickListener { onClick() }
        return row
    }

    private fun numberInput(hint: String, initial: String, decimal: Boolean = false): EditText {
        val e = EditText(this)
        e.hint = L.t(hint)
        e.setHintTextColor(cOnSurfaceMuted)
        e.setTextColor(cOnSurface)
        e.setText(initial)
        e.inputType = if (decimal) InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL else InputType.TYPE_CLASS_NUMBER
        e.background = rounded(cSurfaceVariant, 12)
        e.setPadding(dp(14), dp(12), dp(14), dp(12))
        e.gravity = if (L.isRtl()) Gravity.END else Gravity.START
        return e
    }

    private fun fieldLabel(text: String): TextView {
        val t = label(L.t(text), 12.5f, cOnSurfaceVariant, true)
        t.setPadding(dp(2), dp(14), dp(2), dp(6))
        return t
    }

    // ---------- profile form (shared by setup + settings edit) ----------

    private class FormState(var sex: String, var age: String, var height: String, var weight: String, var activity: Int, var goal: Int)

    private fun profileForm(container: LinearLayout, state: FormState) {
        lateinit var rebuild: () -> Unit
        val holder = LinearLayout(this)
        holder.orientation = LinearLayout.VERTICAL
        container.addView(holder, lin(MATCH, WRAP))

        rebuild = {
            holder.removeAllViews()
            holder.addView(fieldLabel("الجنس"))
            holder.addView(segmented(listOf(L.t("ذكر"), L.t("أنثى")), if (state.sex == "m") 0 else 1) {
                state.sex = if (it == 0) "m" else "f"
                rebuild()
            })

            holder.addView(fieldLabel("العمر"))
            val ageE = numberInput("العمر", state.age)
            ageE.addTextChangedListener(simpleWatcher { state.age = it })
            holder.addView(ageE, lin(MATCH, WRAP))

            holder.addView(fieldLabel("الطول (سم)"))
            val hE = numberInput("الطول (سم)", state.height, true)
            hE.addTextChangedListener(simpleWatcher { state.height = it })
            holder.addView(hE, lin(MATCH, WRAP))

            holder.addView(fieldLabel("الوزن (كغ)"))
            val wE = numberInput("الوزن (كغ)", state.weight, true)
            wE.addTextChangedListener(simpleWatcher { state.weight = it })
            holder.addView(wE, lin(MATCH, WRAP))

            holder.addView(fieldLabel("مستوى النشاط"))
            val activityCol = LinearLayout(this)
            activityCol.orientation = LinearLayout.VERTICAL
            for (i in 0..4) {
                activityCol.addView(radioRow(L.t(Calc.activityLabel(i)), state.activity == i) { state.activity = i; rebuild() },
                    lin(MATCH, WRAP).also { it.topMargin = dp(6) })
            }
            holder.addView(activityCol)

            holder.addView(fieldLabel("الهدف"))
            holder.addView(segmented(listOf(L.t("نقص الوزن"), L.t("ثبات الوزن"), L.t("زيادة الوزن")), state.goal) {
                state.goal = it
                rebuild()
            })
        }
        rebuild()
    }

    private fun simpleWatcher(onChange: (String) -> Unit) = object : android.text.TextWatcher {
        override fun afterTextChanged(s: android.text.Editable?) = onChange(s?.toString() ?: "")
        override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
    }

    private fun validAndSave(state: FormState): Boolean {
        val age = state.age.toIntOrNull()
        val height = state.height.toFloatOrNull()
        val weight = state.weight.toFloatOrNull()
        if (age == null || age <= 0 || height == null || height <= 0f || weight == null || weight <= 0f) {
            toast(L.t("يرجى تعبئة العمر والطول والوزن"))
            return false
        }
        Profile.save(this, state.sex, age, height, weight, state.activity, state.goal)
        return true
    }

    // ---------- setup (first run) ----------

    private fun showSetup() {
        rootView.layoutDirection = L.dir()
        val scroll = ScrollView(this)
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(20), dp(28), dp(20), dp(28))

        val hero = View(this)
        hero.background = rounded(cChipBg, 20)
        val heroIcon = icon(R.drawable.ic_flame, 36, cPrimary)
        val heroWrap = FrameLayout(this)
        heroWrap.addView(hero, FrameLayout.LayoutParams(dp(72), dp(72)))
        heroWrap.addView(heroIcon, FrameLayout.LayoutParams(dp(36), dp(36)).also { it.gravity = Gravity.CENTER })
        col.addView(heroWrap, lin(dp(72), dp(72)).also { it.gravity = Gravity.CENTER_HORIZONTAL; it.bottomMargin = dp(16) })

        col.addView(label(L.t("مرحباً بك"), 22f, cOnSurface, true).also { it.gravity = Gravity.CENTER })
        col.addView(label(L.t("لنجهز لك هدفك اليومي من السعرات بخطوة واحدة"), 14f, cOnSurfaceVariant).also {
            it.gravity = Gravity.CENTER
            it.setPadding(dp(8), dp(6), dp(8), dp(10))
        })

        val formCard = card()
        val formCol = LinearLayout(this)
        formCol.orientation = LinearLayout.VERTICAL
        formCol.setPadding(dp(14), dp(10), dp(14), dp(14))
        val state = FormState("m", "", "", "", 1, Profile.GOAL_MAINTAIN)
        profileForm(formCol, state)
        formCard.addView(formCol)
        col.addView(formCard, lin(MATCH, WRAP).also { it.topMargin = dp(8) })

        col.addView(primary("ابدأ") {
            if (validAndSave(state)) showMain()
        }, lin(MATCH, WRAP).also { it.topMargin = dp(18) })

        scroll.addView(col, lin(MATCH, WRAP))
        rootView.removeAllViews()
        rootView.addView(scroll, lin(MATCH, MATCH))
    }

    // ---------- main shell ----------

    private fun topBar(): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setBackgroundColor(cWindowBg)
        row.setPadding(dp(18), dp(16), dp(18), dp(12))
        row.addView(label(getString(R.string.app_name), 20f, cOnSurface, true), lin(0, WRAP, 1f))
        val lang = icon(R.drawable.ic_target, 20, cOnSurfaceVariant)
        lang.setPadding(dp(8), dp(8), dp(8), dp(8))
        lang.background = rounded(cSurfaceVariant, 12)
        rippleBg(lang)
        lang.setOnClickListener { showLanguagePicker { showMain() } }
        row.addView(lang, lin(dp(36), dp(36)))
        return row
    }

    private fun showMain() {
        rootView.layoutDirection = L.dir()
        rootView.removeAllViews()
        val outer = LinearLayout(this)
        outer.orientation = LinearLayout.VERTICAL
        outer.addView(topBar(), lin(MATCH, WRAP))

        val content = FrameLayout(this)
        outer.addView(content, lin(MATCH, 0, 1f))

        val nav = BottomNavigationView(this)
        nav.inflateMenu(R.menu.bottom_nav_menu)
        nav.menu.findItem(R.id.nav_today).title = L.t("اليوم")
        nav.menu.findItem(R.id.nav_journal).title = L.t("اليوميات")
        nav.menu.findItem(R.id.nav_weight).title = L.t("الوزن")
        nav.menu.findItem(R.id.nav_settings).title = L.t("الإعدادات")
        nav.itemIconTintList = resources.getColorStateList(R.color.nav_item_color, theme)
        nav.itemTextColor = resources.getColorStateList(R.color.nav_item_color, theme)
        nav.setBackgroundColor(cSurface)
        nav.selectedItemId = when (tab) { 1 -> R.id.nav_journal; 2 -> R.id.nav_weight; 3 -> R.id.nav_settings; else -> R.id.nav_today }
        nav.setOnItemSelectedListener {
            tab = when (it.itemId) { R.id.nav_journal -> 1; R.id.nav_weight -> 2; R.id.nav_settings -> 3; else -> 0 }
            body(content)
            true
        }
        outer.addView(nav, lin(MATCH, WRAP))

        rootView.addView(outer, lin(MATCH, MATCH))
        refresh = { body(content) }
        body(content)
    }

    private fun body(content: FrameLayout) {
        syncOutside()
        content.removeAllViews()
        val scroll = ScrollView(this)
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(16), dp(8), dp(16), dp(24))
        when (tab) {
            0 -> buildToday(col)
            1 -> buildJournal(col)
            2 -> buildWeight(col)
            else -> buildSettings(col)
        }
        scroll.addView(col, lin(MATCH, WRAP))
        content.addView(scroll, lin(MATCH, MATCH))
    }

    // ---------- today ----------

    private fun dateLabel(c: Calendar): String {
        val today = Calendar.getInstance()
        val isToday = dateKey(c) == dateKey(today)
        val y = Calendar.getInstance().also { it.add(Calendar.DAY_OF_YEAR, -1) }
        val isYesterday = dateKey(c) == dateKey(y)
        return when {
            isToday -> L.t("اليوم")
            isYesterday -> if (L.isAr()) "أمس" else "Yesterday"
            else -> "${L.dayName((c.get(Calendar.DAY_OF_WEEK) + 5) % 7)} · ${c.get(Calendar.DAY_OF_MONTH)}/${c.get(Calendar.MONTH) + 1}"
        }
    }

    private fun dateNav(col: LinearLayout) {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(0, dp(6), 0, dp(10))

        val prev = icon(if (L.isRtl()) R.drawable.ic_chevron_right else R.drawable.ic_chevron_left, 18, cOnSurfaceVariant)
        prev.setPadding(dp(8), dp(8), dp(8), dp(8))
        rippleBg(prev)
        prev.setOnClickListener { viewDate.add(Calendar.DAY_OF_YEAR, -1); refresh?.invoke() }
        row.addView(prev, lin(dp(34), dp(34)))

        row.addView(label(dateLabel(viewDate), 16f, cOnSurface, true).also { it.gravity = Gravity.CENTER }, lin(0, WRAP, 1f))

        val isToday = dateKey(viewDate) == todayKey()
        val next = icon(if (L.isRtl()) R.drawable.ic_chevron_left else R.drawable.ic_chevron_right, 18, if (isToday) cOnSurfaceMuted else cOnSurfaceVariant)
        next.setPadding(dp(8), dp(8), dp(8), dp(8))
        if (!isToday) {
            rippleBg(next)
            next.setOnClickListener { viewDate.add(Calendar.DAY_OF_YEAR, 1); refresh?.invoke() }
        }
        row.addView(next, lin(dp(34), dp(34)))
        col.addView(row, lin(MATCH, WRAP))
    }

    private fun progressBar(pct: Float, over: Boolean): View {
        val track = FrameLayout(this)
        track.background = rounded(cSurfaceVariant, 7)
        val fill = View(this)
        fill.background = rounded(if (over) cDanger else cPrimary, 7)
        track.addView(fill, FrameLayout.LayoutParams(0, dp(14)))
        track.post {
            val w = (track.width * pct.coerceIn(0f, 1f)).toInt()
            fill.layoutParams = FrameLayout.LayoutParams(w, dp(14))
        }
        return track
    }

    private fun macroBadge(text: String, c: Int): TextView {
        val t = TextView(this)
        t.text = text
        t.textSize = 12f
        t.setTypeface(t.typeface, Typeface.BOLD)
        t.setTextColor(c)
        t.background = rounded(cSurfaceVariant, 10)
        t.setPadding(dp(10), dp(6), dp(10), dp(6))
        return t
    }

    private fun buildToday(col: LinearLayout) {
        dateNav(col)
        val date = dateKey(viewDate)
        val goal = Calc.effectiveGoal(this, db, date)
        val carry = Calc.carryoverAmount(this, db, date)
        val totals = db.totalsForDate(date)
        val remaining = goal - totals.calories
        val over = remaining < 0

        val summary = card()
        val sCol = LinearLayout(this)
        sCol.orientation = LinearLayout.VERTICAL
        sCol.setPadding(dp(18), dp(18), dp(18), dp(18))

        val big = LinearLayout(this)
        big.orientation = LinearLayout.HORIZONTAL
        big.gravity = Gravity.CENTER_VERTICAL
        val bigNum = label(Math.abs(remaining).toString(), 34f, if (over) cDanger else cOnSurface, true)
        big.addView(bigNum)
        big.addView(label(" ${L.t("سعرة")}", 15f, cOnSurfaceVariant), lin(WRAP, WRAP).also { it.bottomMargin = dp(4); it.gravity = Gravity.BOTTOM })
        sCol.addView(big)
        sCol.addView(label(L.t(if (over) "متجاوَز" else "المتبقي"), 13.5f, cOnSurfaceVariant), lin(MATCH, WRAP).also { it.topMargin = dp(2) })

        if (carry > 0) {
            val carryChip = label("${L.t("نُقل")} $carry ${L.t("سعرة من تجاوز الأمس — هدف اليوم أخف شوي")}", 11.5f, cDanger)
            carryChip.background = rounded(cSurfaceVariant, 8)
            carryChip.setPadding(dp(10), dp(6), dp(10), dp(6))
            sCol.addView(carryChip, lin(WRAP, WRAP).also { it.topMargin = dp(8) })
        }

        sCol.addView(progressBar(totals.calories.toFloat() / goal.toFloat(), over), lin(MATCH, WRAP).also { it.topMargin = dp(14) })

        val goalRow = LinearLayout(this)
        goalRow.orientation = LinearLayout.HORIZONTAL
        goalRow.setPadding(0, dp(10), 0, 0)
        goalRow.addView(label("${totals.calories} ${L.t("سعرة")}", 12.5f, cOnSurfaceVariant), lin(0, WRAP, 1f))
        goalRow.addView(label("${L.t("الهدف اليومي")}: $goal", 12.5f, cOnSurfaceVariant))
        sCol.addView(goalRow)

        if (totals.protein > 0 || totals.carbs > 0 || totals.fat > 0) {
            val macroRow = LinearLayout(this)
            macroRow.orientation = LinearLayout.HORIZONTAL
            macroRow.setPadding(0, dp(12), 0, 0)
            macroRow.addView(macroBadge("P ${totals.protein.toInt()}g", cProtein), lin(WRAP, WRAP).also { it.marginEnd = dp(8) })
            macroRow.addView(macroBadge("C ${totals.carbs.toInt()}g", cCarbs), lin(WRAP, WRAP).also { it.marginEnd = dp(8) })
            macroRow.addView(macroBadge("F ${totals.fat.toInt()}g", cFat))
            sCol.addView(macroRow)
        }

        summary.addView(sCol)
        col.addView(summary, lin(MATCH, WRAP))

        // quick add from favorites — foods added once, then a single tap every day
        val favorites = db.favoritesAll()
        if (favorites.isNotEmpty()) {
            col.addView(sectionHeader("إضافة سريعة"))
            val hs = HorizontalScrollView(this)
            hs.isHorizontalScrollBarEnabled = false
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            for (f in favorites) {
                val card = LinearLayout(this)
                card.orientation = LinearLayout.VERTICAL
                card.gravity = Gravity.CENTER_HORIZONTAL
                card.background = rounded(cChipBg, 14)
                card.setPadding(dp(10), dp(10), dp(10), dp(9))
                card.addView(thumbView(f.photo, 44), lin(dp(44), dp(44)))
                val nameT = label(f.name, 12.5f, cChipText, true)
                nameT.maxLines = 1
                nameT.setPadding(0, dp(6), 0, 0)
                card.addView(nameT, lin(dp(70), WRAP))
                card.addView(label("${f.calories} ${L.t("سعرة")}", 11f, cChipText))
                rippleBg(card)
                card.setOnClickListener {
                    db.addFood(date, f.name, f.calories, f.protein, f.carbs, f.fat, f.photo)
                    refresh?.invoke()
                }
                row.addView(card, lin(WRAP, WRAP).also { it.marginEnd = dp(8) })
            }
            hs.addView(row)
            col.addView(hs, lin(MATCH, WRAP).also { it.topMargin = dp(4) })
        }

        val addRow = LinearLayout(this)
        addRow.orientation = LinearLayout.HORIZONTAL
        addRow.addView(primary("أضف طعام") { showAddFood(date) }, lin(0, WRAP, 1f).also { it.marginEnd = dp(8) })
        addRow.addView(secondary("⚡ ${L.t("سعرات بسرعة")}") { showQuickAddCalories(date) }, lin(0, WRAP, 1f))
        col.addView(addRow, lin(MATCH, WRAP).also { it.topMargin = dp(16) })

        val items = db.foodForDate(date)
        if (items.isEmpty()) {
            col.addView(label(L.t("لا توجد وجبات اليوم"), 13.5f, cOnSurfaceMuted).also {
                it.gravity = Gravity.CENTER
                it.setPadding(0, dp(24), 0, dp(8))
            })
        } else {
            col.addView(sectionHeader(dateLabel(viewDate)))
            val rows = items.map { f ->
                val row = LinearLayout(this)
                row.orientation = LinearLayout.HORIZONTAL
                row.gravity = Gravity.CENTER_VERTICAL
                row.setPadding(dp(16), dp(11), dp(16), dp(11))
                row.addView(thumbView(f.photo, 40), lin(dp(40), dp(40)).also { it.marginEnd = dp(12) })
                row.addView(label(f.name, 14.5f, cOnSurface), lin(0, WRAP, 1f))
                row.addView(label("${f.calories} ${L.t("سعرة")}", 13f, cOnSurfaceVariant), lin(WRAP, WRAP).also { it.marginEnd = dp(10) })
                val del = icon(R.drawable.ic_trash, 18, cOnSurfaceMuted)
                del.setPadding(dp(6), dp(6), dp(6), dp(6))
                rippleBg(del)
                del.setOnClickListener {
                    val photo = f.photo
                    db.deleteFood(f.id)
                    if (photo != null && !db.photoStillUsed(photo)) PhotoStore.delete(this, photo)
                    refresh?.invoke()
                }
                row.addView(del, lin(dp(30), dp(30)))
                row as View
            }
            col.addView(groupCard(rows), lin(MATCH, WRAP))
        }

        buildWeekStrip(col)
    }

    private fun buildWeekStrip(col: LinearLayout) {
        val days = (6 downTo 0).map { Calendar.getInstance().also { c -> c.add(Calendar.DAY_OF_YEAR, -it) } }
        val keys = days.map { dateKey(it) }
        val totals = db.totalsForDates(keys)

        col.addView(sectionHeader("هذا الأسبوع"))
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.weightSum = 7f
        for ((i, c) in days.withIndex()) {
            val key = keys[i]
            val eaten = totals[key] ?: 0
            val goal = Calc.effectiveGoal(this, db, key)
            val pct = if (goal > 0) (eaten.toFloat() / goal.toFloat()).coerceIn(0.03f, 1f) else 0.03f
            val selected = key == dateKey(viewDate)

            val cell = LinearLayout(this)
            cell.orientation = LinearLayout.VERTICAL
            cell.gravity = Gravity.BOTTOM
            cell.setPadding(dp(3), 0, dp(3), 0)

            val barTrack = FrameLayout(this)
            barTrack.background = rounded(cSurfaceVariant, 6)
            val bar = View(this)
            bar.background = rounded(if (eaten > goal) cDanger else if (eaten > 0) cSuccess else cOutline, 6)
            barTrack.addView(bar, FrameLayout.LayoutParams(MATCH, 0).also { it.gravity = Gravity.BOTTOM })
            barTrack.post {
                bar.layoutParams = FrameLayout.LayoutParams(MATCH, (barTrack.height * pct).toInt()).also { it.gravity = Gravity.BOTTOM }
            }
            if (selected) barTrack.background = rounded(cSurfaceVariant, 6, cPrimary, 1)
            rippleBg(barTrack)
            barTrack.setOnClickListener { viewDate = c; refresh?.invoke() }
            cell.addView(barTrack, lin(MATCH, dp(48)))
            cell.addView(label(L.dayAbbrev((c.get(Calendar.DAY_OF_WEEK) + 5) % 7), 10.5f, if (selected) cPrimary else cOnSurfaceMuted).also {
                it.gravity = Gravity.CENTER
                it.setPadding(0, dp(4), 0, 0)
            })
            row.addView(cell, lin(0, WRAP, 1f))
        }
        col.addView(row, lin(MATCH, WRAP).also { it.topMargin = dp(4) })
    }

    /** A minimal entry point for when the user just wants to log a number of calories
     *  quickly, without naming a food or filling in macros. */
    private fun showQuickAddCalories(date: String) {
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(20), dp(16), dp(20), dp(8))

        col.addView(fieldLabel("السعرات"))
        val calE = numberInput("السعرات", "")
        col.addView(calE, lin(MATCH, WRAP))

        col.addView(fieldLabel("ملاحظة (اختياري)"))
        val noteE = numberInput("مثلاً: وجبة خفيفة", "").also { it.inputType = InputType.TYPE_CLASS_TEXT }
        col.addView(noteE, lin(MATCH, WRAP))

        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(L.t("سعرات بسرعة"))
            .setView(col)
            .setPositiveButton(L.t("حفظ")) { _, _ ->
                val cal = calE.text.toString().toIntOrNull() ?: return@setPositiveButton
                val note = noteE.text.toString().trim()
                db.addFood(date, note.ifBlank { L.t("سعرات بسرعة") }, cal, 0f, 0f, 0f)
                refresh?.invoke()
            }
            .setNegativeButton(L.t("إلغاء"), null)
            .show()
    }

    private class PrefillFood(val name: String = "", val calories: Int, val protein: Float, val carbs: Float, val fat: Float, val photo: String?)

    private fun showAddFood(date: String, prefill: PrefillFood? = null) {
        lateinit var dialog: AlertDialog

        val scroll = ScrollView(this)
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(20), dp(16), dp(20), dp(8))

        var photoPath: String? = prefill?.photo

        // photo + scan row
        val photoBox = FrameLayout(this)
        photoBox.background = rounded(cSurfaceVariant, 14)
        val photoImg = ImageView(this)
        photoImg.scaleType = ImageView.ScaleType.CENTER_CROP
        photoBox.addView(photoImg, FrameLayout.LayoutParams(MATCH, MATCH))
        val photoIcon = icon(R.drawable.ic_camera, 26, cOnSurfaceMuted)
        photoBox.addView(photoIcon, FrameLayout.LayoutParams(WRAP, WRAP).also { it.gravity = Gravity.CENTER })
        fun applyPhoto(path: String?) {
            photoPath = path
            if (path != null) {
                photoImg.setImageBitmap(PhotoStore.loadThumbnail(this, path, 200))
                photoIcon.visibility = View.GONE
            } else {
                photoImg.setImageDrawable(null)
                photoIcon.visibility = View.VISIBLE
            }
        }
        applyPhoto(photoPath)
        rippleBg(photoBox)
        photoBox.setOnClickListener { choosePhotoSource { path -> applyPhoto(path) } }

        val scanBtn = secondary("📷 ${L.t("امسح المنتج")}") {
            dialog.dismiss()
            showScanChooser(date)
        }

        val photoRow = LinearLayout(this)
        photoRow.orientation = LinearLayout.HORIZONTAL
        photoRow.gravity = Gravity.CENTER_VERTICAL
        photoRow.addView(photoBox, lin(dp(72), dp(72)))
        photoRow.addView(scanBtn, lin(0, WRAP, 1f).also { it.marginStart = dp(12) })
        col.addView(photoRow, lin(MATCH, WRAP).also { it.bottomMargin = dp(12) })

        val nameE = numberInput("اسم الطعام", prefill?.name ?: "").also { it.inputType = InputType.TYPE_CLASS_TEXT }
        col.addView(fieldLabel("اسم الطعام"))
        col.addView(nameE, lin(MATCH, WRAP))

        val calE = numberInput("السعرات", prefill?.calories?.toString() ?: "")
        col.addView(fieldLabel("السعرات"))
        col.addView(calE, lin(MATCH, WRAP))

        col.addView(sectionHeader("تفاصيل إضافية (اختياري)"))
        val pE = numberInput("بروتين (غ)", prefill?.protein?.let { formatMacro(it) } ?: "", true)
        val cE = numberInput("كارب (غ)", prefill?.carbs?.let { formatMacro(it) } ?: "", true)
        val fE = numberInput("دهون (غ)", prefill?.fat?.let { formatMacro(it) } ?: "", true)
        val macroRow = LinearLayout(this)
        macroRow.orientation = LinearLayout.HORIZONTAL
        for (e in listOf(pE, cE, fE)) macroRow.addView(e, lin(0, WRAP, 1f).also { it.marginEnd = dp(6) })
        col.addView(macroRow)

        var saveFav = false
        col.addView(toggleRow("⭐ ${L.t("أضفها للمفضلة أيضاً")}", false) { saveFav = it },
            lin(MATCH, WRAP).also { it.topMargin = dp(14) })

        scroll.addView(col)
        dialog = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(L.t("أضف طعام"))
            .setView(scroll)
            .setPositiveButton(L.t("حفظ")) { _, _ ->
                val name = nameE.text.toString().trim().ifBlank { return@setPositiveButton }
                val cal = calE.text.toString().toIntOrNull() ?: return@setPositiveButton
                val p = pE.text.toString().toFloatOrNull() ?: 0f
                val c = cE.text.toString().toFloatOrNull() ?: 0f
                val f = fE.text.toString().toFloatOrNull() ?: 0f
                db.addFood(date, name, cal, p, c, f, photoPath)
                if (saveFav) db.addFavorite(name, cal, p, c, f, photoPath)
                refresh?.invoke()
            }
            .setNegativeButton(L.t("إلغاء"), null)
            .show()
    }

    private fun formatMacro(v: Float): String {
        if (v <= 0f) return ""
        val rounded = Math.round(v * 10) / 10.0
        return if (rounded == rounded.toLong().toDouble()) rounded.toLong().toString()
        else String.format(Locale.US, "%.1f", rounded)
    }

    private fun showScanChooser(date: String) {
        val options = arrayOf(L.t("امسح الباركود (الأسرع)"), L.t("امسح ملصق المكونات"))
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(L.t("امسح المنتج"))
            .setItems(options) { _, which ->
                if (which == 0) startBarcodeScanFlow(date) else startScanFlow(date)
            }
            .show()
    }

    private fun startBarcodeScanFlow(date: String) {
        launchCameraForBarcode { barcode, photoName ->
            if (barcode == null) {
                if (photoName.isNotBlank()) toast(L.t("لم يتم العثور على باركود — جرّب مسح ملصق المكونات بدلاً من ذلك"))
                showAddFood(date, prefill = if (photoName.isNotBlank()) PrefillFood(calories = 0, protein = 0f, carbs = 0f, fat = 0f, photo = photoName) else null)
                return@launchCameraForBarcode
            }
            toast(L.t("جارِ البحث عن المنتج…"))
            ProductLookup.lookup(barcode) { nutrition, productName ->
                runOnUiThread {
                    if (nutrition == null) {
                        toast(L.t("لم يتم إيجاد بيانات لهذا المنتج — أدخلها يدوياً أو جرّب مسح الملصق"))
                        showAddFood(
                            date,
                            prefill = PrefillFood(
                                name = productName ?: "", calories = 0, protein = 0f, carbs = 0f, fat = 0f,
                                photo = photoName.ifBlank { null },
                            ),
                        )
                    } else {
                        showScanReview(nutrition, photoName, date, productName)
                    }
                }
            }
        }
    }

    private fun startScanFlow(date: String) {
        launchCameraForScan { nutrition, photoName ->
            if (nutrition == null) {
                if (photoName.isNotBlank()) toast(L.t("تعذّر قراءة الملصق — أدخل القيم يدوياً"))
                showAddFood(date, prefill = if (photoName.isNotBlank()) PrefillFood(calories = 0, protein = 0f, carbs = 0f, fat = 0f, photo = photoName) else null)
            } else {
                showScanReview(nutrition, photoName, date)
            }
        }
    }

    private fun showScanReview(nutrition: ScannedNutrition, photoName: String, date: String, productName: String? = null) {
        val scroll = ScrollView(this)
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(20), dp(12), dp(20), dp(8))

        col.addView(label(L.t("القيم لكل 100 غ تقريباً — راجعها وعدّلها إذا احتجت"), 12f, cOnSurfaceVariant).also {
            it.setPadding(0, 0, 0, dp(10))
        })

        col.addView(fieldLabel("سعرات / 100غ"))
        val kcalE = numberInput("سعرات / 100غ", formatMacro(nutrition.kcalPer100).ifBlank { "0" })
        col.addView(kcalE, lin(MATCH, WRAP))

        col.addView(sectionHeader("لكل 100 غرام"))
        val pE = numberInput("بروتين", formatMacro(nutrition.proteinPer100), true)
        val cE = numberInput("كارب", formatMacro(nutrition.carbsPer100), true)
        val fE = numberInput("دهون", formatMacro(nutrition.fatPer100), true)
        val macroRow = LinearLayout(this)
        macroRow.orientation = LinearLayout.HORIZONTAL
        for (e in listOf(pE, cE, fE)) macroRow.addView(e, lin(0, WRAP, 1f).also { it.marginEnd = dp(6) })
        col.addView(macroRow)

        col.addView(fieldLabel("كم غرام أكلت؟"))
        val gramsE = numberInput("الكمية بالغرام", "100", true)
        col.addView(gramsE, lin(MATCH, WRAP))

        scroll.addView(col)
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(L.t("مراجعة المسح"))
            .setView(scroll)
            .setPositiveButton(L.t("متابعة")) { _, _ ->
                val grams = gramsE.text.toString().toFloatOrNull()
                if (grams == null || grams <= 0f) {
                    toast(L.t("أدخل كمية صحيحة بالغرام"))
                    return@setPositiveButton
                }
                val factor = grams / 100f
                val per100kcal = kcalE.text.toString().toFloatOrNull() ?: 0f
                val per100p = pE.text.toString().toFloatOrNull() ?: 0f
                val per100c = cE.text.toString().toFloatOrNull() ?: 0f
                val per100f = fE.text.toString().toFloatOrNull() ?: 0f
                showAddFood(
                    date,
                    prefill = PrefillFood(
                        name = productName ?: "",
                        calories = Math.round(per100kcal * factor),
                        protein = per100p * factor,
                        carbs = per100c * factor,
                        fat = per100f * factor,
                        photo = photoName.ifBlank { null },
                    )
                )
            }
            .setNegativeButton(L.t("إلغاء"), null)
            .show()
    }

    /** A tap-to-toggle row (used where a plain checkbox would clash with the hand-built dark styling). */
    private fun toggleRow(text: String, initial: Boolean, onChange: (Boolean) -> Unit): View {
        var on = initial
        lateinit var row: View
        fun build(): View {
            val r = LinearLayout(this)
            r.orientation = LinearLayout.HORIZONTAL
            r.gravity = Gravity.CENTER_VERTICAL
            r.setPadding(dp(14), dp(12), dp(14), dp(12))
            r.background = if (on) rounded(cChipBg, 14, cPrimary, 1) else rounded(cSurfaceVariant, 14)
            val dot = View(this)
            dot.background = rounded(if (on) cPrimary else cOutline, 7)
            r.addView(dot, lin(dp(14), dp(14)).also { it.marginEnd = dp(12) })
            r.addView(label(text, 13.5f, if (on) cOnSurface else cOnSurfaceVariant), lin(0, WRAP, 1f))
            rippleBg(r)
            r.setOnClickListener {
                on = !on
                onChange(on)
                val parent = r.parent as? LinearLayout ?: return@setOnClickListener
                val idx = parent.indexOfChild(r)
                parent.removeViewAt(idx)
                parent.addView(build(), idx, r.layoutParams)
            }
            return r
        }
        row = build()
        return row
    }

    // ---------- journal ----------

    private fun buildJournal(col: LinearLayout) {
        val entries = db.journalAll().toMutableList()
        if (entries.none { it.date == todayKey() }) entries.add(0, JournalEntry(todayKey(), "", 0))

        for (e in entries) {
            val c = Calendar.getInstance()
            c.time = DATE_FMT.parse(e.date) ?: c.time
            val isToday = e.date == todayKey()

            val cardV = card()
            val cCol = LinearLayout(this)
            cCol.orientation = LinearLayout.VERTICAL
            cCol.setPadding(dp(16), dp(14), dp(16), dp(14))

            val head = LinearLayout(this)
            head.orientation = LinearLayout.HORIZONTAL
            head.gravity = Gravity.CENTER_VERTICAL
            head.addView(label(if (isToday) L.t("اليوم") else "${L.dayName((c.get(Calendar.DAY_OF_WEEK) + 5) % 7)}", 15f, cOnSurface, true), lin(0, WRAP, 1f))
            head.addView(label("${c.get(Calendar.DAY_OF_MONTH)}/${c.get(Calendar.MONTH) + 1}/${c.get(Calendar.YEAR)}", 12.5f, cOnSurfaceVariant))
            cCol.addView(head)
            cCol.addView(dashedDivider(), lin(MATCH, WRAP).also { it.topMargin = dp(8); it.bottomMargin = dp(8) })

            val bodyText = if (e.text.isBlank()) L.t("لم تكتب شيئاً بعد") else e.text
            val bodyColor = if (e.text.isBlank()) cOnSurfaceMuted else cOnSurfaceVariant
            val bodyT = label(bodyText, 13.5f, bodyColor)
            bodyT.maxLines = 4
            bodyT.ellipsize = android.text.TextUtils.TruncateAt.END
            cCol.addView(bodyT)

            cardV.addView(cCol)
            rippleBg(cardV)
            cardV.setOnClickListener { showJournalEditor(e.date) }
            col.addView(cardV, lin(MATCH, WRAP).also { it.topMargin = dp(10) })
        }
    }

    private fun showJournalEditor(date: String) {
        val c = Calendar.getInstance()
        c.time = DATE_FMT.parse(date) ?: c.time
        val title = "${L.dayName((c.get(Calendar.DAY_OF_WEEK) + 5) % 7)} · ${c.get(Calendar.DAY_OF_MONTH)}/${c.get(Calendar.MONTH) + 1}"

        val e = EditText(this)
        e.setText(db.journalGet(date))
        e.hint = L.t("اكتب كيف كان يومك...")
        e.setHintTextColor(cOnSurfaceMuted)
        e.setTextColor(cOnSurface)
        e.gravity = Gravity.TOP or (if (L.isRtl()) Gravity.END else Gravity.START)
        e.minLines = 6
        e.background = rounded(cSurfaceVariant, 12)
        e.setPadding(dp(14), dp(12), dp(14), dp(12))
        val scroll = ScrollView(this)
        val wrap = FrameLayout(this)
        wrap.setPadding(dp(20), dp(12), dp(20), 0)
        wrap.addView(e, lin(MATCH, WRAP))
        scroll.addView(wrap, lin(MATCH, WRAP))

        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(title)
            .setView(scroll)
            .setPositiveButton(L.t("حفظ")) { _, _ -> db.journalSet(date, e.text.toString().trim()); refresh?.invoke() }
            .setNegativeButton(L.t("إلغاء"), null)
            .show()
    }

    // ---------- weight ----------

    private fun formatKg(v: Float): String {
        val rounded = Math.round(v * 10) / 10.0
        return if (rounded == rounded.toLong().toDouble()) rounded.toLong().toString()
        else String.format(Locale.US, "%.1f", rounded)
    }

    private fun shortDate(dateStr: String): String {
        val c = Calendar.getInstance()
        c.time = DATE_FMT.parse(dateStr) ?: return dateStr
        return "${c.get(Calendar.DAY_OF_MONTH)}/${c.get(Calendar.MONTH) + 1}"
    }

    private fun buildWeight(col: LinearLayout) {
        val history = db.weightHistory()
        val latest = history.firstOrNull()
        val first = history.lastOrNull()
        val currentKg = latest?.kg ?: Profile.weightKg(this)

        col.addView(sectionHeader("الوزن"))

        val card1 = card()
        val c1 = LinearLayout(this)
        c1.orientation = LinearLayout.VERTICAL
        c1.setPadding(dp(18), dp(18), dp(18), dp(18))

        c1.addView(label(L.t("وزنك الحالي"), 12.5f, cOnSurfaceVariant))
        val bigRow = LinearLayout(this)
        bigRow.orientation = LinearLayout.HORIZONTAL
        bigRow.gravity = Gravity.CENTER_VERTICAL
        bigRow.addView(label(formatKg(currentKg), 30f, cOnSurface, true))
        bigRow.addView(label(" ${L.t("كغ")}", 14f, cOnSurfaceVariant), lin(WRAP, WRAP).also { it.bottomMargin = dp(3); it.gravity = Gravity.BOTTOM })
        c1.addView(bigRow, lin(WRAP, WRAP).also { it.topMargin = dp(4) })
        if (latest != null) {
            c1.addView(label("${L.t("آخر تسجيل")}: ${shortDate(latest.date)}", 11.5f, cOnSurfaceMuted), lin(WRAP, WRAP).also { it.topMargin = dp(2) })
        }
        c1.addView(primary("تسجيل وزن اليوم") { showLogWeight() }, lin(MATCH, WRAP).also { it.topMargin = dp(14) })
        card1.addView(c1)
        col.addView(card1, lin(MATCH, WRAP))

        if (Profile.isGoalWeightSet(this) && first != null) {
            val startKg = first.kg
            val goalKg = Profile.goalWeightKg(this)
            val totalDelta = startKg - goalKg
            val doneDelta = startKg - currentKg
            val pct = if (totalDelta != 0f) (doneDelta / totalDelta).coerceIn(0f, 1f) else 1f
            val remainingKg = Math.abs(currentKg - goalKg)
            val reached = remainingKg < 0.1f

            val card2 = card()
            val c2 = LinearLayout(this)
            c2.orientation = LinearLayout.VERTICAL
            c2.setPadding(dp(18), dp(18), dp(18), dp(18))
            c2.addView(label(L.t(if (reached) "وصلت إلى هدفك 🎉" else "باقي على هدفك"), 13f, cOnSurfaceVariant))

            if (!reached) {
                val bigRow2 = LinearLayout(this)
                bigRow2.orientation = LinearLayout.HORIZONTAL
                bigRow2.gravity = Gravity.CENTER_VERTICAL
                bigRow2.addView(label(formatKg(remainingKg), 26f, cPrimary, true))
                bigRow2.addView(label(" ${L.t("كغ")}", 13f, cOnSurfaceVariant), lin(WRAP, WRAP).also { it.bottomMargin = dp(3); it.gravity = Gravity.BOTTOM })
                c2.addView(bigRow2, lin(WRAP, WRAP).also { it.topMargin = dp(4) })
            }

            c2.addView(progressBar(pct, false), lin(MATCH, WRAP).also { it.topMargin = dp(12) })

            val metaRow = LinearLayout(this)
            metaRow.orientation = LinearLayout.HORIZONTAL
            metaRow.addView(label("${L.t("البداية")}: ${formatKg(startKg)} ${L.t("كغ")}", 11.5f, cOnSurfaceMuted), lin(0, WRAP, 1f))
            metaRow.addView(label("${L.t("الهدف")}: ${formatKg(goalKg)} ${L.t("كغ")}", 11.5f, cOnSurfaceMuted))
            c2.addView(metaRow, lin(MATCH, WRAP).also { it.topMargin = dp(6) })

            val changeText = when {
                doneDelta > 0.05f -> "${L.t("خسرت")} ${formatKg(doneDelta)} ${L.t("كغ حتى الآن")}"
                doneDelta < -0.05f -> "${L.t("زدت")} ${formatKg(-doneDelta)} ${L.t("كغ حتى الآن")}"
                else -> L.t("لا تغيير بعد")
            }
            c2.addView(label(changeText, 12f, if (doneDelta > 0.05f) cSuccess else cOnSurfaceVariant), lin(MATCH, WRAP).also { it.topMargin = dp(10) })

            card2.addView(c2)
            rippleBg(card2)
            card2.setOnClickListener { showSetGoalWeight() }
            col.addView(card2, lin(MATCH, WRAP).also { it.topMargin = dp(12) })
        } else {
            col.addView(groupCard(listOf(
                iconRow(R.drawable.ic_target, "حدد هدف الوزن", showChevron = true, onClick = { showSetGoalWeight() })
            )), lin(MATCH, WRAP).also { it.topMargin = dp(12) })
        }

        if (history.isNotEmpty()) {
            col.addView(sectionHeader("سجل الوزن"))
            val rows = history.mapIndexed { i, entry ->
                val prev = history.getOrNull(i + 1) // one entry further back in time
                val delta = prev?.let { entry.kg - it.kg }

                val row = LinearLayout(this)
                row.orientation = LinearLayout.HORIZONTAL
                row.gravity = Gravity.CENTER_VERTICAL
                row.setPadding(dp(16), dp(13), dp(16), dp(13))
                row.addView(label(shortDate(entry.date), 14.5f, cOnSurface), lin(0, WRAP, 1f))
                if (delta != null && Math.abs(delta) >= 0.05f) {
                    val deltaText = (if (delta > 0) "+" else "") + formatKg(delta)
                    row.addView(label(deltaText, 12.5f, if (delta > 0) cDanger else cSuccess), lin(WRAP, WRAP).also { it.marginEnd = dp(10) })
                }
                row.addView(label("${formatKg(entry.kg)} ${L.t("كغ")}", 14f, cOnSurfaceVariant), lin(WRAP, WRAP).also { it.marginEnd = dp(10) })
                val del = icon(R.drawable.ic_trash, 18, cOnSurfaceMuted)
                del.setPadding(dp(6), dp(6), dp(6), dp(6))
                rippleBg(del)
                del.setOnClickListener { db.deleteWeightEntry(entry.date); refresh?.invoke() }
                row.addView(del, lin(dp(30), dp(30)))
                row as View
            }
            col.addView(groupCard(rows), lin(MATCH, WRAP))
        }
    }

    private fun showLogWeight() {
        val existing = db.weightHistory().firstOrNull { it.date == todayKey() }
        val initial = existing?.kg?.let { formatKg(it) } ?: Profile.weightKg(this).let { if (it > 0f) formatKg(it) else "" }

        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(20), dp(8), dp(20), dp(8))
        col.addView(fieldLabel("الوزن (كغ)"))
        val input = numberInput("الوزن (كغ)", initial, true)
        col.addView(input, lin(MATCH, WRAP))

        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(L.t("تسجيل وزن اليوم"))
            .setView(col)
            .setPositiveButton(L.t("حفظ")) { _, _ ->
                val kg = input.text.toString().trim().toFloatOrNull()
                if (kg == null || kg <= 0f) {
                    Toast.makeText(this, L.t("أدخل وزناً صحيحاً"), Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                db.logWeight(todayKey(), kg)
                Profile.save(this, Profile.sex(this), Profile.age(this), Profile.heightCm(this), kg, Profile.activity(this), Profile.goal(this))
                refresh?.invoke()
            }
            .setNegativeButton(L.t("إلغاء"), null)
            .show()
    }

    private fun showSetGoalWeight() {
        val initial = if (Profile.isGoalWeightSet(this)) formatKg(Profile.goalWeightKg(this)) else ""

        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(20), dp(8), dp(20), dp(8))
        col.addView(fieldLabel("هدف الوزن (كغ)"))
        val input = numberInput("هدف الوزن (كغ)", initial, true)
        col.addView(input, lin(MATCH, WRAP))

        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(L.t("حدد هدف الوزن"))
            .setView(col)
            .setPositiveButton(L.t("حفظ")) { _, _ ->
                val kg = input.text.toString().trim().toFloatOrNull()
                if (kg == null || kg <= 0f) {
                    Toast.makeText(this, L.t("أدخل وزناً صحيحاً"), Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                Profile.setGoalWeightKg(this, kg)
                if (db.weightHistory().isEmpty()) db.logWeight(todayKey(), Profile.weightKg(this))
                refresh?.invoke()
            }
            .setNegativeButton(L.t("إلغاء"), null)
            .show()
    }

    /** Lets the user set the daily calorie goal directly instead of relying on the
     *  automatic Mifflin-St Jeor estimate — useful for anyone who already has a target
     *  number from a doctor, a coach, or another app. A neutral button clears the manual
     *  value and goes back to the automatic calculation. */
    private fun showEditDailyGoal() {
        val initial = if (Profile.hasManualGoal(this)) Profile.manualGoalKcal(this).toString() else Calc.dailyGoal(this).toString()

        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(20), dp(8), dp(20), dp(8))
        col.addView(fieldLabel("الهدف اليومي"))
        val input = numberInput("الهدف اليومي", initial, false)
        col.addView(input, lin(MATCH, WRAP))
        col.addView(label(L.t("يمكنك إدخال رقم محدد، أو استخدام الحساب التلقائي"), 12.5f, cOnSurfaceVariant).also {
            it.setPadding(0, dp(8), 0, 0)
        })

        val dialog = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(L.t("الهدف اليومي"))
            .setView(col)
            .setPositiveButton(L.t("حفظ")) { _, _ ->
                val kcal = input.text.toString().trim().toIntOrNull()
                if (kcal == null || kcal <= 0) {
                    Toast.makeText(this, L.t("أدخل هدفاً صحيحاً بالسعرات"), Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                Profile.setManualGoalKcal(this, kcal)
                syncOutside()
                refresh?.invoke()
            }
            .setNeutralButton(L.t("الحساب التلقائي")) { _, _ ->
                Profile.clearManualGoal(this)
                syncOutside()
                refresh?.invoke()
            }
            .setNegativeButton(L.t("إلغاء"), null)
            .create()
        dialog.show()
    }

    // ---------- settings ----------

    private fun buildSettings(col: LinearLayout) {
        col.addView(sectionHeader("الملف الشخصي"))
        val goal = Calc.dailyGoal(this)
        val goalValue = "$goal ${L.t("سعرة")}" + if (Profile.hasManualGoal(this)) " · ${L.t("يدوي")}" else ""
        col.addView(groupCard(listOf(
            iconRow(R.drawable.ic_target, "الهدف اليومي", goalValue, showChevron = true, onClick = { showEditDailyGoal() }),
            iconRow(R.drawable.ic_tune, "العمر", Profile.age(this).toString()),
            iconRow(R.drawable.ic_tune, "الطول (سم)", Profile.heightCm(this).toInt().toString()),
            iconRow(R.drawable.ic_tune, "الوزن (كغ)", Profile.weightKg(this).toInt().toString()),
            iconRow(R.drawable.ic_tune, "الهدف", L.t(Calc.goalLabel(Profile.goal(this))), showChevron = true, onClick = { showEditProfile() }),
        )), lin(MATCH, WRAP))

        col.addView(sectionHeader("المفضلة"))
        val favs = db.favoritesAll()
        if (favs.isEmpty()) {
            col.addView(label(L.t("لا توجد مفضلة بعد"), 13f, cOnSurfaceMuted).also { it.setPadding(dp(4), 0, dp(4), dp(8)) })
        } else {
            col.addView(groupCard(favs.map { f ->
                val row = LinearLayout(this)
                row.orientation = LinearLayout.HORIZONTAL
                row.gravity = Gravity.CENTER_VERTICAL
                row.setPadding(dp(16), dp(11), dp(16), dp(11))
                row.addView(thumbView(f.photo, 40), lin(dp(40), dp(40)).also { it.marginEnd = dp(12) })
                row.addView(label(f.name, 14.5f, cOnSurface), lin(0, WRAP, 1f))
                row.addView(label("${f.calories} ${L.t("سعرة")}", 13f, cOnSurfaceVariant), lin(WRAP, WRAP).also { it.marginEnd = dp(10) })
                val del = icon(R.drawable.ic_trash, 18, cOnSurfaceMuted)
                del.setPadding(dp(6), dp(6), dp(6), dp(6))
                rippleBg(del)
                del.setOnClickListener {
                    val photo = f.photo
                    db.deleteFavorite(f.id)
                    if (photo != null && !db.photoStillUsed(photo)) PhotoStore.delete(this, photo)
                    refresh?.invoke()
                }
                row.addView(del, lin(dp(30), dp(30)))
                row as View
            }), lin(MATCH, WRAP))
        }
        col.addView(secondary("+ ${L.t("أضف للمفضلة")}") { showAddFavorite() }, lin(MATCH, WRAP).also { it.topMargin = dp(10) })

        col.addView(sectionHeader("الإشعار والويدجت"))
        val widgetRows = mutableListOf(
            iconRow(R.drawable.ic_flame, "إشعار متبقي السعرات", L.t(if (Profile.notifEnabled(this)) "مفعّل" else "متوقف"), showChevron = true, onClick = {
                Profile.setNotifEnabled(this, !Profile.notifEnabled(this))
                syncOutside()
                refresh?.invoke()
            })
        )
        if (canPinWidget()) {
            widgetRows.add(iconRow(R.drawable.ic_target, "إضافة ويدجت السعرات المتبقية", showChevron = true, onClick = { pinRemainingWidget() }))
        }
        col.addView(groupCard(widgetRows), lin(MATCH, WRAP))

        col.addView(sectionHeader("اللغة"))
        col.addView(groupCard(listOf(
            iconRow(R.drawable.ic_target, "اللغة", L.name(), showChevron = true, onClick = {
                showLanguagePicker { showMain() }
            })
        )), lin(MATCH, WRAP))

        col.addView(sectionHeader("النسخ الاحتياطي"))
        val backupDesc = if (AutoBackup.hasTarget(this))
            L.t("بياناتك تُحفظ تلقائياً في الملف الذي اخترته، وتبقى محفوظة حتى لو حذفت التطبيق")
        else
            L.t("اضغط «تصدير» مرة واحدة لتحديد مكان حفظ بياناتك — بعدها تُحفظ كل التغييرات هناك تلقائياً وتبقى محفوظة حتى لو حذفت التطبيق")
        col.addView(label(backupDesc, 12.5f, cOnSurfaceVariant).also {
            it.setPadding(dp(4), 0, dp(4), dp(10))
        })
        val backupRow = LinearLayout(this)
        backupRow.orientation = LinearLayout.HORIZONTAL
        backupRow.addView(secondary("📤 ${L.t("تصدير نسخة احتياطية")}") { exportBackup() }, lin(0, WRAP, 1f).also { it.marginEnd = dp(8) })
        backupRow.addView(secondary("📥 ${L.t("استيراد نسخة احتياطية")}") { confirmImportBackup() }, lin(0, WRAP, 1f))
        col.addView(backupRow, lin(MATCH, WRAP))

        col.addView(sectionHeader("منطقة الخطر"))
        col.addView(groupCard(listOf(
            iconRow(R.drawable.ic_trash, "حذف كل البيانات", danger = true, onClick = { confirmWipe() })
        )), lin(MATCH, WRAP))
    }

    private fun showAddFavorite() {
        val scroll = ScrollView(this)
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(20), dp(16), dp(20), dp(8))

        var photoPath: String? = null
        val photoBox = FrameLayout(this)
        photoBox.background = rounded(cSurfaceVariant, 14)
        val photoImg = ImageView(this)
        photoImg.scaleType = ImageView.ScaleType.CENTER_CROP
        photoBox.addView(photoImg, FrameLayout.LayoutParams(MATCH, MATCH))
        val photoIcon = icon(R.drawable.ic_camera, 26, cOnSurfaceMuted)
        photoBox.addView(photoIcon, FrameLayout.LayoutParams(WRAP, WRAP).also { it.gravity = Gravity.CENTER })
        rippleBg(photoBox)
        photoBox.setOnClickListener {
            choosePhotoSource { path ->
                photoPath = path
                photoImg.setImageBitmap(PhotoStore.loadThumbnail(this, path, 200))
                photoIcon.visibility = View.GONE
            }
        }
        col.addView(photoBox, lin(dp(72), dp(72)).also { it.bottomMargin = dp(12) })

        val nameE = numberInput("اسم الطعام", "").also { it.inputType = InputType.TYPE_CLASS_TEXT }
        col.addView(fieldLabel("اسم الطعام"))
        col.addView(nameE, lin(MATCH, WRAP))

        val calE = numberInput("السعرات", "")
        col.addView(fieldLabel("السعرات"))
        col.addView(calE, lin(MATCH, WRAP))

        col.addView(sectionHeader("تفاصيل إضافية (اختياري)"))
        val pE = numberInput("بروتين (غ)", "", true)
        val cE = numberInput("كارب (غ)", "", true)
        val fE = numberInput("دهون (غ)", "", true)
        val macroRow = LinearLayout(this)
        macroRow.orientation = LinearLayout.HORIZONTAL
        for (e in listOf(pE, cE, fE)) macroRow.addView(e, lin(0, WRAP, 1f).also { it.marginEnd = dp(6) })
        col.addView(macroRow)

        scroll.addView(col)
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(L.t("أضف للمفضلة"))
            .setView(scroll)
            .setPositiveButton(L.t("حفظ")) { _, _ ->
                val name = nameE.text.toString().trim().ifBlank { return@setPositiveButton }
                val cal = calE.text.toString().toIntOrNull() ?: return@setPositiveButton
                db.addFavorite(name, cal, pE.text.toString().toFloatOrNull() ?: 0f,
                    cE.text.toString().toFloatOrNull() ?: 0f, fE.text.toString().toFloatOrNull() ?: 0f, photoPath)
                refresh?.invoke()
            }
            .setNegativeButton(L.t("إلغاء"), null)
            .show()
    }

    private fun showEditProfile() {
        val state = FormState(Profile.sex(this), Profile.age(this).toString(), Profile.heightCm(this).toInt().toString(), Profile.weightKg(this).toInt().toString(), Profile.activity(this), Profile.goal(this))
        val scroll = ScrollView(this)
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(20), dp(8), dp(20), dp(8))
        profileForm(col, state)
        scroll.addView(col)

        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(L.t("الملف الشخصي"))
            .setView(scroll)
            .setPositiveButton(L.t("احفظ الملف الشخصي")) { _, _ -> if (validAndSave(state)) refresh?.invoke() }
            .setNegativeButton(L.t("إلغاء"), null)
            .show()
    }

    private fun canPinWidget(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        val mgr = getSystemService(android.appwidget.AppWidgetManager::class.java) ?: return false
        return mgr.isRequestPinAppWidgetSupported
    }

    private fun pinRemainingWidget() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val mgr = getSystemService(android.appwidget.AppWidgetManager::class.java) ?: return
        val provider = android.content.ComponentName(this, RemainingWidget::class.java)
        if (!mgr.isRequestPinAppWidgetSupported) {
            Toast.makeText(this, L.t("أضف الويدجت يدوياً من شاشة الهاتف الرئيسية"), Toast.LENGTH_LONG).show()
            return
        }
        try {
            mgr.requestPinAppWidget(provider, null, null)
        } catch (e: Exception) {
            Toast.makeText(this, L.t("تعذّرت إضافة الويدجت"), Toast.LENGTH_SHORT).show()
        }
    }

    private fun confirmWipe() {
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(L.t("حذف كل البيانات"))
            .setMessage(L.t("متأكد من حذف كل البيانات؟ هذا الإجراء لا يمكن التراجع عنه"))
            .setPositiveButton(L.t("حذف")) { _, _ ->
                db.writableDatabase.execSQL("DELETE FROM food")
                db.writableDatabase.execSQL("DELETE FROM journal")
                db.writableDatabase.execSQL("DELETE FROM favorites")
                db.writableDatabase.execSQL("DELETE FROM weight_log")
                PhotoStore.deleteAll(this)
                getSharedPreferences("sa_cfg", MODE_PRIVATE).edit().clear().apply()
                Notif.cancel(this)
                L.load(this)
                showSetup()
            }
            .setNegativeButton(L.t("إلغاء"), null)
            .show()
    }

    // ---------- backup export / import ----------

    private fun exportBackup() {
        try {
            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT)
            intent.addCategory(Intent.CATEGORY_OPENABLE)
            intent.type = "application/json"
            intent.putExtra(Intent.EXTRA_TITLE, "caleasy_backup_${todayKey()}.json")
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQ_BACKUP_EXPORT)
        } catch (e: Exception) {
            toast("${L.t("تعذّر إنشاء النسخة الاحتياطية")}: ${e.message}")
        }
    }

    private fun confirmImportBackup() {
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(L.t("استيراد نسخة احتياطية"))
            .setMessage(L.t("سيتم استبدال كل بياناتك الحالية بالنسخة المستوردة. متابعة؟"))
            .setPositiveButton(L.t("متابعة")) { _, _ -> launchImportPicker() }
            .setNegativeButton(L.t("إلغاء"), null)
            .show()
    }

    /** Opens the system file picker to choose a backup JSON file to restore — shared by the
     *  Settings "استيراد نسخة احتياطية" button (behind a confirmation, since it replaces
     *  existing data) and the first-run "لديك نسخة محفوظة؟" link (no confirmation needed,
     *  since a fresh install has nothing to lose). Requests a persistable permission so this
     *  same file can become the ongoing autosave target — see [AutoBackup.setTarget]. */
    private fun launchImportPicker() {
        try {
            // Only READ + PERSISTABLE are requested here — not WRITE. Some document
            // providers (a file picked from certain cloud-synced or read-only sources)
            // reject a write-permission request outright and fail the whole pick, even
            // though all we need to *import* is read access. Whether this file can also
            // become the silent autosave target (which does need write) is decided after
            // the fact in AutoBackup.setTarget, with its own fallback if write isn't
            // actually grantable.
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT)
            intent.addCategory(Intent.CATEGORY_OPENABLE)
            intent.type = "*/*"
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQ_BACKUP_IMPORT)
        } catch (e: Exception) {
            toast("${L.t("تعذّر إنشاء النسخة الاحتياطية")}: ${e.message}")
        }
    }

    private fun writeBackupTo(uri: Uri) {
        try {
            val json = Backup.export(this)
            contentResolver.openOutputStream(uri)?.use { out ->
                out.write(json.toString().toByteArray(Charsets.UTF_8))
            } ?: throw java.io.IOException("openOutputStream returned null")
            AutoBackup.setTarget(this, uri)
            toast(L.t("تم إنشاء النسخة الاحتياطية"))
        } catch (e: Exception) {
            toast("${L.t("تعذّر إنشاء النسخة الاحتياطية")}: ${e.message}")
        }
    }

    private fun readBackupFrom(uri: Uri) {
        try {
            val text = contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
            if (text == null) {
                toast("${L.t("فشل استيراد الملف — تأكد أنه نسخة احتياطية صحيحة")}: openInputStream=null")
                return
            }
            val json = org.json.JSONObject(text)
            val ok = Backup.import(this, json)
            if (ok) {
                // Writing to this exact file is a separate, best-effort step: import must
                // not be reported as failed just because this file turned out read-only.
                runCatching { AutoBackup.setTarget(this, uri) }
                toast(L.t("تم استيراد البيانات بنجاح"))
                L.load(this)
                Notif.update(this)
                RemainingWidget.updateAll(this)
                if (!Profile.isSet(this)) showSetup() else showMain()
            } else {
                toast(L.t("فشل استيراد الملف — تأكد أنه نسخة احتياطية صحيحة"))
            }
        } catch (e: Exception) {
            toast("${L.t("فشل استيراد الملف — تأكد أنه نسخة احتياطية صحيحة")}: ${e.message}")
        }
    }
}
