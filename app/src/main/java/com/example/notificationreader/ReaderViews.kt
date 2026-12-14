package com.example.notificationreader

import android.app.Activity
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.view.Gravity
import android.view.View
import android.widget.*

internal class ReaderViews(private val host: Activity) {
    private val night = host.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
        Configuration.UI_MODE_NIGHT_YES
    val isLarge = host.resources.configuration.fontScale > 1.3f || host.resources.configuration.screenWidthDp < 350
    val ink = color(if (night) "#F2F7FC" else "#14283E")
    val muted = color(if (night) "#B9CBDB" else "#475E74")
    val panel = color(if (night) "#1C2A3A" else "#FFFFFF")
    val accent = color(if (night) "#8EF1D4" else "#006552")
    val soft = color(if (night) "#153F3D" else "#CBF4E9")
    val danger = color(if (night) "#FFB8B8" else "#A12335")
    val navy = color("#142D44")
    val mint = color("#8BECCE")

    fun color(hex: String) = Color.parseColor(hex)
    fun dp(value: Int) = (value * host.resources.displayMetrics.density + 0.5f).toInt()
    fun full(top: Int = 0) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(top) }
    fun share(start: Int = 0) = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(start) }

    fun layer(fill: Int, radius: Int = 18) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(radius).toFloat()
    }

    fun box(horizontal: Boolean = false, padding: Int = 0, fill: Int? = null) = LinearLayout(host).apply {
        orientation = if (horizontal) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        if (horizontal) gravity = Gravity.CENTER_VERTICAL
        val p = dp(padding)
        setPadding(p, p, p, p)
        if (fill != null) background = layer(fill)
    }

    fun label(value: String, size: Int = 17, tint: Int = ink, bold: Boolean = false) = TextView(host).apply {
        text = value
        textSize = size.toFloat()
        setTextColor(tint)
        if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setLineSpacing(0f, 1.06f)
    }

    fun heading(value: String, size: Int = 21) = label(value, size, ink, true).apply {
        if (Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
    }

    fun icon(id: Int, tint: Int, size: Int = 24) = host.getDrawable(id)!!.mutate().apply {
        setTint(tint)
        setBounds(0, 0, dp(size), dp(size))
    }

    fun touch(view: View, fill: Int, action: () -> Unit) {
        view.background = RippleDrawable(ColorStateList.valueOf(0x335C98AC), layer(fill), null)
        view.isFocusable = true
        view.setOnClickListener { action() }
    }

    fun button(
        title: String, symbol: Int = 0, fill: Int = panel, tint: Int = accent,
        description: String = title, action: () -> Unit
    ) = Button(host).apply {
        isAllCaps = false
        stateListAnimator = null
        minWidth = 0
        minimumWidth = 0
        minHeight = dp(52)
        minimumHeight = dp(52)
        text = title
        contentDescription = description
        textSize = 17f
        setTextColor(tint)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        gravity = Gravity.CENTER
        touch(this, fill, action)
        setPadding(dp(12), dp(10), dp(12), dp(10))
        if (symbol != 0) {
            compoundDrawablePadding = dp(7)
            setCompoundDrawablesRelative(icon(symbol, tint, 22), null, null, null)
        }
    }

    fun toggle(title: String, checked: Boolean, change: (Boolean) -> Unit) = Switch(host).apply {
        text = title
        textSize = 18f
        setTextColor(ink)
        switchPadding = dp(14)
        minimumHeight = dp(62)
        background = layer(panel)
        setPadding(dp(16), dp(12), dp(16), dp(12))
        isChecked = checked
        setOnCheckedChangeListener { _, value -> change(value) }
    }

    fun navigation(title: String, symbol: Int, selected: Boolean, action: () -> Unit) =
        button(title, fill = if (selected) soft else panel, tint = if (selected) accent else muted, action = action).apply {
            isSelected = selected
            textSize = 14f
            minHeight = dp(64)
            setPadding(dp(2), dp(7), dp(2), dp(7))
            compoundDrawablePadding = dp(3)
            setCompoundDrawables(null, icon(symbol, currentTextColor), null, null)
        }

    fun wave(active: Boolean) = object : View(host) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeCap = Paint.Cap.ROUND
            color = if (active) mint else Color.LTGRAY
        }
        private val levels = floatArrayOf(.12f,.31f,.59f,.24f,.46f,.92f,.65f,.35f,.2f,.47f,.74f,.38f,.19f,.09f)
        override fun onDraw(canvas: Canvas) {
            val step = width.toFloat() / levels.size
            paint.strokeWidth = step * .55f
            levels.forEachIndexed { index, level ->
                val x = step * (index + .5f)
                val half = if (active) height * level * .45f else 1f
                canvas.drawLine(x, height / 2f - half, x, height / 2f + half, paint)
            }
        }
    }
}
