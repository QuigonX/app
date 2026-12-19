package com.example.led_app.effects

import com.example.led_app.EffectBleReconnect

import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.ImageButton
import android.widget.RadioGroup
import android.widget.SeekBar
import android.widget.TextView
import android.widget.ScrollView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.example.led_app.BleManager
import com.example.led_app.R
import com.google.android.material.slider.RangeSlider
import kotlin.math.roundToInt

class Effect3Activity : AppCompatActivity() {
    private var applyingSavedSettings = false
    private val savedSettingsListener: (List<Int>) -> Unit = { values -> applySavedSettings(values) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.effect3)
        val effectScroll = findViewById<ScrollView>(R.id.effect3Scroll)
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

        setupRangeSlider(
            findViewById(R.id.sliderBrightness), findViewById(R.id.txtBrightnessRange), "bright",
            findViewById(R.id.btnBrightnessMinus), findViewById(R.id.btnBrightnessPlus)
        )
        setupRangeSlider(
            findViewById(R.id.sliderSaturation), findViewById(R.id.txtSaturationRange), "saturation",
            findViewById(R.id.btnSaturationMinus), findViewById(R.id.btnSaturationPlus)
        )

        setupSeekBar(
            findViewById(R.id.seekSpeed), findViewById(R.id.txtSpeedValue), "speed",
            findViewById(R.id.btnSpeedMinus), findViewById(R.id.btnSpeedPlus)
        )
        setupSeekBar(
            findViewById(R.id.seekStep), findViewById(R.id.txtStepValue), "step",
            findViewById(R.id.btnStepMinus), findViewById(R.id.btnStepPlus)
        )
        setupSeekBar(
            findViewById(R.id.seekSmooth), findViewById(R.id.txtSmoothValue), "smooth",
            findViewById(R.id.btnSmoothMinus), findViewById(R.id.btnSmoothPlus)
        )

        val fillCheck = findViewById<CheckBox>(R.id.checkFillRainbow)
        val stepSeek = findViewById<SeekBar>(R.id.seekStep)
        val stepScaleLabels = findViewById<View>(R.id.stepScaleLabels)
        val btnStepMinus = findViewById<Button>(R.id.btnStepMinus)
        val btnStepPlus = findViewById<Button>(R.id.btnStepPlus)
        val txtStepValue = findViewById<View>(R.id.txtStepValue)
        fillCheck.setOnCheckedChangeListener { _, checked ->
            val visibility = if (checked) View.GONE else View.VISIBLE
            stepSeek.visibility = visibility
            stepScaleLabels.visibility = visibility
            btnStepMinus.visibility = visibility
            btnStepPlus.visibility = visibility
            txtStepValue.visibility = visibility

            if (!applyingSavedSettings) send("fillRainbow:${if (checked) 1 else 0};")
        }

        findViewById<CheckBox>(R.id.checkMirror).setOnCheckedChangeListener { _, checked ->
            if (!applyingSavedSettings) send("mirror:${if (checked) 1 else 0};")
        }

        val radioGroup = findViewById<RadioGroup>(R.id.radioSmoothMode)
        val fillContainer = findViewById<View>(R.id.fillRainbowContainer)
        val smoothContainer = findViewById<View>(R.id.smoothContainer)
        radioGroup.setOnCheckedChangeListener { _, checkedId ->
            val smoothMode = checkedId == R.id.radioSmooth
            fillContainer.visibility = if (smoothMode) View.VISIBLE else View.GONE
            smoothContainer.visibility = if (smoothMode) View.VISIBLE else View.GONE
            if (!applyingSavedSettings) send("Rsmooth:${if (smoothMode) 1 else 0};")
        }

