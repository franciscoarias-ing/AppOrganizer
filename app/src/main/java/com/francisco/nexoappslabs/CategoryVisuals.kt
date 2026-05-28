package com.francisco.nexoappslabs

import android.content.Context
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView

object CategoryVisuals {
    fun renderInto(context: Context, grid: GridLayout, categoryName: String, sizeDp: Int) {
        val icon = CategoryIconResolver.resolve(categoryName)
        grid.removeAllViews()
        grid.columnCount = 1
        grid.rowCount = 1
        grid.addView(FrameLayout(context).apply {
            background = AppUiUtils.roundedDrawable(
                context = context,
                color = UiConstants.ACCENT_SOFT,
                radiusDp = 16,
                strokeColor = UiConstants.BORDER,
                strokeWidthDp = 1
            )
            layoutParams = GridLayout.LayoutParams().apply {
                width = AppUiUtils.dp(context, sizeDp)
                height = AppUiUtils.dp(context, sizeDp)
            }
            addView(ImageView(context).apply {
                setImageResource(icon.iconRes)
                setColorFilter(icon.tint)
                layoutParams = FrameLayout.LayoutParams(
                    AppUiUtils.dp(context, (sizeDp * 0.56f).toInt()),
                    AppUiUtils.dp(context, (sizeDp * 0.56f).toInt()),
                    Gravity.CENTER
                )
            })
        })
    }
}
