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
import android.widget.ImageButton
import android.widget.SeekBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.example.led_app.BleManager
import com.example.led_app.HuePickerView
import com.example.led_app.R
import com.example.led_app.SaturationValuePickerView
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

private const val GRADIENT_PREFS = "effect2_noise_gradient"
private const val GRADIENT_KEY_STOPS = "color_stops"
private const val MAX_COLOR_STOPS = 14

data class GradientColorStop(
    val id: Long,
    var position: Int,
    var color: Int
)

class Effect2Activity : AppCompatActivity() {
    private var applyingSavedSettings = false
    private val savedSettingsListener: (List<Int>) -> Unit = { values -> applySavedNoiseSettings(values) }
    private val stops = mutableListOf<GradientColorStop>()
    private var selectedStopId = 1L
    private var nextStopId = 3L
    private var lastPaletteSendTime = 0L

    private lateinit var gradientView: GradientStopsView
    private lateinit var addButton: Button
    private lateinit var deleteButton: Button
    private lateinit var editButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.effect2)

        val effectScroll = findViewById<ScrollView>(R.id.effect2Scroll)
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
        gradientView = findViewById(R.id.gradientStopsView)
        addButton = findViewById(R.id.btnAddColor)
        deleteButton = findViewById(R.id.btnDeleteColor)
        editButton = findViewById(R.id.btnEditColor)

        loadStops()
        selectedStopId = savedInstanceState?.getLong(STATE_SELECTED_STOP, stops.first().id)
            ?.takeIf { id -> stops.any { it.id == id } } ?: stops.first().id
        nextStopId = (stops.maxOfOrNull { it.id } ?: 0L) + 1L
        gradientView.onStopSelected = { id ->
            selectedStopId = id
            updateGradientUi()
        }
        gradientView.onStopMoved = { id, position ->
            val stop = stops.firstOrNull { it.id == id }
            if (stop != null) {
                stop.position = findFreePosition(position, id)
                stops.sortBy { it.position }
                saveStops()
                updateGradientUi()
                sendPaletteToEsp32(force = false)
            }
        }
        gradientView.onStopMoveFinished = { sendPaletteToEsp32() }
        addButton.setOnClickListener { addColorStop() }
        deleteButton.setOnClickListener { deleteSelectedStop() }
        editButton.setOnClickListener { editSelectedColor() }

        setupPercentSeekBar(
            findViewById(R.id.seekBrightnessOne), findViewById(R.id.txtBrightnessOneValue),
            "brightOne", findViewById(R.id.btnBrightnessOneMinus), findViewById(R.id.btnBrightnessOnePlus)
        )
        setupSeekBar(
            findViewById(R.id.seekNoiseSpeed), findViewById(R.id.txtNoiseSpeedValue),
            "speed", findViewById(R.id.btnNoiseSpeedMinus), findViewById(R.id.btnNoiseSpeedPlus)
        )
        setupSeekBar(
            findViewById(R.id.seekNoiseScale), findViewById(R.id.txtNoiseScaleValue),
            "nScale", findViewById(R.id.btnNoiseScaleMinus), findViewById(R.id.btnNoiseScalePlus)
        )

        updateGradientUi()

        // Подписываемся до запроса списка слотов, чтобы не пропустить настройки первого сохранения.
        BleManager.setNoiseSettingsListener(savedSettingsListener)
        com.example.led_app.SavedSlotsUi.install(this, R.id.effect2Root, 2) { sendPaletteToEsp32() }
    }

    private fun applySavedNoiseSettings(values: List<Int>) {
        if (values.size < 4) return
        val paletteBytes = values[3]
        if (paletteBytes !in 0..64 || paletteBytes % 4 != 0 || values.size != 4 + paletteBytes) return

        applyingSavedSettings = true
        try {
            findViewById<SeekBar>(R.id.seekBrightnessOne).progress = values[0].coerceIn(0, 255)
            findViewById<SeekBar>(R.id.seekNoiseSpeed).progress = values[1].coerceIn(0, 50)
            findViewById<SeekBar>(R.id.seekNoiseScale).progress = values[2].coerceIn(0, 255)

            val points = values.drop(4).chunked(4)
            if (points.size in 2..(MAX_COLOR_STOPS + 2)) {
                stops.clear()
                points.forEachIndexed { index, point ->
                    if (point.size == 4) {
                        stops += GradientColorStop(
                            id = index + 1L,
                            position = point[0].coerceIn(0, 255),
                            color = Color.rgb(point[1].coerceIn(0, 255), point[2].coerceIn(0, 255), point[3].coerceIn(0, 255))
                        )
                    }
                }
                stops.sortBy { it.position }
                if (stops.size >= 2) {
                    selectedStopId = stops.first().id
                    nextStopId = (stops.maxOfOrNull { it.id } ?: 0L) + 1L
                    saveStops()
                    updateGradientUi()
                }
            }
        } finally {
            applyingSavedSettings = false
        }
    }

    override fun onDestroy() {
        BleManager.clearNoiseSettingsListener(savedSettingsListener)
        super.onDestroy()
    }

    private fun loadStops() {
        stops.clear()
        val raw = getSharedPreferences(GRADIENT_PREFS, MODE_PRIVATE).getString(GRADIENT_KEY_STOPS, null)
        if (!raw.isNullOrBlank()) {
            runCatching {
                val array = JSONArray(raw)
                for (i in 0 until array.length()) {
                    val item = array.getJSONObject(i)
                    stops += GradientColorStop(
                        item.getLong("id"),
                        item.getInt("position").coerceIn(0, 255),
                        item.getInt("color")
                    )
                }
            }.onFailure { stops.clear() }
        }
        if (stops.size !in 2..(MAX_COLOR_STOPS + 2)) {
            stops.clear()
            stops += GradientColorStop(1L, 0, Color.BLACK)
            stops += GradientColorStop(2L, 255, Color.WHITE)
            saveStops()
        }
        stops.sortBy { it.position }
    }

    private fun saveStops() {
        val array = JSONArray()
        stops.sortedBy { it.position }.forEach { stop ->
            array.put(JSONObject().apply {
                put("id", stop.id)
                put("position", stop.position)
                put("color", stop.color)
            })
        }
        getSharedPreferences(GRADIENT_PREFS, MODE_PRIVATE).edit()
            .putString(GRADIENT_KEY_STOPS, array.toString())
            .apply()
    }

    private fun updateGradientUi() {
        stops.sortBy { it.position }
        gradientView.setStops(stops, selectedStopId)
        addButton.isEnabled = stops.size < MAX_COLOR_STOPS
        deleteButton.isEnabled = stops.size > 2
        editButton.isEnabled = stops.any { it.id == selectedStopId }
        addButton.alpha = if (addButton.isEnabled) 1f else 0.45f
        deleteButton.alpha = if (deleteButton.isEnabled) 1f else 0.45f
        editButton.alpha = if (editButton.isEnabled) 1f else 0.45f
    }

    private fun addColorStop() {
        if (stops.size >= MAX_COLOR_STOPS) {
            Toast.makeText(this, "Можно добавить не более 14 цветов", Toast.LENGTH_SHORT).show()
            return
        }
        val sorted = stops.sortedBy { it.position }
        val gap = sorted.zipWithNext().maxByOrNull { (left, right) -> right.position - left.position }
        if (gap == null || gap.second.position - gap.first.position < 2) {
            Toast.makeText(this, "Нет свободного места для нового флажка", Toast.LENGTH_SHORT).show()
            return
        }

        val left = gap.first
        val right = gap.second
        val position = (left.position + right.position) / 2
        val fraction = (position - left.position).toFloat() / (right.position - left.position).toFloat()
        val color = interpolateColor(left.color, right.color, fraction)
        val newStop = GradientColorStop(nextStopId++, position, color)
        stops += newStop
        selectedStopId = newStop.id
        stops.sortBy { it.position }
        saveStops()
        updateGradientUi()
        sendPaletteToEsp32()
    }

    private fun deleteSelectedStop() {
        if (stops.size <= 2) {
            Toast.makeText(this, "Должно оставаться минимум два цвета", Toast.LENGTH_SHORT).show()
            return
        }
        val selectedIndex = stops.indexOfFirst { it.id == selectedStopId }
        if (selectedIndex < 0) return
        stops.removeAt(selectedIndex)
        selectedStopId = stops[min(selectedIndex, stops.lastIndex)].id
        saveStops()
        updateGradientUi()
        sendPaletteToEsp32()
    }

    private fun editSelectedColor() {
        val stop = stops.firstOrNull { it.id == selectedStopId } ?: return
        showColorPicker(stop.color) { newColor ->
            stop.color = newColor
            saveStops()
            updateGradientUi()
            sendPaletteToEsp32()
        }
    }

    private fun sendPaletteToEsp32(force: Boolean = true) {
        if (!BleManager.isConnected || stops.size < 2) return
        val now = SystemClock.elapsedRealtime()
        if (!force && now - lastPaletteSendTime < 400L) return

        val sorted = stops.sortedBy { it.position }
        val points = ArrayList<Pair<Int, Int>>(MAX_COLOR_STOPS + 2)
        if (sorted.first().position > 0) points += 0 to sorted.first().color
        sorted.forEach { points += it.position to it.color }
        if (sorted.last().position < 255) points += 255 to sorted.last().color

        if (!BleManager.sendCommand(this, "pal0:")) return
        lastPaletteSendTime = now
        points.forEach { (position, color) ->
            val command = "ptPal:$position,${Color.red(color)},${Color.green(color)},${Color.blue(color)}"
            if (!BleManager.sendCommand(this, command)) return
        }
    }

    private fun setupPercentSeekBar(
        seekBar: SeekBar,
        valueView: TextView,
        command: String,
        minusButton: Button,
        plusButton: Button
    ) {
        fun updateLabel(progress: Int) {
            valueView.text = "${(progress * 100f / seekBar.max).roundToInt()}%"
        }

        fun sendValue(progress: Int) {
            BleManager.sendCommand(this, "$command:$progress;")
        }

        updateLabel(seekBar.progress)
        seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                updateLabel(progress)
                if (fromUser && !applyingSavedSettings) sendValue(progress)
            }

            override fun onStartTrackingTouch(bar: SeekBar) = Unit
            override fun onStopTrackingTouch(bar: SeekBar) = Unit
        })

        fun changePercent(delta: Int) {
            val currentPercent = (seekBar.progress * 100f / seekBar.max).roundToInt()
            val nextPercent = (currentPercent + delta).coerceIn(0, 100)
            val updated = (nextPercent * seekBar.max / 100f).roundToInt()
            if (updated != seekBar.progress) {
                seekBar.progress = updated
                sendValue(updated)
            }
        }

        minusButton.setOnClickListener { changePercent(-1) }
        plusButton.setOnClickListener { changePercent(1) }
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
                if (fromUser && !applyingSavedSettings) BleManager.sendCommand(this@Effect2Activity, "$command:$progress;")
            }

            override fun onStartTrackingTouch(bar: SeekBar) = Unit
            override fun onStopTrackingTouch(bar: SeekBar) = Unit
        })

        fun changeValue(delta: Int) {
            val updated = (seekBar.progress + delta).coerceIn(0, seekBar.max)
            if (updated != seekBar.progress) {
                seekBar.progress = updated
                BleManager.sendCommand(this, "$command:$updated;")
            }
        }

        minusButton.setOnClickListener { changeValue(-1) }
        plusButton.setOnClickListener { changeValue(1) }
    }

    private fun showColorPicker(initialColor: Int, onColorSelected: (Int) -> Unit) {
        val hsv = FloatArray(3)
        Color.colorToHSV(initialColor, hsv)
        var hue = (hsv[0] * 255f / 360f).roundToInt().coerceIn(0, 255)
        var saturation = (hsv[1] * 255f).roundToInt().coerceIn(0, 255)
        var brightness = (hsv[2] * 255f).roundToInt().coerceIn(0, 255)

        fun currentColor(): Int = Color.HSVToColor(floatArrayOf(
            hue * 360f / 255f,
            saturation / 255f,
            brightness / 255f
        ))

        val content = layoutInflater.inflate(R.layout.dialog_color_picker, null, false)
        val saturationValuePicker = content.findViewById<SaturationValuePickerView>(R.id.colorPickerSaturationValue)
        val huePicker = content.findViewById<HuePickerView>(R.id.colorPickerHue)
        val hueValue = content.findViewById<TextView>(R.id.txtHueValue)
        val saturationValue = content.findViewById<TextView>(R.id.txtSaturationValue)
        val brightnessValue = content.findViewById<TextView>(R.id.txtBrightnessValue)
        val previousPreview = content.findViewById<View>(R.id.colorPickerPreviousPreview)
        val currentPreview = content.findViewById<View>(R.id.colorPickerCurrentPreview)

        fun setPreview(view: View, color: Int) {
            val background = view.background?.mutate() as? android.graphics.drawable.GradientDrawable ?: return
            background.setColor(color)
            view.background = background
        }
        fun refresh() {
            hueValue.text = hue.toString()
            saturationValue.text = saturation.toString()
            brightnessValue.text = brightness.toString()
            saturationValuePicker.setPickerValues(hue, saturation, brightness)
            huePicker.setHue(hue)
            setPreview(currentPreview, currentColor())
        }

        setPreview(previousPreview, initialColor)
        content.findViewById<Button>(R.id.btnHueMinus).setOnClickListener { hue = (hue - 1).coerceAtLeast(0); refresh() }
        content.findViewById<Button>(R.id.btnHuePlus).setOnClickListener { hue = (hue + 1).coerceAtMost(255); refresh() }
        content.findViewById<Button>(R.id.btnSaturationMinus).setOnClickListener { saturation = (saturation - 1).coerceAtLeast(0); refresh() }
        content.findViewById<Button>(R.id.btnSaturationPlus).setOnClickListener { saturation = (saturation + 1).coerceAtMost(255); refresh() }
        content.findViewById<Button>(R.id.btnBrightnessMinus).setOnClickListener { brightness = (brightness - 1).coerceAtLeast(0); refresh() }
        content.findViewById<Button>(R.id.btnBrightnessPlus).setOnClickListener { brightness = (brightness + 1).coerceAtMost(255); refresh() }
        saturationValuePicker.onValuesChanged = { sat, value ->
            saturation = sat
            brightness = value
            refresh()
        }
        huePicker.onHueChanged = { selectedHue ->
            hue = selectedHue
            refresh()
        }
        refresh()

        AlertDialog.Builder(this)
            .setTitle("Изменить цвет")
            .setView(content)
            .setNegativeButton("Отмена", null)
            .setPositiveButton("ОК") { _, _ -> onColorSelected(currentColor()) }
            .show()
    }

    private fun findFreePosition(target: Int, excludedId: Long): Int {
        val used = stops.asSequence().filter { it.id != excludedId }.map { it.position }.toHashSet()
        val clamped = target.coerceIn(0, 255)
        if (clamped !in used) return clamped
        for (distance in 1..255) {
            val left = clamped - distance
            val right = clamped + distance
            if (left >= 0 && left !in used) return left
            if (right <= 255 && right !in used) return right
        }
        return clamped
    }

    private fun interpolateColor(start: Int, end: Int, fraction: Float): Int {
        fun channel(a: Int, b: Int) = (a + (b - a) * fraction).roundToInt().coerceIn(0, 255)
        return Color.argb(
            channel(Color.alpha(start), Color.alpha(end)),
            channel(Color.red(start), Color.red(end)),
            channel(Color.green(start), Color.green(end)),
            channel(Color.blue(start), Color.blue(end))
        )
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putLong(STATE_SELECTED_STOP, selectedStopId)
        super.onSaveInstanceState(outState)
    }

    override fun onStart() {
        super.onStart()
        BleManager.onActivityStarted(this)
        EffectBleReconnect.onStart(this, 2)
    }

    override fun onStop() {
        EffectBleReconnect.onStop(this)
        BleManager.onActivityStopped()
        super.onStop()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

    companion object {
        private const val STATE_SELECTED_STOP = "selected_gradient_stop"
    }
}