        // Подписываемся до запроса количества слотов, чтобы не пропустить настройки первого сохранения.
        BleManager.setRainbowSettingsListener(savedSettingsListener)
        com.example.led_app.SavedSlotsUi.install(this, R.id.effect3Root, 3)
    }

    private fun applySavedSettings(values: List<Int>) {
        if (values.size != 10) return
        applyingSavedSettings = true
        try {
            val brightMin = values[0].coerceIn(0, 255)
            val brightMax = values[1].coerceIn(brightMin, 255)
            val saturationMin = values[2].coerceIn(0, 255)
            val saturationMax = values[3].coerceIn(saturationMin, 255)
            findViewById<RangeSlider>(R.id.sliderBrightness).values = listOf(brightMin.toFloat(), brightMax.toFloat())
            findViewById<RangeSlider>(R.id.sliderSaturation).values = listOf(saturationMin.toFloat(), saturationMax.toFloat())

            findViewById<SeekBar>(R.id.seekSpeed).progress = values[4].coerceIn(0, findViewById<SeekBar>(R.id.seekSpeed).max)
            findViewById<SeekBar>(R.id.seekSmooth).progress = values[5].coerceIn(0, findViewById<SeekBar>(R.id.seekSmooth).max)
            findViewById<SeekBar>(R.id.seekStep).progress = values[6].coerceIn(0, findViewById<SeekBar>(R.id.seekStep).max)

            findViewById<CheckBox>(R.id.checkFillRainbow).isChecked = values[7] != 0
            findViewById<CheckBox>(R.id.checkMirror).isChecked = values[8] != 0
            findViewById<RadioGroup>(R.id.radioSmoothMode).check(
                if (values[9] != 0) R.id.radioSmooth else R.id.radioLine
            )
        } finally {
            applyingSavedSettings = false
        }
    }

    override fun onDestroy() {
        BleManager.clearRainbowSettingsListener(savedSettingsListener)
        super.onDestroy()
    }

    private fun setupRangeSlider(
        slider: RangeSlider,
        valueView: TextView,
        command: String,
        minusButton: Button,
        plusButton: Button
    ) {
        slider.values = listOf(0f, 255f)
        var lastChangedThumb = 1
        var previousMin = slider.values[0]
        var previousMax = slider.values[1]
        valueView.text = formatRange(previousMin, previousMax)

        slider.addOnChangeListener { rangeSlider, _, fromUser ->
            val values = rangeSlider.values
            val minValue = values[0]
            val maxValue = values[1]
            if (fromUser) {
                if (minValue != previousMin) lastChangedThumb = 0
                else if (maxValue != previousMax) lastChangedThumb = 1
            }
            previousMin = minValue
            previousMax = maxValue
            valueView.text = formatRange(minValue, maxValue)
            if (fromUser) send("$command:${minValue.roundToInt()}&${maxValue.roundToInt()};")
        }

        fun changeSelectedThumb(deltaPercent: Int) {
            val values = slider.values
            val minValue = values[0]
            val maxValue = values[1]
            val updated = if (lastChangedThumb == 0) {
                val currentPercent = (minValue * 100f / 255f).roundToInt()
                val nextPercent = (currentPercent + deltaPercent).coerceIn(0, 100)
                val nextValue = (nextPercent * 255f / 100f).roundToInt().toFloat().coerceIn(0f, maxValue)
                listOf(nextValue, maxValue)
            } else {
                val currentPercent = (maxValue * 100f / 255f).roundToInt()
                val nextPercent = (currentPercent + deltaPercent).coerceIn(0, 100)
                val nextValue = (nextPercent * 255f / 100f).roundToInt().toFloat().coerceIn(minValue, 255f)
                listOf(minValue, nextValue)
            }
            if (updated != values) {
                slider.values = updated
                send("$command:${updated[0].roundToInt()}&${updated[1].roundToInt()};")
            }
        }

        // Яркость и насыщенность отображаются в процентах: одно нажатие меняет на 1 процентный пункт.
        minusButton.setOnClickListener { changeSelectedThumb(-1) }
        plusButton.setOnClickListener { changeSelectedThumb(1) }
    }

    private fun formatRange(minValue: Float, maxValue: Float): String {
        val minPercent = (minValue * 100f / 255f).roundToInt()
        val maxPercent = (maxValue * 100f / 255f).roundToInt()
        return "от $minPercent% до $maxPercent%"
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
            val updated = (seekBar.progress + delta).coerceIn(0, seekBar.max)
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

    override fun onStart() {
        super.onStart()
        BleManager.onActivityStarted(this)
        EffectBleReconnect.onStart(this, 3)
    }

    override fun onStop() {
        EffectBleReconnect.onStop(this)
        BleManager.onActivityStopped()
        super.onStop()
    }
}
