package com.gurkhafury.app.call

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout

/** Small helpers for the views drawn over other apps (call bubble, incoming-call card). */
internal object Overlay {
  fun dp(c: Context, v: Int) = (v * c.resources.displayMetrics.density).toInt()

  fun circle(color: Int, strokeColor: Int? = null, strokePx: Int = 0) = GradientDrawable().apply {
    shape = GradientDrawable.OVAL; setColor(color); if (strokeColor != null) setStroke(strokePx, strokeColor)
  }

  fun card(c: Context, color: Int = 0xF2141A2C.toInt(), radiusDp: Int = 30) = GradientDrawable().apply {
    setColor(color); cornerRadius = dp(c, radiusDp).toFloat(); setStroke(dp(c, 1), 0x33FFFFFF)
  }

  /** A round icon button. [bg] is its fill, [tint] the icon colour. */
  fun iconButton(c: Context, icon: Int, bg: Int, tint: Int = Color.WHITE, sizeDp: Int = 46, onClick: () -> Unit): ImageView = ImageView(c).apply {
    setImageResource(icon); setColorFilter(tint); background = circle(bg)
    val p = dp(c, sizeDp / 4 + 2); setPadding(p, p, p, p)
    layoutParams = LinearLayout.LayoutParams(dp(c, sizeDp), dp(c, sizeDp)).apply { marginStart = dp(c, 6); marginEnd = dp(c, 6); gravity = Gravity.CENTER_VERTICAL }
    setOnClickListener { onClick() }
  }

  fun hide(v: View?) { v?.visibility = View.GONE }
}
