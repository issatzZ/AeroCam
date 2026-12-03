package com.isscdev.aerocam.settings

import android.content.Context
import android.text.TextUtils
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.isscdev.aerocam.ui.GlassDrawable
import com.isscdev.aerocam.ui.GlassLook
import com.isscdev.aerocam.ui.setLiquidPress

/**
 * Lembar pengaturan kaca. Halaman utama hanya berisi kartu kategori; isi kategori
 * baru dibuat saat dibuka, dan pilihan baru muncul saat barisnya diketuk.
 */
class SettingsPanel(context: Context, attrs: AttributeSet?) : FrameLayout(context, attrs) {

    interface Host {
        /** Dibaca ulang setiap kali menggambar agar nilai selalu sesuai kamera aktif. */
        fun categories(): List<SettingCategory>
        fun look(): GlassLook
        fun onSettingChanged(rebind: Boolean)
        fun onPanelClosed()
    }

    private val density = resources.displayMetrics.density
    private val backdrop = ImageView(context)
    private val scrim = View(context)
    private val sheet = LinearLayout(context)
    private val header = LinearLayout(context)
    private val backButton = ImageView(context)
    private val titleView = TextView(context)
    private val closeButton = ImageView(context)
    private val scroll = CappedScrollView(context)
    private val content = LinearLayout(context)

    private var host: Host? = null
    private var openCategory: String? = null
    private var expandedRow: String? = null
    private var bottomInset = 0

    val isOpen: Boolean get() = visibility == View.VISIBLE

    init {
        visibility = View.GONE
        isClickable = true

        backdrop.scaleType = ImageView.ScaleType.CENTER_CROP
        backdrop.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        addView(backdrop, LayoutParams(MATCH, MATCH))
        scrim.setOnClickListener { close() }
        scrim.contentDescription = "Tutup pengaturan"
        addView(scrim, LayoutParams(MATCH, MATCH))

        sheet.orientation = LinearLayout.VERTICAL
        sheet.isClickable = true
        sheet.setPadding(dp(16), dp(10), dp(16), dp(16))

        header.setGravity(Gravity.CENTER_VERTICAL)
        titleView.setTextColor(WHITE)
        titleView.textSize = 19f
        titleView.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        titleView.setPadding(dp(12), 0, dp(12), 0)
        header.addView(backButton, LinearLayout.LayoutParams(dp(40), dp(40)))
        header.addView(titleView, LinearLayout.LayoutParams(0, WRAP, 1f))
        header.addView(closeButton, LinearLayout.LayoutParams(dp(40), dp(40)))
        sheet.addView(header, LinearLayout.LayoutParams(MATCH, dp(52)))

        content.orientation = LinearLayout.VERTICAL
        scroll.isVerticalScrollBarEnabled = false
        scroll.overScrollMode = View.OVER_SCROLL_NEVER
        scroll.addView(content, LayoutParams(MATCH, WRAP))
        sheet.addView(scroll, LinearLayout.LayoutParams(MATCH, WRAP))

        addView(sheet, LayoutParams(MATCH, WRAP, Gravity.BOTTOM))
    }

    fun setIcons(back: Int, close: Int) {
        styleRoundButton(backButton, back, "Kembali") { back() }
        styleRoundButton(closeButton, close, "Tutup") { close() }
    }

    private fun styleRoundButton(button: ImageView, icon: Int, label: String, action: () -> Unit) {
        button.setImageResource(icon)
        button.scaleType = ImageView.ScaleType.CENTER
        button.contentDescription = label
        button.setOnClickListener { action() }
    }

    /** Jarak aman dari navigation bar. */
    fun setBottomInset(value: Int) {
        bottomInset = value
        val params = sheet.layoutParams as LayoutParams
        params.setMargins(dp(10), 0, dp(10), value + dp(10))
        sheet.layoutParams = params
    }

    fun open(newHost: Host, frosted: Bitmap?) {
        host = newHost
        openCategory = null
        expandedRow = null
        backdrop.setImageBitmap(frosted)
        setBottomInset(bottomInset)
        visibility = View.VISIBLE
        render()
        if (newHost.look().animate) {
            alpha = 0f
            animate().alpha(1f).setDuration(180).start()
            sheet.translationY = dp(90).toFloat()
            sheet.animate().translationY(0f).setInterpolator(DecelerateInterpolator(2f)).setDuration(320).start()
        } else {
            alpha = 1f
            sheet.translationY = 0f
        }
    }

    /** Menggambar ulang bila kondisi kamera berubah saat panel terbuka. */
    fun refresh() {
        if (isOpen) render()
    }

    fun close() {
        if (!isOpen) return
        animate().cancel()
        sheet.animate().cancel()
        visibility = View.GONE
        backdrop.setImageDrawable(null)
        content.removeAllViews()
        val closing = host
        host = null
        closing?.onPanelClosed()
    }

