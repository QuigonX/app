package com.example.led_app

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

class MainActivity : AppCompatActivity() {
    private data class SavedItem(val id: String, val name: String, val type: String)

    private val items = mutableListOf<SavedItem>()
    private lateinit var itemsContainer: LinearLayout
    private lateinit var itemsScroll: ScrollView
    private lateinit var emptyMessage: TextView
    private var expandedItemId: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        itemsContainer = findViewById(R.id.itemsContainer)
        itemsScroll = findViewById(R.id.itemsScroll)
        emptyMessage = findViewById(R.id.txtEmpty)
        findViewById<View>(R.id.btnAdd).setOnClickListener { showAddDialog() }
        loadItems()
        renderItems()
    }

    /** На главном экране BLE не используется: при возвращении закрываем прошлую сессию. */
    override fun onStart() {
        super.onStart()
        BleManager.disconnect()
    }

    override fun onPause() {
        // Скрываем кнопку удаления при уходе с главного экрана,
        // включая переход в другую Activity и сворачивание приложения.
        if (expandedItemId != null && ::itemsContainer.isInitialized) {
            expandedItemId = null
            renderItems()
        }
        super.onPause()
    }

    private fun showAddDialog() {
        val form = layoutInflater.inflate(R.layout.dialog_add_item, null)
        val input = form.findViewById<EditText>(R.id.inputName)
        val radioGroup = form.findViewById<RadioGroup>(R.id.radioGroupType)
        val dialog = AlertDialog.Builder(this)
            .setTitle("Новый элемент")
            .setView(form)
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Ок", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val name = input.text.toString().trim()
                if (name.isEmpty()) input.error = "Введите название"
                else {
                    val isMatrix = radioGroup.checkedRadioButtonId == R.id.radioMatrix
                    items.add(SavedItem(UUID.randomUUID().toString(), name, if (isMatrix) "matrix" else "ribbon"))
                    saveItems()
                    renderItems()
                    dialog.dismiss()
                }
            }
        }
        dialog.show()
    }

    private fun renderItems() {
        itemsContainer.removeAllViews()
        val isEmpty = items.isEmpty()
        itemsScroll.visibility = if (isEmpty) View.GONE else View.VISIBLE
        emptyMessage.visibility = if (isEmpty) View.VISIBLE else View.GONE
        if (isEmpty) return

        items.forEach { item ->
            val row = layoutInflater.inflate(R.layout.item_saved, itemsContainer, false) as FrameLayout
            val nameView = row.findViewById<TextView>(R.id.txtItemName)
            val deleteView = row.findViewById<ImageButton>(R.id.btnDelete)
            nameView.text = item.name
            // Кнопка удаления располагается поверх элемента справа, внутри его границ.
            // Когда она видима, освобождаем под неё место, чтобы не перекрывать название.
            nameView.setPadding(0, 0, dp(if (expandedItemId == item.id) 48 else 0), 0)
            nameView.setOnClickListener {
                startActivity(Intent(this, EffectsActivity::class.java).apply {
                    putExtra(EffectsActivity.EXTRA_NAME, item.name)
                    putExtra(EffectsActivity.EXTRA_TYPE, item.type)
                    putExtra(EffectsActivity.EXTRA_ITEM_ID, item.id)
                })
            }
            nameView.setOnLongClickListener {
                expandedItemId = if (expandedItemId == item.id) null else item.id
                renderItems()
                true
            }
            deleteView.visibility = if (expandedItemId == item.id) View.VISIBLE else View.GONE
            deleteView.setOnClickListener {
                BleManager.removeDeviceForItem(this, item.id)
                items.removeAll { it.id == item.id }
                expandedItemId = null
                saveItems()
                renderItems()
            }
            itemsContainer.addView(row)
        }
    }

    private fun loadItems() {
        val saved = getSharedPreferences(PREFS_NAME, MODE_PRIVATE).getString(KEY_ITEMS, "[]") ?: "[]"
        try {
            val array = JSONArray(saved)
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                items.add(SavedItem(obj.getString("id"), obj.getString("name"), obj.optString("type", "matrix")))
            }
        } catch (_: Exception) {
            items.clear()
        }
    }

    private fun saveItems() {
        val array = JSONArray()
        items.forEach { array.put(JSONObject().put("id", it.id).put("name", it.name).put("type", it.type)) }
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit().putString(KEY_ITEMS, array.toString()).apply()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val PREFS_NAME = "saved_main_items"
        private const val KEY_ITEMS = "items"
    }
}
