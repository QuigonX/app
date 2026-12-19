package com.example.led_app.effects

import com.example.led_app.EffectBleReconnect

import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.ImageButton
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

class Effect5Activity : AppCompatActivity() {
    private var applyingSavedSettings = false
    private val savedSettingsListener: (String, List<Int>) -> Unit = { name, values ->
        if (name == "flickerSettings") applySavedSettings(values)
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.effect5)

        val effectScroll = findViewById<ScrollView>(R.id.effect5Scroll)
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
            findViewById(R.id.seekColorChange), findViewById(R.id.txtColorChangeValue), "amntColChng",
            findViewById(R.id.btnColorChangeMinus), findViewById(R.id.btnColorChangePlus), "%"
        )
        setupSeekBar(
            findViewById(R.id.seekColorOff), findViewById(R.id.txtColorOffValue), "amntColOff",
            findViewById(R.id.btnColorOffMinus), findViewById(R.id.btnColorOffPlus), "%"
        )
        setupSeekBar(
            findViewById(R.id.seekSmoothFade), findViewById(R.id.txtSmoothFadeValue), "smFade",
            findViewById(R.id.btnSmoothFadeMinus), findViewById(R.id.btnSmoothFadePlus)
        )
        setupSeekBar(
            findViewById(R.id.seekSpeed2), findViewById(R.id.txtSpeed2Value), "speed2",
            findViewById(R.id.btnSpeed2Minus), findViewById(R.id.btnSpeed2Plus)
        )
        BleManager.setEffectSettingsListener(savedSettingsListener)
        com.example.led_app.SavedSlotsUi.install(this, R.id.effect5Root, 5)
    }

    private fun applySavedSettings(values: List<Int>) {
        if (values.size != 9) return
        applyingSavedSettings = true
        try {
            applyRange(R.id.sliderBrightness, values[0], values[1])
            applyRange(R.id.sliderSaturation, values[2], values[3])
            findViewById<SeekBar>(R.id.seekSpeed).progress = values[4].coerceIn(0, 1000)
            findViewById<SeekBar>(R.id.seekColorChange).progress = values[5].coerceIn(0, 100)
            findViewById<SeekBar>(R.id.seekColorOff).progress = values[6].coerceIn(0, 100)
            findViewById<SeekBar>(R.id.seekSmoothFade).progress = values[7].coerceIn(0, 127)
            findViewById<SeekBar>(R.id.seekSpeed2).progress = values[8].coerceIn(0, 1000)
        } finally { applyingSavedSettings = false }
    }

    private fun applyRange(id: Int, min: Int, max: Int) {
        val low = min.coerceIn(0, 255)
        findViewById<RangeSlider>(id).values = listOf(low.toFloat(), max.coerceIn(low, 255).toFloat())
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
        plusButton: Button,
        suffix: String = ""
    ) {
        valueView.text = "${seekBar.progress}$suffix"
        seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                valueView.text = "$progress$suffix"
                if (fromUser) send("$command:$progress;")
            }

            override fun onStartTrackingTouch(bar: SeekBar) = Unit
            override fun onStopTrackingTouch(bar: SeekBar) = Unit
        })

        fun changeProgress(delta: Int) {
            val updated = (seekBar.progress + delta).coerceIn(0, seekBar.max)
            if (updated != seekBar.progress) {
                seekBar.progress = updated
                valueView.text = "$updated$suffix"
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
        super.onDestroy()
    }

    override fun onStart() {
        super.onStart()
        BleManager.onActivityStarted(this)
        EffectBleReconnect.onStart(this, 5)
    }

    override fun onStop() {
        EffectBleReconnect.onStop(this)
        BleManager.onActivityStopped()
        super.onStop()
    }
}