/** Градиентная полоса с перетаскиваемыми цветными флажками. */
class GradientStopsView @JvmOverloads constructor(
    context: android.content.Context,
    attrs: android.util.AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {
    var onStopSelected: ((Long) -> Unit)? = null
    var onStopMoved: ((Long, Int) -> Unit)? = null
    var onStopMoveFinished: (() -> Unit)? = null

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val flagPath = Path()
    private val stops = mutableListOf<GradientColorStop>()
    private var selectedId = -1L
    private var draggingId = -1L
    private var movedDuringGesture = false
    private var leftEdge = 0f
    private var rightEdge = 0f
    private var barTop = 0f
    private var barBottom = 0f
    private val flagWidth get() = dp(18f)
    private val density get() = resources.displayMetrics.density
    private val outline by lazy { ContextCompat.getDrawable(context, R.drawable.gradient_flag_outline) }

    fun setStops(values: List<GradientColorStop>, selectedStopId: Long) {
        stops.clear()
        stops.addAll(values.map { it.copy() }.sortedBy { it.position })
        selectedId = selectedStopId
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0 || stops.isEmpty()) return

        leftEdge = flagWidth / 2f
        rightEdge = width - flagWidth / 2f
        barTop = dp(4.5f)
        barBottom = barTop + dp(42f)

        val sorted = stops.sortedBy { it.position }
        val gradientColors = ArrayList<Int>()
        val gradientPositions = ArrayList<Float>()
        if (sorted.first().position > 0) {
            gradientColors += sorted.first().color
            gradientPositions += 0f
        }
        sorted.forEach { stop ->
            gradientColors += stop.color
            gradientPositions += stop.position / 255f
        }
        if (sorted.last().position < 255) {
            gradientColors += sorted.last().color
            gradientPositions += 1f
        }

        paint.style = Paint.Style.FILL
        paint.shader = if (gradientColors.size > 1) LinearGradient(
            leftEdge, barTop, rightEdge, barTop,
            gradientColors.toIntArray(), gradientPositions.toFloatArray(), Shader.TileMode.CLAMP
        ) else null
        if (gradientColors.size == 1) paint.color = gradientColors.first()
        canvas.drawRect(leftEdge, barTop, rightEdge, barBottom, paint)
        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(0.75f)
        paint.color = 0x66000000
        canvas.drawRect(leftEdge, barTop, rightEdge, barBottom, paint)
        paint.style = Paint.Style.FILL

        sorted.forEach { stop -> drawFlag(canvas, stop) }
    }

    private fun drawFlag(canvas: Canvas, stop: GradientColorStop) {
        val x = positionToX(stop.position)
        val selected = stop.id == selectedId
        val flagHeight = if (selected) dp(36f) else dp(24f)
        val shoulderHeight = flagHeight * (16f / 48f)
        val halfWidth = flagWidth / 2f
        val top = barBottom - dp(0.75f)
        val bottom = top + flagHeight

        flagPath.reset()
        flagPath.moveTo(x, top)
        flagPath.lineTo(x + halfWidth, top + shoulderHeight)
        flagPath.lineTo(x + halfWidth, bottom)
        flagPath.lineTo(x - halfWidth, bottom)
        flagPath.lineTo(x - halfWidth, top + shoulderHeight)
        flagPath.close()

        paint.style = Paint.Style.FILL
        paint.color = stop.color
        canvas.drawPath(flagPath, paint)

        val flagOutline = outline
        if (flagOutline != null) {
            flagOutline.setBounds(
                (x - halfWidth).toInt(), top.toInt(),
                (x + halfWidth).toInt(), bottom.toInt()
            )
            flagOutline.draw(canvas)
        } else {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = dp(1.125f)
            paint.color = Color.WHITE
            canvas.drawPath(flagPath, paint)
            paint.style = Paint.Style.FILL
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (stops.isEmpty()) return false
                val nearest = stops.minByOrNull { abs(positionToX(it.position) - event.x) } ?: return false
                if (abs(positionToX(nearest.position) - event.x) > dp(19f) || event.y < barBottom - dp(6f)) return false
                draggingId = nearest.id
                movedDuringGesture = false
                selectedId = nearest.id
                onStopSelected?.invoke(nearest.id)
                parent?.requestDisallowInterceptTouchEvent(true)
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (draggingId == -1L) return false
                val position = xToPosition(event.x)
                val stop = stops.firstOrNull { it.id == draggingId } ?: return true
                if (stop.position != position) {
                    movedDuringGesture = true
                    stop.position = position
                    stops.sortBy { it.position }
                    invalidate()
                    onStopMoved?.invoke(draggingId, position)
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val wasMoved = movedDuringGesture
                draggingId = -1L
                movedDuringGesture = false
                parent?.requestDisallowInterceptTouchEvent(false)
                if (wasMoved) onStopMoveFinished?.invoke()
                performClick()
                return true
            }
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun positionToX(position: Int): Float = leftEdge + (rightEdge - leftEdge) * (position / 255f)

    private fun xToPosition(x: Float): Int {
        val fraction = ((x - leftEdge) / (rightEdge - leftEdge).coerceAtLeast(1f)).coerceIn(0f, 1f)
        return (fraction * 255f).roundToInt().coerceIn(0, 255)
    }

    private fun dp(value: Float): Float = value * density
}
