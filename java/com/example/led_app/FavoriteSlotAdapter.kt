package com.example.led_app

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Monochrome spinner rows. Adapter values remain unchanged so all existing
 * selection positions and listeners continue to work.
 */
class FavoriteSlotAdapter(context: Context) : ArrayAdapter<String>(
    context,
    android.R.layout.simple_spinner_item,
    mutableListOf<String>()
) {
    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        return createRow(position, dropdown = false)
    }

    override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View {
        return createRow(position, dropdown = true)
    }

    private fun createRow(position: Int, dropdown: Boolean): View {
        val rawValue = getItem(position).orEmpty()
        val isFavorite = rawValue.startsWith("* ")
        val isAddAction = rawValue.trim() == "Добавить +"
        val label = when {
            isFavorite -> rawValue.removePrefix("* ").trim()
            isAddAction -> "Добавить"
            else -> rawValue
        }

        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(48)
            setPadding(dp(12), 0, dp(12), 0)
            if (dropdown) setBackgroundColor(0xFF181818.toInt())
        }

        if (isFavorite) {
            row.addView(createIcon(R.drawable.ic_star_24), LinearLayout.LayoutParams(dp(18), dp(18)).apply {
                marginEnd = dp(10)
            })
        }

        val text = TextView(context).apply {
            this.text = label
            setTextColor(Color.WHITE)
            textSize = 15f
            gravity = Gravity.CENTER_VERTICAL
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        row.addView(text, LinearLayout.LayoutParams(0, dp(48), 1f))

        if (isAddAction) {
            row.addView(createIcon(R.drawable.ic_add_24), LinearLayout.LayoutParams(dp(20), dp(20)).apply {
                marginStart = dp(10)
            })
        }
        return row
    }

    private fun createIcon(resourceId: Int): ImageView {
        return ImageView(context).apply {
            setImageResource(resourceId)
            imageTintList = ColorStateList.valueOf(Color.WHITE)
            contentDescription = null
            scaleType = ImageView.ScaleType.CENTER_INSIDE
        }
    }

    private fun dp(value: Int): Int =
        (value * context.resources.displayMetrics.density + 0.5f).toInt()
}
