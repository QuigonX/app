package com.example.led_app

import android.content.Context
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.DrawableCompat

/** Spinner adapter with an icon for favorites and a dedicated add action marker. */
class FavoriteSlotAdapter(context: Context) : ArrayAdapter<String>(
    context,
    R.layout.spinner_saved_slot_item,
    android.R.id.text1,
    mutableListOf<String>()
) {
    init {
        setDropDownViewResource(R.layout.spinner_saved_slot_dropdown_item)
    }

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        return styleSlotView(super.getView(position, convertView, parent), position)
    }

    override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View {
        return styleSlotView(super.getDropDownView(position, convertView, parent), position)
    }

    private fun styleSlotView(view: View, position: Int): View {
        val textView = view.findViewById<TextView>(android.R.id.text1) ?: (view as? TextView) ?: return view
        val value = getItem(position).orEmpty()

        val marker: Drawable?
        val label: String
        when {
            value.startsWith("* ") -> {
                marker = tintedDrawable(R.drawable.ic_star_sparkle_24, R.color.favorite_yellow)
                label = value.removePrefix("* ")
            }
            value == "Добавить +" -> {
                marker = tintedDrawable(R.drawable.ic_add_24, R.color.mono_white)
                label = "Добавить"
            }
            else -> {
                marker = null
                label = value
            }
        }

        textView.text = label
        textView.setTextColor(ContextCompat.getColor(context, R.color.mono_white))
        textView.setCompoundDrawablesRelativeWithIntrinsicBounds(marker, null, null, null)
        textView.compoundDrawablePadding = if (marker == null) 0 else dp(9)
        return view
    }

    private fun tintedDrawable(resource: Int, color: Int): Drawable? {
        val drawable = ContextCompat.getDrawable(context, resource)?.mutate() ?: return null
        DrawableCompat.setTint(drawable, ContextCompat.getColor(context, color))
        return drawable
    }

    private fun dp(value: Int): Int = (value * context.resources.displayMetrics.density).toInt()
}