    /** Dari halaman kategori kembali ke halaman utama; dari halaman utama menutup panel. */
    fun back() {
        if (openCategory == null) {
            close()
            return
        }
        openCategory = null
        expandedRow = null
        render()
        slideContent(-1)
    }

    private fun slideContent(direction: Int) {
        if (host?.look()?.animate != true) return
        content.alpha = 0f
        content.translationX = dp(36).toFloat() * direction
        content.animate().alpha(1f).translationX(0f)
            .setInterpolator(DecelerateInterpolator(2f)).setDuration(240).start()
    }

    private fun render() {
        val current = host ?: return
        val look = current.look()
        val categories = current.categories()
        val category = categories.firstOrNull { it.id == openCategory }

        scrim.setBackgroundColor(if (look.frostedBackdrop) 0x59050709 else 0xB3050709.toInt())
        sheet.background = glass(32f, look, GlassDrawable.Kind.PANEL)
        listOf(backButton, closeButton).forEach {
            it.background = glass(20f, look, GlassDrawable.Kind.CHIP)
            it.setLiquidPress(look.animate)
        }
        backButton.visibility = if (category == null) View.GONE else View.VISIBLE
        titleView.text = category?.title ?: "Pengaturan"

        val scrollY = scroll.scrollY
        content.removeAllViews()
        if (category == null) renderHome(categories, look) else renderCategory(category, look)
        val target = if (category == null) 0 else scrollY
        scroll.post { scroll.scrollTo(0, target) }
    }

    private fun renderHome(categories: List<SettingCategory>, look: GlassLook) {
        categories.chunked(2).forEach { pair ->
            val row = LinearLayout(context)
            pair.forEach { category ->
                // Kartu terakhir yang sendirian otomatis selebar dua kolom.
                val view = tile(category, look)
                view.minimumHeight = dp(if (pair.size == 1) 84 else 108)
                row.addView(view, LinearLayout.LayoutParams(0, WRAP, 1f).apply {
                    setMargins(dp(4), dp(4), dp(4), dp(4))
                })
            }
            content.addView(row, LinearLayout.LayoutParams(MATCH, WRAP))
        }
    }

    private fun tile(category: SettingCategory, look: GlassLook): View {
        val tile = LinearLayout(context)
        tile.orientation = LinearLayout.VERTICAL
        tile.setGravity(Gravity.CENTER_VERTICAL)
        tile.setPadding(dp(16), dp(10), dp(16), dp(10))
        tile.background = glass(24f, look, GlassDrawable.Kind.CHIP)
        tile.isClickable = true
        tile.isFocusable = true
        tile.contentDescription = "${category.title}. ${category.summary}"

        val icon = ImageView(context)
        icon.setImageResource(category.icon)
        tile.addView(icon, LinearLayout.LayoutParams(dp(24), dp(24)))
        tile.addView(text(category.title, 15f, WHITE).apply { setPadding(0, dp(8), 0, 0) })
        tile.addView(text(category.summary, 12f, SILVER).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        tile.setOnClickListener {
            openCategory = category.id
            expandedRow = null
            render()
            slideContent(1)
        }
        tile.setLiquidPress(look.animate)
        return tile
    }

    private fun renderCategory(category: SettingCategory, look: GlassLook) {
        category.rows.forEach { row ->
            val view = when (row) {
                is SettingRow.Choice -> choiceView(row, look)
                is SettingRow.Toggle -> toggleView(row, look)
                is SettingRow.Text -> textView(row, look)
                is SettingRow.Info -> rowShell(row.title, look, false).also {
                    (it.getChildAt(0) as LinearLayout).addView(text(row.value, 13f, SILVER).apply {
                        gravity = Gravity.END
                        maxWidth = dp(190)
                    })
                }
                is SettingRow.Action -> rowShell(row.title, look, true).also {
                    it.setOnClickListener { row.run() }
                }
            }
            content.addView(view, LinearLayout.LayoutParams(MATCH, WRAP).apply {
                setMargins(dp(4), dp(4), dp(4), dp(4))
            })
        }
    }

    /** Wadah satu baris: anak pertama adalah baris judul, sisanya isi yang diperluas. */
    private fun rowShell(title: String, look: GlassLook, clickable: Boolean): LinearLayout {
        val shell = LinearLayout(context)
        shell.orientation = LinearLayout.VERTICAL
        shell.background = glass(22f, look, GlassDrawable.Kind.CHIP)
        shell.setPadding(dp(16), dp(4), dp(14), dp(4))
        val line = LinearLayout(context)
        line.setGravity(Gravity.CENTER_VERTICAL)
        line.minimumHeight = dp(48)
        line.addView(text(title, 14f, WHITE), LinearLayout.LayoutParams(0, WRAP, 1f))
        shell.addView(line, LinearLayout.LayoutParams(MATCH, WRAP))
        shell.isClickable = clickable
        shell.isFocusable = clickable
        return shell
    }

    private fun choiceView(row: SettingRow.Choice, look: GlassLook): View {
        val shell = rowShell(row.title, look, true)
        val line = shell.getChildAt(0) as LinearLayout
        val value = row.options.getOrNull(row.selected) ?: "Otomatis"
        line.addView(text(value, 13f, ACCENT).apply {
            gravity = Gravity.END
            maxWidth = dp(170)
        })
        val open = expandedRow == row.title
        shell.setOnClickListener {
            expandedRow = if (open) null else row.title
            render()
        }
        if (open) {
            row.options.forEachIndexed { index, label ->
                val option = text(label, 14f, WHITE)
                option.gravity = Gravity.CENTER_VERTICAL
                option.setPadding(dp(14), 0, dp(14), 0)
                option.minHeight = dp(44)
                option.background = glass(18f, look, GlassDrawable.Kind.BUBBLE)
                option.isSelected = index == row.selected
                option.setOnClickListener {
                    row.apply(index)
                    expandedRow = null
                    changed(row.rebind)
                }
                shell.addView(option, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(2) })
            }
        }
        return shell
    }

