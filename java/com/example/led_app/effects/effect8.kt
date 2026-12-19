package com.example.led_app.effects

import com.example.led_app.EffectBleReconnect

import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.ImageButton
import android.widget.RadioGroup
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.ScrollView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.example.led_app.BleManager
import com.example.led_app.FavoriteSlotAdapter
import com.example.led_app.R
import kotlin.math.roundToInt

class Effect8Activity : AppCompatActivity() {
    private var applyingSavedSettings = false
    private var updatingSubSpinner = false
    private var spinnerGeneration = 0
    private var selectedSubEffect = 0
    private var selectedSubSlot = 0
    private var subSlotsCount = 0
    private var subFavoriteMask = 0
    private var waitingForSubSlots = false
    private val subSlotsByEffect = mutableMapOf<Int, Int>()
    private val subFavoriteMasks = mutableMapOf<Int, Int>()
    private lateinit var subSlotsSpinner: Spinner
    private lateinit var subSlotsAdapter: ArrayAdapter<String>

    private val savedSettingsListener: (String, List<Int>) -> Unit = { name, values ->
        if (name == "stepSettings") applySavedSettings(values)
    }
    private val subSlotsListener: (Int, Int, Int) -> Unit = { effect, count, favoriteMask -> updateSubSlots(effect, count, favoriteMask) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.effect8)

