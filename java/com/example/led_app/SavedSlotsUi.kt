package com.example.led_app

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.AdapterView
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner

object SavedSlotsUi {
    private const val MAX_SAVE_SLOTS = 15

    fun install(activity: Activity, rootId: Int, effectMode: Int, beforeSave: (() -> Unit)? = null) {
        val root = activity.findViewById<View>(rootId) ?: return
        val parent: LinearLayout
        if (root is LinearLayout) {
            parent = root
        } else if (root is FrameLayout) {
            val wrapper = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = FrameLayout.LayoutParams(-1, -1)
                setPadding(dp(activity, 16), dp(activity, 16), dp(activity, 16), dp(activity, 16))
            }
            root.removeAllViews()
            root.addView(wrapper)
            parent = wrapper
        } else return

        val slotRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(-1, dp(activity, 56)).apply { bottomMargin = dp(activity, 8) }
            setPadding(dp(activity, 6), dp(activity, 4), dp(activity, 6), dp(activity, 4))
            setBackgroundResource(R.drawable.bg_item)
        }
        val spinner = Spinner(activity).apply {
            layoutParams = LinearLayout.LayoutParams(0, -1, 1f)
            setBackgroundResource(R.drawable.bg_spinner)
            setPopupBackgroundResource(R.drawable.bg_spinner_popup)
        }
        val favoriteButton = activity.findViewById<ImageButton>(R.id.btnFavorite)
        favoriteButton?.imageTintList = ColorStateList.valueOf(0xFF858585.toInt())
        val delete = ImageButton(activity).apply {
            layoutParams = LinearLayout.LayoutParams(dp(activity, 48), dp(activity, 48))
            setImageResource(R.drawable.ic_delete_24)
            contentDescription = "Удалить сохранение"
            setBackgroundResource(R.drawable.bg_icon_button)
            imageTintList = ColorStateList.valueOf(Color.WHITE)
            setPadding(dp(activity, 12), dp(activity, 12), dp(activity, 12), dp(activity, 12))
        }
        slotRow.addView(spinner)
        slotRow.addView(delete)

        val adapter = FavoriteSlotAdapter(activity)
        spinner.adapter = adapter

        var savedCount = 0
        var favoriteMask = 0
        var selectedSlot = -1
        var addingNewSlot = true
        var pendingDeleteIndex: Int? = null
        var pendingSaveSlot: Int? = null
        var updating = false
        var refreshGeneration = 0
        var initialSlotsReceived = false

        fun updateFavoriteButton() {
            val validSlot = !addingNewSlot && selectedSlot in 0 until savedCount
            val isFavorite = validSlot && (favoriteMask and (1 shl selectedSlot)) != 0
            favoriteButton?.apply {
                isEnabled = validSlot
                imageTintList = ColorStateList.valueOf(if (isFavorite) Color.WHITE else 0xFF858585.toInt())
            }
        }

        fun refreshSpinner() {
            val generation = ++refreshGeneration
            updating = true
            adapter.clear()
            repeat(savedCount) {
                val slot = it + 1
                val prefix = if ((favoriteMask and (1 shl it)) != 0) "* " else ""
                adapter.add("$prefix Сохранение $slot")
            }
            adapter.add("Добавить +")
            adapter.notifyDataSetChanged()
            val selection = if (addingNewSlot) savedCount else selectedSlot.coerceIn(0, (savedCount - 1).coerceAtLeast(0))
            spinner.setSelection(selection, false)
            updateFavoriteButton()
            // Spinner dispatches onItemSelected asynchronously after the next layout pass.
            spinner.post { if (generation == refreshGeneration) updating = false }
        }

        val slotListener: (Int, Int, Int, Int) -> Unit = slotListener@{ receivedEffect, count, currentSlot, receivedFavoriteMask ->
            if (receivedEffect != effectMode) return@slotListener
            val oldCount = savedCount
            savedCount = count.coerceIn(0, MAX_SAVE_SLOTS)
            val validMask = if (savedCount == 0) 0 else (1 shl savedCount) - 1
            favoriteMask = receivedFavoriteMask and validMask
            val firstResponse = !initialSlotsReceived
            initialSlotsReceived = true

            val saveSlot = pendingSaveSlot
            if (saveSlot != null && savedCount >= saveSlot) {
                selectedSlot = saveSlot - 1
                addingNewSlot = false
                pendingSaveSlot = null
            }

            val deletedIndex = pendingDeleteIndex
            val deletionSucceeded = deletedIndex != null && savedCount < oldCount
            if (deletionSucceeded) {
                selectedSlot = if (savedCount == 0) -1 else deletedIndex!!.coerceAtMost(savedCount - 1)
                addingNewSlot = savedCount == 0
            }
            if (deletedIndex != null) pendingDeleteIndex = null

            if (firstResponse) {
                if (savedCount > 0) {
                    selectedSlot = (currentSlot.coerceIn(1, savedCount)) - 1
                    addingNewSlot = false
                } else {
                    selectedSlot = -1
                    addingNewSlot = true
                }
            } else if (deletionSucceeded) {
                if (savedCount > 0) {
                    selectedSlot = currentSlot.coerceIn(1, savedCount) - 1
                    addingNewSlot = false
                } else {
                    selectedSlot = -1
                    addingNewSlot = true
                }
            } else if (!addingNewSlot && selectedSlot >= savedCount) {
                selectedSlot = savedCount - 1
                if (selectedSlot < 0) addingNewSlot = true
            }

            refreshSpinner()

            if (savedCount > 0 && !addingNewSlot) {
                activity.getSharedPreferences("effect_slot_selection", Activity.MODE_PRIVATE)
                    .edit().putInt("slot_$effectMode", selectedSlot + 1).apply()
            }
        }
        BleManager.setSavedSlotsListener(slotListener)
        if (activity is LifecycleOwner) {
            activity.lifecycle.addObserver(object : DefaultLifecycleObserver {
                override fun onDestroy(owner: LifecycleOwner) {
                    BleManager.clearSavedSlotsListener(slotListener)
                }
            })
        }

        favoriteButton?.setOnClickListener {
            if (addingNewSlot || selectedSlot !in 0 until savedCount) return@setOnClickListener
            val bit = 1 shl selectedSlot
            val favorite = if ((favoriteMask and bit) != 0) 0 else 1
            if (BleManager.sendCommand(activity, "favorite:$favorite;")) {
                favoriteMask = if (favorite == 1) favoriteMask or bit else favoriteMask and bit.inv()
                refreshSpinner()
            } else {
                Toast.makeText(activity, "Проверьте подключение", Toast.LENGTH_SHORT).show()
            }
        }

        delete.setOnClickListener {
            if (addingNewSlot || selectedSlot !in 0 until savedCount) {
                Toast.makeText(activity, "Сначала выберите сохранение", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val index = selectedSlot
            AlertDialog.Builder(activity)
                .setMessage("Удалить сохранение «Сохранение ${index + 1}»?")
                .setPositiveButton("Удалить") { _, _ ->
                    pendingDeleteIndex = index
                    if (!BleManager.sendCommand(activity, "delSave:${index + 1};")) {
                        pendingDeleteIndex = null
                        Toast.makeText(activity, "Проверьте подключение", Toast.LENGTH_SHORT).show()
                    }
                }
                .setNegativeButton("Отмена", null)
                .show()
        }

        val save = Button(activity).apply {
            text = "Сохранить"
            layoutParams = LinearLayout.LayoutParams(-1, dp(activity, 50)).apply { topMargin = dp(activity, 8) }
            setBackgroundResource(R.drawable.bg_button_primary)
            setTextColor(Color.BLACK)
            textSize = 15f
            isAllCaps = false
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
            elevation = dp(activity, 2).toFloat()
            setOnClickListener {
                if (effectMode !in setOf(2, 3, 4, 5, 6, 7, 8, 9)) {
                    Toast.makeText(activity, "Для этого эффекта сохранение пока не реализовано", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                val slot = if (addingNewSlot) savedCount + 1 else selectedSlot + 1
                if (slot !in 1..MAX_SAVE_SLOTS) {
                    Toast.makeText(activity, "Достигнут максимум сохранений", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                // Для шума сначала отправляем актуальную палитру, затем команду сохранения.
                beforeSave?.invoke()
                if (BleManager.sendCommand(activity, "save:$slot;")) {
                    pendingSaveSlot = slot
                } else Toast.makeText(activity, "Проверьте подключение", Toast.LENGTH_SHORT).show()
            }
        }

        val insertAt = if (parent.childCount > 0) 1 else 0
        parent.addView(slotRow, insertAt)
        parent.addView(save)
        refreshSpinner()

        spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parentView: AdapterView<*>?) = Unit
            override fun onItemSelected(parentView: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (updating) return
                if (position == savedCount) {
                    addingNewSlot = true
                    selectedSlot = -1
                    updateFavoriteButton()
                } else if (position in 0 until savedCount) {
                    addingNewSlot = false
                    selectedSlot = position
                    updateFavoriteButton()
                    activity.getSharedPreferences("effect_slot_selection", Activity.MODE_PRIVATE)
                        .edit().putInt("slot_$effectMode", position + 1).apply()
                    if (!BleManager.sendCommand(activity, "eff:$effectMode&${position + 1};")) {
                        Toast.makeText(activity, "Проверьте подключение", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }

        // При открытии экрана одной командой выбираем эффект и нужный слот.
        val initialSlot = activity.getSharedPreferences("effect_slot_selection", Activity.MODE_PRIVATE)
            .getInt("slot_$effectMode", 1).coerceIn(1, MAX_SAVE_SLOTS)
        if (!BleManager.sendCommand(activity, "eff:$effectMode&$initialSlot;")) {
            Toast.makeText(activity, "Не удалось запросить список сохранений", Toast.LENGTH_SHORT).show()
        }
    }

    private fun dp(activity: Activity, value: Int) = (value * activity.resources.displayMetrics.density + 0.5f).toInt()

    private fun selectableBackground(activity: Activity): android.graphics.drawable.Drawable? {
        val attrs = intArrayOf(android.R.attr.selectableItemBackgroundBorderless)
        val ta = activity.obtainStyledAttributes(attrs)
        val drawable = ta.getDrawable(0)
        ta.recycle()
        return drawable
    }
}
