package com.example.led_app

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.style.ImageSpan
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.TextView
import androidx.core.content.ContextCompat

/** Dropdown adapter with crisp vector markers for favorites and the add action. */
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
        return decorate(super.getView(position, convertView, parent), position)
    }

    override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View {
        return decorate(super.getDropDownView(position, convertView, parent), position)
    }

    private fun decorate(view: View, position: Int): View {
        val textView = view.findViewById<TextView>(android.R.id.text1) ?: (view as? TextView)
        val value = getItem(position).orEmpty()
        val styled = SpannableStringBuilder()

        when {
            value.startsWith("* ") -> {
                styled.appendIcon(R.drawable.ic_star_24, Color.parseColor("#FFD76A"), 17)
                styled.append("  ").append(value.removePrefix("* "))
            }
            value == "Добавить +" -> {
                styled.append("Добавить ")
                styled.appendIcon(R.drawable.ic_add_24, Color.parseColor("#55E7CE"), 18)
            }
            else -> styled.append(value)
        }

        textView?.text = styled
        return view
    }

    private fun SpannableStringBuilder.appendIcon(resourceId: Int, tint: Int, sizeDp: Int) {
        val drawable: Drawable = ContextCompat.getDrawable(context, resourceId)?.mutate() ?: return
        drawable.setTint(tint)
        val size = (sizeDp * context.resources.displayMetrics.density).toInt()
        drawable.setBounds(0, 0, size, size)
        val start = length
        append('\uFFFC')
        setSpan(
            ImageSpan(drawable, ImageSpan.ALIGN_BASELINE),
            start,
            length,
            Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
        )
    }
}
