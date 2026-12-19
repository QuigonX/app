package com.example.led_app

import android.content.Context
import android.graphics.Color
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import android.widget.ArrayAdapter
import android.widget.TextView

/** Spinner adapter that colors the leading favorite marker yellow. */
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
        return colorFavoriteMarker(super.getView(position, convertView, parent), position)
    }

    override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View {
        return colorFavoriteMarker(super.getDropDownView(position, convertView, parent), position)
    }

    private fun colorFavoriteMarker(view: View, position: Int): View {
        val textView = view.findViewById<TextView>(android.R.id.text1) ?: (view as? TextView)
        val value = getItem(position).orEmpty()
        textView?.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, null, null)
        if (value.startsWith("Добавить")) {
            textView?.apply {
                text = "Добавить"
                val addIcon = ContextCompat.getDrawable(context, R.drawable.ic_add_24)?.mutate()
                addIcon?.setTint(Color.parseColor("#55E5F4"))
                setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, addIcon, null)
                compoundDrawablePadding = (8 * resources.displayMetrics.density).toInt()
            }
        } else if (value.startsWith("* ")) {
            textView?.text = SpannableString(value).apply {
                setSpan(ForegroundColorSpan(Color.YELLOW), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        } else {
            textView?.text = value
        }
        return view
    }
}