    private fun textView(row: SettingRow.Text, look: GlassLook): View {
        val shell = rowShell(row.title, look, true)
        val line = shell.getChildAt(0) as LinearLayout
        line.addView(text(row.value.ifEmpty { row.automatic }, 13f, ACCENT).apply {
            gravity = Gravity.END
            maxWidth = dp(170)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        shell.setOnClickListener {
            val input = android.widget.EditText(context).apply {
                setText(row.value)
                hint = row.automatic
                setSingleLine(true)
                filters = arrayOf(android.text.InputFilter.LengthFilter(row.maxLength))
                setSelection(text.length)
            }
            val holder = FrameLayout(context).apply {
                setPadding(dp(20), dp(8), dp(20), 0)
                addView(input, FrameLayout.LayoutParams(MATCH, WRAP))
            }
            android.app.AlertDialog.Builder(context, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(row.title)
                .setView(holder)
                .setPositiveButton("Simpan") { _, _ ->
                    row.save(input.text.toString().trim())
                    changed(false)
                }
                .setNeutralButton("Otomatis") { _, _ ->
                    row.save("")
                    changed(false)
                }
                .setNegativeButton("Batal", null)
                .show()
        }
        return shell
    }

    private fun toggleView(row: SettingRow.Toggle, look: GlassLook): View {
        val shell = rowShell(row.title, look, true)
        val line = shell.getChildAt(0) as LinearLayout
        line.addView(GlassSwitch(context, row.on), LinearLayout.LayoutParams(dp(48), dp(28)))
        shell.contentDescription = "${row.title}: ${if (row.on) "aktif" else "mati"}"
        shell.setOnClickListener {
            row.flip()
            changed(row.rebind)
        }
        return shell
    }

    private fun changed(rebind: Boolean) {
        val current = host ?: return
        current.onSettingChanged(rebind)
        render()
    }

    private fun glass(radius: Float, look: GlassLook, kind: GlassDrawable.Kind) =
        GlassDrawable(density, radius, look, kind)

    private fun text(value: String, size: Float, color: Int) = TextView(context).apply {
        text = value
        textSize = size
        setTextColor(color)
    }

    private fun dp(value: Int) = (value * density).toInt()

    /** Tinggi lembar mengikuti isi, tetapi tidak melebihi sebagian besar layar. */
    private class CappedScrollView(context: Context) : ScrollView(context) {
        override fun onMeasure(widthSpec: Int, heightSpec: Int) {
            var maximum = (resources.displayMetrics.heightPixels * 0.66f).toInt()
            if (MeasureSpec.getMode(heightSpec) != MeasureSpec.UNSPECIFIED) {
                maximum = minOf(maximum, MeasureSpec.getSize(heightSpec))
            }
            super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(maximum, MeasureSpec.AT_MOST))
        }
    }

    private class GlassSwitch(context: Context, private val on: Boolean) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val track = RectF()

        override fun onDraw(canvas: Canvas) {
            val d = resources.displayMetrics.density
            track.set(0f, 0f, width.toFloat(), height.toFloat())
            val r = height / 2f
            paint.color = if (on) 0xCC5FA8E8.toInt() else 0x33FFFFFF
            canvas.drawRoundRect(track, r, r, paint)
            paint.color = 0xFFF4F6F8.toInt()
            val x = if (on) width - r else r
            canvas.drawCircle(x, r, r - 3 * d, paint)
        }
    }

    private companion object {
        const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
        const val WHITE = 0xFFF4F6F8.toInt()
        const val SILVER = 0xFFAEB8C4.toInt()
        const val ACCENT = 0xFF9CCBF7.toInt()
    }
}
