package com.example.led_app.effects

import com.example.led_app.EffectBleReconnect

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.os.Bundle
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.CheckBox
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
import kotlin.math.abs
import kotlin.math.roundToInt

class Effect9Activity : AppCompatActivity() {
    private var applyingSavedSettings = false
    private val savedSettingsListener: (String, List<Int>) -> Unit = { name, values ->
        if (name == "flameSettings") applySavedSettings(values)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.effect9)
        val effectScroll = findViewById<ScrollView>(R.id.effect9Scroll)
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

        setupRangeSlider(findViewById(R.id.sliderBrightness), findViewById(R.id.txtBrightnessRange), "bright",
            findViewById(R.id.btnBrightnessMinus), findViewById(R.id.btnBrightnessPlus))
        setupRangeSlider(findViewById(R.id.sliderSaturation), findViewById(R.id.txtSaturationRange), "saturation",
            findViewById(R.id.btnSaturationMinus), findViewById(R.id.btnSaturationPlus))
        setupSeekBar(findViewById(R.id.seekSpeed), findViewById(R.id.txtSpeedValue), "speed",
            findViewById(R.id.btnSpeedMinus), findViewById(R.id.btnSpeedPlus))
        setupSeekBar(findViewById(R.id.seekSpeedFlame), findViewById(R.id.txtSpeedFlameValue), "speedFlame",
            findViewById(R.id.btnSpeedFlameMinus), findViewById(R.id.btnSpeedFlamePlus))

        findViewById<SpectrumMarkersView>(R.id.spectrumMarkersView).onColorsChanged = { first, second ->
            send("colFlame:$first&$second;")
        }
        findViewById<CheckBox>(R.id.checkReverse).setOnCheckedChangeListener { _, checked ->
            if (!applyingSavedSettings) send("reverse:${if (checked) 1 else 0};")
        }
        findViewById<CheckBox>(R.id.checkMirror).setOnCheckedChangeListener { _, checked ->
            if (!applyingSavedSettings) send("mirror:${if (checked) 1 else 0};")
        }

        BleManager.setEffectSettingsListener(savedSettingsListener)
        com.example.led_app.SavedSlotsUi.install(this, R.id.effect9Root, 9)
    }

    private fun applySavedSettings(values: List<Int>) {
        if (values.size != 10) return
        applyingSavedSettings = true
        try {
            applyRange(R.id.sliderBrightness, values[0], values[1])
            applyRange(R.id.sliderSaturation, values[2], values[3])
            findViewById<SeekBar>(R.id.seekSpeed).progress = values[4].coerceIn(0, 1000)
            findViewById<SeekBar>(R.id.seekSpeedFlame).progress = values[5].coerceIn(0, 255)
            findViewById<SpectrumMarkersView>(R.id.spectrumMarkersView).setColors(values[6], values[7])
            findViewById<CheckBox>(R.id.checkReverse).isChecked = values[8] != 0
            findViewById<CheckBox>(R.id.checkMirror).isChecked = values[9] != 0
        } finally { applyingSavedSettings = false }
    }

    private fun applyRange(id: Int, min: Int, max: Int) {
        val low = min.coerceIn(0, 255)
        findViewById<RangeSlider>(id).values = listOf(low.toFloat(), max.coerceIn(low, 255).toFloat())
    }

    private fun setupRangeSlider(slider: RangeSlider, valueView: TextView, command: String, minus: Button, plus: Button) {
        slider.values = listOf(0f, 255f)
        var lastThumb = 1
        var oldMin = slider.values[0]
        var oldMax = slider.values[1]
        valueView.text = formatRange(oldMin, oldMax)
        slider.addOnChangeListener { view, _, fromUser ->
            val values = view.values
            if (fromUser) {
                if (values[0] != oldMin) lastThumb = 0 else if (values[1] != oldMax) lastThumb = 1
            }
            oldMin = values[0]
            oldMax = values[1]
            valueView.text = formatRange(oldMin, oldMax)
            if (fromUser) send("$command:${oldMin.roundToInt()}&${oldMax.roundToInt()};")
        }
        fun change(delta: Int) {
            val values = slider.values
            val minValue = values[0]
            val maxValue = values[1]
            val current = if (lastThumb == 0) minValue else maxValue
            val percent = (current * 100f / 255f).roundToInt()
            val next = ((percent + delta).coerceIn(0, 100) * 255f / 100f).roundToInt().toFloat()
            val updated = if (lastThumb == 0) listOf(next.coerceIn(0f, maxValue), maxValue)
            else listOf(minValue, next.coerceIn(minValue, 255f))
            if (updated != values) {
                slider.values = updated
                send("$command:${updated[0].roundToInt()}&${updated[1].roundToInt()};")
            }
        }
        minus.setOnClickListener { change(-1) }
        plus.setOnClickListener { change(1) }
    }

    private fun formatRange(min: Float, max: Float) = "от ${(min * 100f / 255f).roundToInt()}% до ${(max * 100f / 255f).roundToInt()}%"

    private fun setupSeekBar(seek: SeekBar, value: TextView, command: String, minus: Button, plus: Button) {
        value.text = seek.progress.toString()
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                value.text = progress.toString()
                if (fromUser) send("$command:$progress;")
            }
            override fun onStartTrackingTouch(bar: SeekBar) = Unit
            override fun onStopTrackingTouch(bar: SeekBar) = Unit
        })
        fun change(delta: Int) {
            val next = (seek.progress + delta).coerceIn(0, seek.max)
            if (next != seek.progress) {
                seek.progress = next
                send("$command:$next;")
            }
        }
        minus.setOnClickListener { change(-1) }
        plus.setOnClickListener { change(1) }
    }

    private fun send(command: String) { BleManager.sendCommand(this, command) }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

    override fun onDestroy() {
        BleManager.clearEffectSettingsListener(savedSettingsListener)
        super.onDestroy()
    }

    override fun onStart() {
        super.onStart()
        BleManager.onActivityStarted(this)
        EffectBleReconnect.onStart(this, 9)
    }

    override fun onStop() {
        EffectBleReconnect.onStop(this)
        BleManager.onActivityStopped()
        super.onStop()
    }
}

