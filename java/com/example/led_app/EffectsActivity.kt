package com.example.led_app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.graphics.Color
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextPaint
import android.text.method.LinkMovementMethod
import android.text.style.ClickableSpan
import android.text.style.ReplacementSpan
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.NumberPicker
import android.widget.RadioButton
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.app.ActivityCompat
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import kotlin.math.roundToInt
import com.example.led_app.effects.Effect2Activity
import com.example.led_app.effects.Effect3Activity
import com.example.led_app.effects.Effect4Activity
import com.example.led_app.effects.Effect5Activity
import com.example.led_app.effects.Effect6Activity
import com.example.led_app.effects.Effect7Activity
import com.example.led_app.effects.Effect8Activity
import com.example.led_app.effects.Effect9Activity

private class RoundedSlotHighlight(
    private val backgroundColor: Int,
    private val textColor: Int,
    private val borderColor: Int,
    private val borderWidth: Float,
    private val horizontalPadding: Float,
    private val verticalPadding: Float,
    private val cornerRadius: Float
) : ReplacementSpan() {
    override fun getSize(
        paint: Paint,
        text: CharSequence,
        start: Int,
        end: Int,
        fm: Paint.FontMetricsInt?
    ): Int {
        val padding = verticalPadding.toInt()
        fm?.let {
            val metrics = paint.fontMetricsInt
            it.top = metrics.top - padding
            it.ascent = metrics.ascent - padding
            it.descent = metrics.descent + padding
            it.bottom = metrics.bottom + padding
        }
        return (paint.measureText(text, start, end) + horizontalPadding * 2f).toInt()
    }

    override fun draw(
        canvas: Canvas,
        text: CharSequence,
        start: Int,
        end: Int,
        x: Float,
        top: Int,
        y: Int,
        bottom: Int,
        paint: Paint
    ) {
        val oldColor = paint.color
        val oldStyle = paint.style
        val oldStrokeWidth = paint.strokeWidth
        val textWidth = paint.measureText(text, start, end)
        val metrics = paint.fontMetrics
        val rect = RectF(
            x,
            y + metrics.ascent - verticalPadding,
            x + textWidth + horizontalPadding * 2f,
            y + metrics.descent + verticalPadding
        )
        paint.style = Paint.Style.FILL
        paint.color = backgroundColor
        canvas.drawRoundRect(rect, cornerRadius, cornerRadius, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = borderWidth
        paint.color = borderColor
        canvas.drawRoundRect(rect, cornerRadius, cornerRadius, paint)
        paint.style = Paint.Style.FILL
        paint.color = textColor
        canvas.drawText(text, start, end, x + horizontalPadding, y, paint)
        paint.color = oldColor
        paint.style = oldStyle
        paint.strokeWidth = oldStrokeWidth
    }
}

class EffectsActivity : AppCompatActivity() {
    private val radioButtons = mutableListOf<RadioButton>()
    private val slotSpinners = mutableMapOf<Int, Spinner>()
    private val slotAdapters = mutableMapOf<Int, ArrayAdapter<String>>()
    private val slotCounts = mutableMapOf<Int, Int>()
    private val favoriteMasks = mutableMapOf<Int, Int>()
    private val selectedSlots = mutableMapOf<Int, Int>()
    private val updatingSpinners = mutableSetOf<Int>()
    private val spinnerGenerations = mutableMapOf<Int, Int>()
    private var selectedEffect = 0
    private var pendingSlotLoadEffect: Int? = null
    private var favoriteSelectionPending = false
    private var isRibbon = false
    private lateinit var connectionStatus: TextView
    private lateinit var maxBrightCheckBox: CheckBox
    private lateinit var maxBrightControls: LinearLayout
    private lateinit var maxBrightSeekBar: SeekBar
    private lateinit var maxBrightValueView: TextView
    private var applyingMaxBrightFromEsp = false
    private var currentMaxBright = 255
    private val connectionStateListener: (Boolean) -> Unit = { connected ->
        connectionStatus.text = if (connected) "Подключено" else "Нет соединения"
        connectionStatus.visibility = if (connected) View.GONE else View.VISIBLE
        if (connected) requestCurrentItemState() else stateRequestedForAddress = null
    }
    private lateinit var favoritesTableContainer: LinearLayout
    private var favoriteCurrentEffect = 0
    private var favoriteCurrentSlot = 0
    private var favoriteTimeMinutes = 0
    private var favoriteTimeSeconds = 5
    private var favoriteEffectFilterMask = 0xFF
    private var favoriteEffectFilterReceived = false
    private var favoriteTimePickerTouched = false
    private var applyingFavoriteTimeFromEsp = false
    private var favoriteTimeDialog: AlertDialog? = null
    private var stateRequestedForAddress: String? = null
    private var favoriteMinutesPicker: NumberPicker? = null
    private var favoriteSecondsPicker: NumberPicker? = null
    private var selectedColor = Color.RED
    private var colorSwatch: View? = null

    private val effectSlotsListener: (Int, Int, Int, Int) -> Unit = { effect, count, slot, favoriteMask ->
        receiveEffectSlots(effect, count, slot, favoriteMask)
    }
    private val currentEffectListener: (Int, Int, Boolean, Boolean, Int, Int) -> Unit = { effect, slot, favoritePlayback, maxBright, setMaxBright, activeEffect ->
        receiveMaxBrightness(maxBright, setMaxBright)
        restoreCurrentEffect(effect, slot, favoritePlayback, activeEffect)
    }
    private val favoriteListListener: (List<Int>) -> Unit = { masks ->
        receiveFavoriteMasks(masks)
    }
    private val favoriteTimeListener: (Int, Int) -> Unit = { minutes, seconds ->
        receiveFavoriteTime(minutes, seconds)
    }
    private val favoriteEffectFilterListener: (Int) -> Unit = { mask ->
        receiveFavoriteEffectFilter(mask)
    }
    private val colorPrefs by lazy { getSharedPreferences(COLOR_PREFS, MODE_PRIVATE) }
    private val effectNames = listOf(
        "Один цвет", "Шум", "Радуга", "Змейка", "Мерцание",
        "Мигание", "Волны", "Шаг", "Пламя", "Избранное"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_effects)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.effectsRoot)) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        connectionStatus = findViewById(R.id.txtConnectionStatus)
        favoritesTableContainer = findViewById(R.id.favoritesTableContainer)
        setupMaxBrightnessControls()
        selectedColor = colorPrefs.getInt(KEY_SELECTED_COLOR, Color.RED)
        isRibbon = intent.getStringExtra(EXTRA_TYPE) == "ribbon"

        findViewById<ImageButton>(R.id.btnPowerOff).setOnClickListener {
            if (!BleManager.sendCommand(this, "eff:0&1;")) {
                Toast.makeText(this, "Команда не отправлена. Проверьте подключение в настройках.", Toast.LENGTH_SHORT).show()
            } else {
                pendingSlotLoadEffect = 0
                favoriteSelectionPending = false
                selectedEffect = -1
                updateSelectedEffectUi()
            }
        }
        val effectsScroll = findViewById<ScrollView>(R.id.effectsScroll)
        val settingsButton = findViewById<ImageButton>(R.id.btnSettings)
        settingsButton.setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java).apply {
                putExtra(SettingsActivity.EXTRA_ITEM_ID, intent.getStringExtra(EXTRA_ITEM_ID))
            })
        }
        if (!isRibbon) {
            effectsScroll.visibility = View.GONE
            return
        }
        selectedEffect = savedInstanceState?.getInt(STATE_SELECTED_EFFECT, 0) ?: 0
        renderEffects()
    }

    override fun onStart() {
        super.onStart()
        BleManager.onActivityStarted(this)
        stateRequestedForAddress = null
        BleManager.setCurrentEffectListener(currentEffectListener)
        if (isRibbon) {
            BleManager.setSavedSlotsListener(effectSlotsListener)
            BleManager.setFavoriteListListener(favoriteListListener)
            BleManager.setFavoriteTimeListener(favoriteTimeListener)
            BleManager.setFavoriteEffectFilterListener(favoriteEffectFilterListener)
        }
        BleManager.setConnectionListener(connectionStateListener)

        // Каждый возврат Activity на передний план проверяем подключение заново.
        // connectSavedDeviceForItem не создаёт дубликат, если устройство уже подключено
        // или подключение к нему ещё выполняется.
        intent.getStringExtra(EXTRA_ITEM_ID)?.let(::connectItemDevice)
        requestCurrentItemState()
    }

    private fun connectItemDevice(itemId: String) {
        val address = BleManager.savedDeviceAddressForItem(this, itemId) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.BLUETOOTH_CONNECT), REQUEST_CONNECT_PERMISSION)
            return
        }
        if (!BleManager.connectSavedDeviceForItem(this, itemId)) {
            Toast.makeText(this, "Не удалось подключиться к устройству $address", Toast.LENGTH_LONG).show()
        }
        requestCurrentItemState()
    }

    private fun requestCurrentItemState() {
        val itemId = intent.getStringExtra(EXTRA_ITEM_ID) ?: return
        val address = BleManager.savedDeviceAddressForItem(this, itemId) ?: return
        if (!BleManager.isConnectedTo(address) || stateRequestedForAddress == address) return
        stateRequestedForAddress = address
        if (isRibbon) BleManager.sendCommand(this, "getFavoriteFilter;")
        // getCurrentEffect возвращает также состояние ограничения максимальной яркости.
        BleManager.sendCommand(this, "getCurrentEffect;")
    }

    private fun setupMaxBrightnessControls() {
        maxBrightCheckBox = findViewById(R.id.checkMaxBright)
        maxBrightControls = findViewById(R.id.maxBrightControls)
        maxBrightSeekBar = findViewById(R.id.seekMaxBright)
        maxBrightValueView = findViewById(R.id.txtMaxBrightValue)
        maxBrightSeekBar.max = 255
        maxBrightSeekBar.progress = currentMaxBright
        updateMaxBrightValue(currentMaxBright)

        maxBrightCheckBox.setOnCheckedChangeListener { _, checked ->
            if (applyingMaxBrightFromEsp) return@setOnCheckedChangeListener
            if (!BleManager.sendCommand(this, "maxBright:${if (checked) 1 else 0};")) {
                applyingMaxBrightFromEsp = true
                maxBrightCheckBox.isChecked = !checked
                applyingMaxBrightFromEsp = false
                Toast.makeText(this, "Не удалось отправить команду. Проверьте BLE-подключение.", Toast.LENGTH_SHORT).show()
                return@setOnCheckedChangeListener
            }
            maxBrightControls.visibility = if (checked) View.VISIBLE else View.GONE
        }

        maxBrightSeekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                currentMaxBright = progress.coerceIn(0, 255)
                updateMaxBrightValue(currentMaxBright)
                if (fromUser && !applyingMaxBrightFromEsp) {
                    BleManager.sendCommand(this@EffectsActivity, "setMaxBright:$currentMaxBright;")
                }
            }
            override fun onStartTrackingTouch(seekBar: SeekBar) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar) = Unit
        })

        fun changeMaxBrightPercent(delta: Int) {
            val currentPercent = (maxBrightSeekBar.progress * 100f / maxBrightSeekBar.max).roundToInt()
            val nextPercent = (currentPercent + delta).coerceIn(0, 100)
            val updated = (nextPercent * maxBrightSeekBar.max / 100f).roundToInt()
            if (updated != maxBrightSeekBar.progress) {
                maxBrightSeekBar.progress = updated
                currentMaxBright = updated
                updateMaxBrightValue(updated)
                BleManager.sendCommand(this, "setMaxBright:$updated;")
            }
        }
        findViewById<Button>(R.id.btnMaxBrightMinus).setOnClickListener { changeMaxBrightPercent(-1) }
        findViewById<Button>(R.id.btnMaxBrightPlus).setOnClickListener { changeMaxBrightPercent(1) }
    }

    private fun updateMaxBrightValue(value: Int) {
        maxBrightValueView.text = "${(value.coerceIn(0, 255) * 100f / 255f).roundToInt()}%"
    }

    private fun receiveMaxBrightness(enabled: Boolean, value: Int) {
        currentMaxBright = value.coerceIn(0, 255)
        applyingMaxBrightFromEsp = true
        maxBrightCheckBox.isChecked = enabled
        maxBrightControls.visibility = if (enabled) View.VISIBLE else View.GONE
        maxBrightSeekBar.progress = currentMaxBright
        updateMaxBrightValue(currentMaxBright)
        applyingMaxBrightFromEsp = false
    }

    @Deprecated("Deprecated in Android API; permission result is still delivered through this callback")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_CONNECT_PERMISSION && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            intent.getStringExtra(EXTRA_ITEM_ID)?.let(::connectItemDevice)
        }
    }

    override fun onStop() {
        BleManager.clearConnectionListener(connectionStateListener)
        BleManager.clearCurrentEffectListener(currentEffectListener)
        if (isRibbon) {
            BleManager.clearSavedSlotsListener(effectSlotsListener)
            BleManager.clearFavoriteListListener(favoriteListListener)
            BleManager.clearFavoriteTimeListener(favoriteTimeListener)
            BleManager.clearFavoriteEffectFilterListener(favoriteEffectFilterListener)
        }
        BleManager.onActivityStopped()
        super.onStop()
    }

    private fun renderEffects() {
        val container = findViewById<LinearLayout>(R.id.effectsContainer)
        radioButtons.clear()
        slotSpinners.clear()
        slotAdapters.clear()
        updatingSpinners.clear()
        spinnerGenerations.clear()
        container.removeAllViews()

        effectNames.forEachIndexed { index, name ->
            val mode = index + 1
            val row = LayoutInflater.from(this).inflate(R.layout.effects_item, container, false)
            val radio = row.findViewById<RadioButton>(R.id.radioEffect)
            val arrow = row.findViewById<ImageButton>(R.id.btnOpenEffect)
            val swatch = row.findViewById<View>(R.id.colorSwatch)
            val favoriteTimeButton = row.findViewById<ImageButton>(R.id.btnFavoriteTime)
            val spinner = row.findViewById<Spinner>(R.id.spinnerEffectSlots)
            radio.text = name
            radio.isChecked = index == selectedEffect
            radioButtons.add(radio)

            // У эффектов «Один цвет» и «Избранное» выбор сохранённого слота в этом списке не нужен.
            if (index == 0 || index == 9) {
                spinner.visibility = View.GONE
            } else {
                // ArrayAdapter должен владеть изменяемым списком: ниже renderEffectSpinner()
                // вызывает clear() и addAll() при обновлении количества слотов.
                val adapter = FavoriteSlotAdapter(this).also { it.addAll(effectSlotItems(mode)) }
                spinner.adapter = adapter
                slotSpinners[mode] = spinner
                slotAdapters[mode] = adapter
                spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                    override fun onNothingSelected(parent: AdapterView<*>?) = Unit
                    override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                        if (mode in updatingSpinners || selectedEffect != index || (slotCounts[mode] ?: 0) == 0) return
                        val slot = position + 1
                        if (slot in 1..(slotCounts[mode] ?: 0) && selectedSlots[mode] != slot) {
                            selectedSlots[mode] = slot
                            getSharedPreferences("effect_slot_selection", MODE_PRIVATE).edit().putInt("slot_$mode", slot).apply()
                            if (!BleManager.sendCommand(this@EffectsActivity, "eff:$mode&$slot;")) {
                                Toast.makeText(this@EffectsActivity, "Проверьте подключение.", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                }
                renderEffectSpinner(mode)
            }

            radio.setOnClickListener { selectEffect(index, sendCommand = true) }
            row.setOnClickListener { selectEffect(index, sendCommand = true) }
            when (index) {
                0 -> {
                    arrow.visibility = View.GONE
                    swatch.visibility = View.VISIBLE
                    colorSwatch = swatch
                    updateColorSwatch()
                    swatch.setOnClickListener { showColorPicker() }
                }
                9 -> {
                    arrow.visibility = View.GONE
                    swatch.visibility = View.GONE
                    favoriteTimeButton.visibility = View.VISIBLE
                    favoriteTimeButton.setOnClickListener { showFavoriteTimeDialog() }
                }
                else -> {
                    swatch.visibility = View.GONE
                    arrow.setOnClickListener {
                        selectEffect(index, sendCommand = true)
                        openEffectActivity(index)
                    }
                }
            }
            container.addView(row)
        }
        updateSelectedEffectUi()
    }

    private fun effectSlotItems(mode: Int): List<String> {
        val count = slotCounts[mode] ?: 0
        val mask = favoriteMasks[mode] ?: 0
        return if (count == 0) listOf("Пусто") else (1..count).map { slot ->
            if ((mask and (1 shl (slot - 1))) != 0) "* $slot" else slot.toString()
        }
    }

    private fun renderEffectSpinner(mode: Int) {
        val spinner = slotSpinners[mode] ?: return
        val adapter = slotAdapters[mode] ?: return
        val generation = (spinnerGenerations[mode] ?: 0) + 1
        spinnerGenerations[mode] = generation
        updatingSpinners.add(mode)
        adapter.clear()
        adapter.addAll(effectSlotItems(mode))
        adapter.notifyDataSetChanged()
        val count = slotCounts[mode] ?: 0
        val position = if (count == 0) 0 else ((selectedSlots[mode] ?: 1) - 1).coerceIn(0, count - 1)
        spinner.setSelection(position, false)
        spinner.post {
            if (spinnerGenerations[mode] == generation) updatingSpinners.remove(mode)
        }
    }

    private fun updateSelectedEffectUi() {
        radioButtons.forEachIndexed { index, radio -> radio.isChecked = index == selectedEffect }
        slotSpinners.forEach { (mode, spinner) ->
            val index = mode - 1
            spinner.visibility = if (index == selectedEffect) View.VISIBLE else View.GONE
        }
        favoritesTableContainer.visibility = if (selectedEffect == 9) View.VISIBLE else View.GONE
    }

    private fun selectEffect(index: Int, sendCommand: Boolean) {
        selectedEffect = index
        if (index == 9) {
            pendingSlotLoadEffect = null
            favoriteSelectionPending = true
            updateSelectedEffectUi()
            renderFavoriteTable(autoScroll = true)
            if (sendCommand && !BleManager.sendCommand(this, "runFavorite:;")) {
                favoriteSelectionPending = false
                Toast.makeText(this, "Проверьте подключение к устройству.", Toast.LENGTH_SHORT).show()
            }
            return
        }
        favoriteSelectionPending = false
        updateSelectedEffectUi()
        if (sendCommand) {
            val mode = index + 1
            pendingSlotLoadEffect = mode
            val slot = selectedSlots[mode] ?: getSharedPreferences("effect_slot_selection", MODE_PRIVATE).getInt("slot_$mode", 1)
            if (!BleManager.sendCommand(this, "eff:$mode&${slot.coerceAtLeast(1)};")) {
                pendingSlotLoadEffect = null
                Toast.makeText(this, "Проверьте подключение к устройству.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun receiveEffectSlots(effect: Int, count: Int, currentSlot: Int, favoriteMask: Int) {
        if (effect !in 0..10) return
        slotCounts[effect] = count.coerceIn(0, 20)
        favoriteMasks[effect] = favoriteMask and ((1 shl slotCounts[effect]!!) - 1)
        selectedSlots[effect] = if (slotCounts[effect]!! > 0) currentSlot.coerceIn(1, slotCounts[effect]!!) else 1
        renderEffectSpinner(effect)
        if (pendingSlotLoadEffect == effect) {
            pendingSlotLoadEffect = null
            val slot = selectedSlots[effect] ?: 1
            getSharedPreferences("effect_slot_selection", MODE_PRIVATE).edit().putInt("slot_$effect", slot).apply()
            if (effect == 1) sendSelectedColor()
        }
    }

    private fun receiveFavoriteMasks(masks: List<Int>) {
        if (masks.size != 8) return
        for (index in masks.indices) favoriteMasks[index + 2] = masks[index] and 0xFFFFF
        renderFavoriteTable()
    }

    private fun restoreCurrentEffect(effect: Int, slot: Int, favoritePlayback: Boolean, activeEffect: Int) {
        if (effect !in 0..10) return

        // Для избранного ESP32 передаёт display mode 10, а реальный эффект
        // текущего слота — отдельным полем activeEffect. Поддерживаем и старый протокол.
        if (favoritePlayback || effect == 10) {
            val enteringFavorites = selectedEffect != 9
            favoriteSelectionPending = false
            pendingSlotLoadEffect = null
            val playingEffect = when {
                activeEffect in 2..9 -> activeEffect
                effect in 2..9 -> effect
                else -> 0
            }
            if (playingEffect in 2..9) {
                favoriteCurrentEffect = playingEffect
                favoriteCurrentSlot = slot.coerceIn(1, 20)
            }
            selectedEffect = 9
            updateSelectedEffectUi()
            renderFavoriteTable(autoScroll = enteringFavorites)
            return
        }
        if (pendingSlotLoadEffect != null) {
            if (pendingSlotLoadEffect == 0 && effect == 0) {
                pendingSlotLoadEffect = null
                selectedEffect = -1
                updateSelectedEffectUi()
            }
            return
        }
        if (favoriteSelectionPending && effect != 0) return
        if (effect == 0) {
            favoriteSelectionPending = false
            if (selectedEffect == 9) {
                updateSelectedEffectUi()
                return
            }
            selectedEffect = -1
            updateSelectedEffectUi()
            return
        }
        selectedEffect = effect - 1
        selectedSlots[effect] = slot.coerceIn(1, 20)
        pendingSlotLoadEffect = effect
        updateSelectedEffectUi()
        if (!BleManager.sendCommand(this, "eff:$effect&${slot.coerceAtLeast(1)};")) {
            pendingSlotLoadEffect = null
            Toast.makeText(this, "Не удалось запросить сохранения эффекта.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun renderFavoriteTable(autoScroll: Boolean = false) {
        if (!::favoritesTableContainer.isInitialized || selectedEffect != 9) return
        val scrollView = findViewById<ScrollView>(R.id.effectsScroll)
        val previousScrollY = scrollView.scrollY
        favoritesTableContainer.removeAllViews()
        addFavoriteTableRow(null, "Эффект:", "Номера сохранений:", true)
        val names = listOf(
            2 to "Шум", 3 to "Радуга", 4 to "Змейка", 5 to "Мерцание",
            6 to "Мигание", 7 to "Волны", 8 to "Шаг", 9 to "Пламя"
        )
        names.forEach { (effect, name) ->
            val slots = (1..20).filter { slot -> ((favoriteMasks[effect] ?: 0) and (1 shl (slot - 1))) != 0 }
            val slotText = if (slots.isEmpty()) "Пусто" else favoriteSlotsText(effect, slots)
            addFavoriteTableRow(effect, name, slotText, false)
        }
        scrollView.post {
            val target = if (autoScroll) favoritesTableContainer.top else previousScrollY
            scrollView.scrollTo(0, target)
        }
    }

    private fun addFavoriteTableRow(effect: Int?, left: String, right: CharSequence, header: Boolean) {
        val layout = if (header) R.layout.item_favorite_table_header else R.layout.item_favorite_table_row
        val row = LayoutInflater.from(this).inflate(layout, favoritesTableContainer, false)
        val checkbox = row.findViewById<CheckBox>(R.id.checkFavoriteFilter)
        val leftCell = row.findViewById<TextView>(R.id.txtFavoriteEffect)
        val rightCell = row.findViewById<TextView>(R.id.txtFavoriteSlots)

        checkbox.isChecked = effect?.let { (favoriteEffectFilterMask and (1 shl (it - 2))) != 0 } ?: false
        checkbox.isEnabled = effect != null && favoriteEffectFilterReceived
        checkbox.contentDescription = effect?.let { "Воспроизводить эффект $left в избранном" } ?: "Фильтр эффектов"
        if (effect == null) {
            checkbox.visibility = View.INVISIBLE
        } else {
            checkbox.setOnClickListener {
                val bit = 1 shl (effect - 2)
                val previousMask = favoriteEffectFilterMask
                val newMask = if (checkbox.isChecked) previousMask or bit else previousMask and bit.inv()
                favoriteEffectFilterMask = newMask and 0xFF
                renderFavoriteTable()
                if (!BleManager.sendCommand(this@EffectsActivity, "favoriteFilter:${favoriteEffectFilterMask};")) {
                    favoriteEffectFilterMask = previousMask
                    renderFavoriteTable()
                    Toast.makeText(this@EffectsActivity, "Не удалось сохранить фильтр на ESP32. Проверьте подключение.", Toast.LENGTH_SHORT).show()
                }
            }
        }

        leftCell.text = left
        rightCell.text = right
        if (!header) {
            rightCell.movementMethod = LinkMovementMethod.getInstance()
            rightCell.linksClickable = true
            rightCell.highlightColor = Color.TRANSPARENT
        }
        favoritesTableContainer.addView(row)
    }

    private fun receiveFavoriteEffectFilter(mask: Int) {
        favoriteEffectFilterMask = mask and 0xFF
        favoriteEffectFilterReceived = true
        renderFavoriteTable()
    }

    private fun favoriteSlotsText(effect: Int, slots: List<Int>): CharSequence {
        val text = SpannableStringBuilder()
        slots.forEachIndexed { index, slot ->
            if (index > 0) text.append("   ")
            val start = text.length
            text.append(slot.toString())
            val end = text.length
            text.setSpan(object : ClickableSpan() {
                override fun onClick(widget: View) {
                    if (!BleManager.sendCommand(this@EffectsActivity, "favoriteSelect:$effect&$slot;")) {
                        Toast.makeText(this@EffectsActivity, "Проверьте подключение к устройству.", Toast.LENGTH_SHORT).show()
                    }
                }

                override fun updateDrawState(ds: TextPaint) {
                    ds.isUnderlineText = false
                    ds.color = if (effect == favoriteCurrentEffect && slot == favoriteCurrentSlot) {
                        Color.BLACK
                    } else {
                        themeColor(android.R.attr.colorControlActivated, themeColor(android.R.attr.textColorPrimary, Color.WHITE))
                    }
                    ds.isFakeBoldText = true
                }
            }, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            if (effect == favoriteCurrentEffect && slot == favoriteCurrentSlot) {
                text.setSpan(
                    RoundedSlotHighlight(
                        Color.parseColor("#FFFF784F"),
                        Color.parseColor("#FF1A120D"),
                        Color.parseColor("#FFFFC266"),
                        dp(1).toFloat(),
                        dp(5).toFloat(),
                        dp(2).toFloat(),
                        dp(8).toFloat()
                    ),
                    start,
                    end,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
        }
        return text
    }

    private fun themeColor(attribute: Int, fallback: Int): Int {
        val values = obtainStyledAttributes(intArrayOf(attribute))
        val color = values.getColorStateList(0)?.defaultColor ?: values.getColor(0, fallback)
        values.recycle()
        return color
    }

    private fun sendSelectedColor(): Boolean {
        val hsv = FloatArray(3)
        Color.colorToHSV(selectedColor, hsv)
        val hue = (hsv[0] * 255f / 360f).roundToInt().coerceIn(0, 255)
        val saturation = (hsv[1] * 255f).roundToInt().coerceIn(0, 255)
        val brightness = (hsv[2] * 255f).roundToInt().coerceIn(0, 255)
        return sendColorValues(hue, saturation, brightness)
    }

    private fun sendColorValues(hue: Int, saturation: Int, brightness: Int): Boolean {
        return BleManager.sendCommand(this, "setColor:$hue&$saturation&$brightness;")
    }

    private fun updateColorSwatch() {
        val swatch = colorSwatch ?: return
        val background = swatch.background?.mutate() as? GradientDrawable ?: return
        background.setColor(selectedColor)
        swatch.background = background
    }

    private fun showColorPicker() {
        val hsv = FloatArray(3)
        Color.colorToHSV(selectedColor, hsv)
        var hue = (hsv[0] * 255f / 360f).roundToInt().coerceIn(0, 255)
        var saturation = (hsv[1] * 255f).roundToInt().coerceIn(0, 255)
        var brightness = (hsv[2] * 255f).roundToInt().coerceIn(0, 255)
        val previousColor = selectedColor
        var previewChanged = false
        var failedNoticeShown = false

        fun currentColor(): Int = Color.HSVToColor(floatArrayOf(
            hue * 360f / 255f,
            saturation / 255f,
            brightness / 255f
        ))

        val content = LayoutInflater.from(this).inflate(R.layout.dialog_color_picker, null, false)
        val saturationValuePicker = content.findViewById<SaturationValuePickerView>(R.id.colorPickerSaturationValue)
        val huePicker = content.findViewById<HuePickerView>(R.id.colorPickerHue)
        val hueValue = content.findViewById<TextView>(R.id.txtHueValue)
        val saturationValue = content.findViewById<TextView>(R.id.txtSaturationValue)
        val brightnessValue = content.findViewById<TextView>(R.id.txtBrightnessValue)
        val previousPreview = content.findViewById<View>(R.id.colorPickerPreviousPreview)
        val currentPreview = content.findViewById<View>(R.id.colorPickerCurrentPreview)

        fun setPreviewColor(view: View, color: Int) {
            val background = view.background?.mutate() as? GradientDrawable ?: return
            background.setColor(color)
            view.background = background
        }

        saturationValuePicker.setPickerValues(hue, saturation, brightness)
        huePicker.setHue(hue)
        setPreviewColor(previousPreview, previousColor)

        fun refreshPicker(sendToBle: Boolean = false) {
            hueValue.text = hue.toString()
            saturationValue.text = saturation.toString()
            brightnessValue.text = brightness.toString()
            saturationValuePicker.setPickerValues(hue, saturation, brightness)
            huePicker.setHue(hue)
            setPreviewColor(currentPreview, currentColor())

            if (sendToBle) {
                previewChanged = true
                if (!sendColorValues(hue, saturation, brightness) && !failedNoticeShown) {
                    failedNoticeShown = true
                    Toast.makeText(this, "Проверьте подключение к устройству.", Toast.LENGTH_SHORT).show()
                }
            }
        }

        content.findViewById<Button>(R.id.btnHueMinus).setOnClickListener {
            hue = if (hue == 0) 255 else hue - 1
            refreshPicker(sendToBle = true)
        }
        content.findViewById<Button>(R.id.btnHuePlus).setOnClickListener {
            hue = (hue + 1) % 256
            refreshPicker(sendToBle = true)
        }
        content.findViewById<Button>(R.id.btnSaturationMinus).setOnClickListener {
            saturation = (saturation - 1).coerceAtLeast(0)
            refreshPicker(sendToBle = true)
        }
        content.findViewById<Button>(R.id.btnSaturationPlus).setOnClickListener {
            saturation = (saturation + 1).coerceAtMost(255)
            refreshPicker(sendToBle = true)
        }
        content.findViewById<Button>(R.id.btnBrightnessMinus).setOnClickListener {
            brightness = (brightness - 1).coerceAtLeast(0)
            refreshPicker(sendToBle = true)
        }
        content.findViewById<Button>(R.id.btnBrightnessPlus).setOnClickListener {
            brightness = (brightness + 1).coerceAtMost(255)
            refreshPicker(sendToBle = true)
        }

        saturationValuePicker.onValuesChanged = { sat, value ->
            if (saturation != sat || brightness != value) {
                saturation = sat
                brightness = value
                refreshPicker(sendToBle = true)
            }
        }
        huePicker.onHueChanged = { selectedHue ->
            if (hue != selectedHue) {
                hue = selectedHue
                refreshPicker(sendToBle = true)
            }
        }
        refreshPicker()

        val dialog = AlertDialog.Builder(this)
            .setTitle("Выбор цвета")
            .setView(content)
            .setNegativeButton("Отмена") { _, _ ->
                if (previewChanged && !sendSelectedColor() && !failedNoticeShown) {
                    Toast.makeText(this, "Не удалось восстановить предыдущий цвет.", Toast.LENGTH_SHORT).show()
                }
            }
            .setPositiveButton("ОК") { _, _ ->
                selectedColor = currentColor()
                colorPrefs.edit().putInt(KEY_SELECTED_COLOR, selectedColor).apply()
                updateColorSwatch()
            }
            .create()

        dialog.setOnCancelListener {
            if (previewChanged && !sendSelectedColor() && !failedNoticeShown) {
                Toast.makeText(this, "Не удалось восстановить предыдущий цвет.", Toast.LENGTH_SHORT).show()
            }
        }
        dialog.show()
    }

    private fun receiveFavoriteTime(minutes: Int, seconds: Int) {
        favoriteTimeMinutes = minutes.coerceIn(0, 60)
        favoriteTimeSeconds = seconds.coerceIn(0, 59)
        getSharedPreferences(FAVORITE_TIME_PREFS, MODE_PRIVATE).edit()
            .putInt(KEY_FAVORITE_MINUTES, favoriteTimeMinutes)
            .putInt(KEY_FAVORITE_SECONDS, favoriteTimeSeconds)
            .apply()
        if (!favoriteTimePickerTouched) {
            applyingFavoriteTimeFromEsp = true
            favoriteMinutesPicker?.value = favoriteTimeMinutes
            favoriteSecondsPicker?.value = favoriteTimeSeconds
            applyingFavoriteTimeFromEsp = false
        }
    }

    private fun showFavoriteTimeDialog() {
        val storedTime = getSharedPreferences(FAVORITE_TIME_PREFS, MODE_PRIVATE)
        favoriteTimeMinutes = storedTime.getInt(KEY_FAVORITE_MINUTES, favoriteTimeMinutes).coerceIn(0, 60)
        favoriteTimeSeconds = storedTime.getInt(KEY_FAVORITE_SECONDS, favoriteTimeSeconds).coerceIn(0, 59)
        favoriteTimePickerTouched = false

        val content = LayoutInflater.from(this).inflate(R.layout.dialog_favorite_time, null, false)
        val minutesPicker = content.findViewById<NumberPicker>(R.id.pickerFavoriteMinutes)
        val secondsPicker = content.findViewById<NumberPicker>(R.id.pickerFavoriteSeconds)
        minutesPicker.minValue = 0
        minutesPicker.maxValue = 60
        secondsPicker.minValue = 0
        secondsPicker.maxValue = 59
        minutesPicker.wrapSelectorWheel = true
        secondsPicker.wrapSelectorWheel = true
        applyingFavoriteTimeFromEsp = true
        minutesPicker.value = favoriteTimeMinutes
        secondsPicker.value = favoriteTimeSeconds
        applyingFavoriteTimeFromEsp = false
        favoriteMinutesPicker = minutesPicker
        favoriteSecondsPicker = secondsPicker
        val valueChanged = NumberPicker.OnValueChangeListener { _, _, _ ->
            if (!applyingFavoriteTimeFromEsp) favoriteTimePickerTouched = true
        }
        minutesPicker.setOnValueChangedListener(valueChanged)
        secondsPicker.setOnValueChangedListener(valueChanged)

        val dialog = AlertDialog.Builder(this)
            .setView(content)
            .setPositiveButton("ОК", null)
            .setNegativeButton("Отмена", null)
            .create()
        favoriteTimeDialog = dialog
        dialog.setOnDismissListener {
            if (favoriteTimeDialog === dialog) favoriteTimeDialog = null
            favoriteMinutesPicker = null
            favoriteSecondsPicker = null
        }
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val minutes = minutesPicker.value.coerceIn(0, 60)
                val seconds = secondsPicker.value.coerceIn(0, 59)
                if (minutes == 0 && seconds == 0) {
                    secondsPicker.value = 1
                    Toast.makeText(this, "Минимальное время — 1 секунда.", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                if (BleManager.sendCommand(this, "favoriteTime:$minutes&$seconds;")) {
                    favoriteTimeMinutes = minutes
                    favoriteTimeSeconds = seconds
                    storedTime.edit()
                        .putInt(KEY_FAVORITE_MINUTES, minutes)
                        .putInt(KEY_FAVORITE_SECONDS, seconds)
                        .apply()
                    dialog.dismiss()
                } else {
                    Toast.makeText(this, "Не удалось отправить время. Проверьте подключение.", Toast.LENGTH_SHORT).show()
                }
            }
        }
        dialog.show()
        if (!BleManager.sendCommand(this, "getFavoriteTime;")) {
            Toast.makeText(this, "Не удалось запросить текущее время.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openEffectActivity(index: Int) {
        val destination = when (index) {
            1 -> Effect2Activity::class.java
            2 -> Effect3Activity::class.java
            3 -> Effect4Activity::class.java
            4 -> Effect5Activity::class.java
            5 -> Effect6Activity::class.java
            6 -> Effect7Activity::class.java
            7 -> Effect8Activity::class.java
            8 -> Effect9Activity::class.java
            else -> null
        }
        destination?.let { activityClass ->
            startActivity(Intent(this, activityClass).apply {
                putExtra(EXTRA_ITEM_ID, intent.getStringExtra(EXTRA_ITEM_ID))
            })
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt(STATE_SELECTED_EFFECT, selectedEffect)
        super.onSaveInstanceState(outState)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    companion object {
        const val EXTRA_NAME = "item_name"
        const val EXTRA_TYPE = "item_type"
        const val EXTRA_ITEM_ID = "item_id"
        private const val REQUEST_CONNECT_PERMISSION = 102
        private const val STATE_SELECTED_EFFECT = "selected_effect"
        private const val COLOR_PREFS = "effect_color_settings"
        private const val KEY_SELECTED_COLOR = "selected_color"
        private const val FAVORITE_TIME_PREFS = "favorite_time_settings"
        private const val KEY_FAVORITE_MINUTES = "favorite_minutes"
        private const val KEY_FAVORITE_SECONDS = "favorite_seconds"
    }
}


class SaturationValuePickerView @JvmOverloads constructor(
    context: android.content.Context,
    attrs: android.util.AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {
    var onValuesChanged: ((Int, Int) -> Unit)? = null
    private var hue = 0
    private var saturation = 255
    private var brightness = 255
    private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)

    fun setPickerValues(hue: Int, saturation: Int, brightness: Int) {
        this.hue = hue.coerceIn(0, 255)
        this.saturation = saturation.coerceIn(0, 255)
        this.brightness = brightness.coerceIn(0, 255)
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val measuredWidth = MeasureSpec.getSize(widthMeasureSpec).takeIf { it > 0 } ?: dp(280)
        val desiredHeight = measuredWidth
        val measuredHeight = when (MeasureSpec.getMode(heightMeasureSpec)) {
            MeasureSpec.EXACTLY -> MeasureSpec.getSize(heightMeasureSpec)
            MeasureSpec.AT_MOST -> minOf(desiredHeight, MeasureSpec.getSize(heightMeasureSpec))
            else -> desiredHeight
        }
        setMeasuredDimension(measuredWidth, measuredHeight)
    }

    override fun onDraw(canvas: android.graphics.Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val hueColor = Color.HSVToColor(floatArrayOf(hue * 360f / 255f, 1f, 1f))
        paint.shader = android.graphics.LinearGradient(
            0f, 0f, w, 0f, Color.WHITE, hueColor, android.graphics.Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, paint)

        paint.shader = android.graphics.LinearGradient(
            0f, 0f, 0f, h, Color.TRANSPARENT, Color.BLACK, android.graphics.Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, paint)
        paint.shader = null

        val x = saturation / 255f * w
        val y = (1f - brightness / 255f) * h
        paint.style = android.graphics.Paint.Style.STROKE
        paint.strokeWidth = dp(3).toFloat()
        paint.color = Color.BLACK
        canvas.drawCircle(x, y, dp(4).toFloat(), paint)
        paint.strokeWidth = dp(1.5f).toFloat()
        paint.color = Color.WHITE
        canvas.drawCircle(x, y, dp(4).toFloat(), paint)
        paint.style = android.graphics.Paint.Style.FILL
    }

    override fun onTouchEvent(event: android.view.MotionEvent): Boolean {
        when (event.action) {
            android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_MOVE -> {
                saturation = (event.x.coerceIn(0f, width.toFloat()) / width.coerceAtLeast(1) * 255f).roundToInt().coerceIn(0, 255)
                brightness = (1f - event.y.coerceIn(0f, height.toFloat()) / height.coerceAtLeast(1) * 1f).times(255f).roundToInt().coerceIn(0, 255)
                invalidate()
                onValuesChanged?.invoke(saturation, brightness)
                return true
            }
            android.view.MotionEvent.ACTION_UP -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                return true
            }
        }
        return true
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    private fun dp(value: Float) = (value * resources.displayMetrics.density)
}

class HuePickerView @JvmOverloads constructor(
    context: android.content.Context,
    attrs: android.util.AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {
    var onHueChanged: ((Int) -> Unit)? = null
    private var hue = 0
    private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    private val colors = intArrayOf(
        Color.RED, Color.YELLOW, Color.GREEN, Color.CYAN,
        Color.BLUE, Color.MAGENTA, Color.RED
    )

    fun setHue(value: Int) {
        hue = value.coerceIn(0, 255)
        invalidate()
    }

    override fun onDraw(canvas: android.graphics.Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        paint.shader = android.graphics.LinearGradient(
            0f, 0f, w, 0f, colors, null, android.graphics.Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, paint)
        paint.shader = null

        val x = hue / 255f * w
        paint.style = android.graphics.Paint.Style.STROKE
        paint.strokeWidth = dp(4).toFloat()
        paint.color = Color.WHITE
        canvas.drawLine(x, 0f, x, h, paint)
        paint.strokeWidth = 1.5f * resources.displayMetrics.density
        paint.color = Color.BLACK
        canvas.drawLine(x, 0f, x, h, paint)
        paint.style = android.graphics.Paint.Style.FILL
    }

    override fun onTouchEvent(event: android.view.MotionEvent): Boolean {
        when (event.action) {
            android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_MOVE -> {
                hue = (event.x.coerceIn(0f, width.toFloat()) / width.coerceAtLeast(1) * 255f).roundToInt().coerceIn(0, 255)
                invalidate()
                onHueChanged?.invoke(hue)
                return true
            }
            android.view.MotionEvent.ACTION_UP -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                return true
            }
        }
        return true
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