        val effectScroll = findViewById<ScrollView>(R.id.effect8Scroll)
        val baseLeft = effectScroll.paddingLeft
        val baseTop = effectScroll.paddingTop
        val baseRight = effectScroll.paddingRight
        val baseBottom = effectScroll.paddingBottom
        effectScroll.clipToPadding = true
        ViewCompat.setOnApplyWindowInsetsListener(effectScroll) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.setPadding(
                baseLeft + bars.left, baseTop + bars.top,
                baseRight + bars.right, baseBottom + bars.bottom
            )
            insets
        }
        ViewCompat.requestApplyInsets(effectScroll)
        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { finish() }

        setupSeekBar(findViewById(R.id.seekSpeed), findViewById(R.id.txtSpeedValue), "speedStep",
            findViewById(R.id.btnSpeedMinus), findViewById(R.id.btnSpeedPlus))
        setupSeekBar(findViewById(R.id.seekStepCount), findViewById(R.id.txtStepCountValue), "stepCount",
            findViewById(R.id.btnStepCountMinus), findViewById(R.id.btnStepCountPlus))
        setupSeekBar(findViewById(R.id.seekStepColorCount), findViewById(R.id.txtStepColorCountValue), "stepColorCount",
            findViewById(R.id.btnStepColorCountMinus), findViewById(R.id.btnStepColorCountPlus))

        findViewById<CheckBox>(R.id.checkReverseStep).setOnCheckedChangeListener { _, checked ->
            if (!applyingSavedSettings) send("reverseStep:${if (checked) 1 else 0};")
        }

        setupSubSlotsSpinner()
        findViewById<RadioGroup>(R.id.radioStepEffect).setOnCheckedChangeListener { _, checkedId ->
            if (!applyingSavedSettings) {
                val effect = effectForRadioId(checkedId)
                if (effect != 0) requestSubEffect(effect)
            }
        }

        BleManager.setEffectSettingsListener(savedSettingsListener)
        BleManager.setStepSlotsListener(subSlotsListener)
        com.example.led_app.SavedSlotsUi.install(this, R.id.effect8Root, 8)
    }

    private fun setupSubSlotsSpinner() {
        subSlotsSpinner = findViewById(R.id.spinnerStepSavedSlots)
        subSlotsAdapter = FavoriteSlotAdapter(this).apply { add("Пусто") }
        subSlotsSpinner.adapter = subSlotsAdapter
        subSlotsSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit

            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (updatingSubSpinner || applyingSavedSettings || selectedSubEffect == 0 || subSlotsCount == 0) return
                val slot = position + 1
                if (slot in 1..subSlotsCount && slot != selectedSubSlot) {
                    selectedSubSlot = slot
                    sendSubEffectSelection()
                }
            }
        }
        renderSubSlots()
    }

    private fun requestSubEffect(effect: Int) {
        selectedSubEffect = effect
        selectedSubSlot = 0
        subSlotsCount = subSlotsByEffect[effect] ?: 0
        subFavoriteMask = subFavoriteMasks[effect] ?: 0
        waitingForSubSlots = true
        renderSubSlots()
        sendSubEffectSelection()
    }

    private fun updateSubSlots(effect: Int, count: Int, favoriteMask: Int) {
        if (effect !in listOf(2, 3, 4, 5, 6, 7, 9)) return
        val safeCount = count.coerceIn(0, 20)
        subSlotsByEffect[effect] = safeCount
        subFavoriteMasks[effect] = favoriteMask and ((1 shl safeCount) - 1)
        if (effect != selectedSubEffect) return

        subSlotsCount = safeCount
        subFavoriteMask = subFavoriteMasks[effect] ?: 0
        val shouldChooseFirst = waitingForSubSlots
        waitingForSubSlots = false
        if (subSlotsCount > 0 && (shouldChooseFirst || selectedSubSlot !in 1..subSlotsCount)) {
            selectedSubSlot = 1
            renderSubSlots()
            sendSubEffectSelection()
        } else {
            if (subSlotsCount == 0) selectedSubSlot = 0
            renderSubSlots()
        }
    }

    private fun renderSubSlots() {
        if (!::subSlotsAdapter.isInitialized || !::subSlotsSpinner.isInitialized) return
        val items = if (selectedSubEffect == 0 || subSlotsCount == 0) {
            listOf("Пусто")
        } else {
            (1..subSlotsCount).map { slot ->
                if ((subFavoriteMask and (1 shl (slot - 1))) != 0) "* $slot" else slot.toString()
            }
        }
        val generation = ++spinnerGeneration
        updatingSubSpinner = true
        subSlotsAdapter.clear()
        subSlotsAdapter.addAll(items)
        subSlotsAdapter.notifyDataSetChanged()
        val selection = if (items.size == 1) 0 else (selectedSubSlot - 1).coerceIn(0, items.lastIndex)
        subSlotsSpinner.setSelection(selection, false)
        subSlotsSpinner.post {
            if (generation == spinnerGeneration) updatingSubSpinner = false
        }
    }

    private fun sendSubEffectSelection() {
        if (selectedSubEffect in listOf(2, 3, 4, 5, 6, 7, 9)) {
            send("setEffectStep:$selectedSubEffect&$selectedSubSlot;")
        }
    }

    private fun applySavedSettings(values: List<Int>) {
        if (values.size != 6) return
        applyingSavedSettings = true
        try {
            findViewById<SeekBar>(R.id.seekSpeed).progress = values[0].coerceIn(0, 1000)
            findViewById<SeekBar>(R.id.seekStepCount).progress = values[1].coerceIn(0, 1000)
            findViewById<SeekBar>(R.id.seekStepColorCount).progress = values[2].coerceIn(1, 1000)
            findViewById<CheckBox>(R.id.checkReverseStep).isChecked = values[3] != 0

            selectedSubEffect = values[4].takeIf { it in listOf(2, 3, 4, 5, 6, 7, 9) } ?: 0
            selectedSubSlot = values[5].coerceAtLeast(0)
            subSlotsCount = subSlotsByEffect[selectedSubEffect] ?: 0
            subFavoriteMask = subFavoriteMasks[selectedSubEffect] ?: 0
            waitingForSubSlots = false
            val radioGroup = findViewById<RadioGroup>(R.id.radioStepEffect)
            val checkedRadio = radioIdForEffect(selectedSubEffect)
            if (checkedRadio == -1) radioGroup.clearCheck() else radioGroup.check(checkedRadio)
            renderSubSlots()
        } finally {
            applyingSavedSettings = false
        }

        if (selectedSubEffect != 0 && subSlotsCount > 0 && selectedSubSlot !in 1..subSlotsCount) {
            selectedSubSlot = 1
            renderSubSlots()
            sendSubEffectSelection()
        }
    }

    private fun effectForRadioId(id: Int): Int = when (id) {
        R.id.radioStepNoise -> 2
        R.id.radioStepRainbow -> 3
        R.id.radioStepSnake -> 4
        R.id.radioStepFlicker -> 5
        R.id.radioStepBlink -> 6
        R.id.radioStepWaves -> 7
        R.id.radioStepFlame -> 9
        else -> 0
    }

    private fun radioIdForEffect(effect: Int): Int = when (effect) {
        2 -> R.id.radioStepNoise
        3 -> R.id.radioStepRainbow
        4 -> R.id.radioStepSnake
        5 -> R.id.radioStepFlicker
        6 -> R.id.radioStepBlink
        7 -> R.id.radioStepWaves
        9 -> R.id.radioStepFlame
        else -> -1
    }

    private fun setupSeekBar(
        seekBar: SeekBar,
        valueView: TextView,
        command: String,
        minusButton: Button,
        plusButton: Button
    ) {
        valueView.text = seekBar.progress.toString()
        seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                valueView.text = progress.toString()
                if (fromUser) send("$command:$progress;")
            }
            override fun onStartTrackingTouch(bar: SeekBar) = Unit
            override fun onStopTrackingTouch(bar: SeekBar) = Unit
        })

        fun changeProgress(delta: Int) {
            val minValue = if (seekBar.id == R.id.seekStepColorCount) 1 else 0
            val updated = (seekBar.progress + delta).coerceIn(minValue, seekBar.max)
            if (updated != seekBar.progress) {
                seekBar.progress = updated
                send("$command:$updated;")
            }
        }
        minusButton.setOnClickListener { changeProgress(-1) }
        plusButton.setOnClickListener { changeProgress(1) }
    }

    private fun send(command: String) {
        BleManager.sendCommand(this, command)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

    override fun onDestroy() {
        BleManager.clearEffectSettingsListener(savedSettingsListener)
        BleManager.clearStepSlotsListener(subSlotsListener)
        super.onDestroy()
    }

    override fun onStart() {
        super.onStart()
        BleManager.onActivityStarted(this)
        EffectBleReconnect.onStart(this, 8)
    }

    override fun onStop() {
        EffectBleReconnect.onStop(this)
        BleManager.onActivityStopped()
        super.onStop()
    }
}