/** Полноспектральная шкала с двумя перетаскиваемыми маркерами оттенка 0..255. */
class SpectrumMarkersView @JvmOverloads constructor(
    context: android.content.Context,
    attrs: android.util.AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {
    var onColorsChanged: ((Int, Int) -> Unit)? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val flagPath = Path()
    private var first = 0
    private var second = 255
    private var active = 0
    private var barLeft = 0f
    private var barRight = 0f
    private var barTop = 0f
    private var barBottom = 0f
    private var lastSendAt = 0L
    private val density get() = resources.displayMetrics.density
    private fun dp(v: Float) = v * density
    private val spectrum = intArrayOf(
        Color.RED, Color.YELLOW, Color.GREEN, Color.CYAN, Color.BLUE, Color.MAGENTA, Color.RED
    )

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return
        val flagW = dp(18f)
        barLeft = flagW / 2f
        barRight = width - flagW / 2f
        barTop = dp(8f)
        barBottom = barTop + dp(34f)
        paint.style = Paint.Style.FILL
        paint.shader = LinearGradient(barLeft, barTop, barRight, barTop, spectrum, null, Shader.TileMode.CLAMP)
        canvas.drawRect(barLeft, barTop, barRight, barBottom, paint)
        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(1f)
        paint.color = 0x66000000
        canvas.drawRect(barLeft, barTop, barRight, barBottom, paint)
        paint.style = Paint.Style.FILL
        drawFlag(canvas, first, 0)
        drawFlag(canvas, second, 1)
    }

    private fun drawFlag(canvas: Canvas, hue: Int, marker: Int) {
        val x = hueToX(hue)
        val flagW = dp(18f)
        val selected = marker == active
        val flagH = dp(if (selected) 36f else 24f)
        val shoulder = flagH / 3f
        val top = barBottom - dp(1f)
        flagPath.reset()
        flagPath.moveTo(x, top)
        flagPath.lineTo(x + flagW / 2f, top + shoulder)
        flagPath.lineTo(x + flagW / 2f, top + flagH)
        flagPath.lineTo(x - flagW / 2f, top + flagH)
        flagPath.lineTo(x - flagW / 2f, top + shoulder)
        flagPath.close()
        val hsv = floatArrayOf(hue * 360f / 255f, 1f, 1f)
        paint.color = Color.HSVToColor(hsv)
        canvas.drawPath(flagPath, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(if (selected) 2f else 1f)
        paint.color = Color.WHITE
        canvas.drawPath(flagPath, paint)
        paint.style = Paint.Style.FILL
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (event.y < barTop - dp(4f) || event.y > barBottom + dp(45f)) return false
                val x1 = hueToX(first)
                val x2 = hueToX(second)
                active = if (abs(event.x - x1) <= abs(event.x - x2)) 0 else 1
                parent?.requestDisallowInterceptTouchEvent(true)
                updateFromX(event.x, true)
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> { updateFromX(event.x, true); return true }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                updateFromX(event.x, false)
                sendColors()
                parent?.requestDisallowInterceptTouchEvent(false)
                performClick()
                return true
            }
        }
        return true
    }

    private fun updateFromX(x: Float, throttle: Boolean) {
        val value = xToHue(x)
        if (active == 0) first = value else second = value
        invalidate()
        val now = SystemClock.elapsedRealtime()
        if (!throttle || now - lastSendAt >= 100L) sendColors().also { lastSendAt = now }
    }

    fun setColors(firstValue: Int, secondValue: Int) {
        first = firstValue.coerceIn(0, 255)
        second = secondValue.coerceIn(0, 255)
        invalidate()
    }

    private fun sendColors() { onColorsChanged?.invoke(minOf(first, second), maxOf(first, second)) }
    private fun hueToX(value: Int) = barLeft + (barRight - barLeft) * value / 255f
    private fun xToHue(x: Float) = (((x - barLeft) / (barRight - barLeft).coerceAtLeast(1f)) * 255f).roundToInt().coerceIn(0, 255)
    override fun performClick(): Boolean { super.performClick(); return true }
}
