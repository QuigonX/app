package com.example.led_app

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.animation.DecelerateInterpolator
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.text.Editable
import android.text.TextWatcher
import android.widget.Toast
import android.widget.ListView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

class SettingsActivity : AppCompatActivity() {
    companion object {
        const val EXTRA_ITEM_ID = "settings_item_id"
        private const val REQUEST_BLUETOOTH_PERMISSION = 100
        private const val SCAN_PERIOD = 12_000L
    }

    private var bluetoothAdapter: BluetoothAdapter? = null
    private val currentItemId: String? by lazy { intent.getStringExtra(EXTRA_ITEM_ID) }
    private lateinit var deviceList: ListView
    private lateinit var numLedsInput: EditText
    private lateinit var numLedsActions: android.view.View
    private var updatingNumLedsInput = false
    private val devices = mutableListOf<BluetoothDevice>()
    private val deviceNames = mutableListOf<String>()
    private val baseNames = mutableMapOf<String, String>()
    private lateinit var listAdapter: ArrayAdapter<String>
    private var isScanning = false
    private var swipeStartY = 0f
    private var swipeStartedAtTop = false
    private val handler = Handler(Looper.getMainLooper())
    private val swipeDistance by lazy { 76f * resources.displayMetrics.density }

    private val scanTimeout = Runnable {
        stopBleScan()
    }

    // Ссылка хранится в Activity, чтобы при onStop снять только собственный listener.
    private val connectionStateListener: (Boolean) -> Unit = { connected ->
        if (connected) {
            ensureConnectedDeviceListed()
            requestNumLeds()
        }
        refreshDeviceRows()
    }

    private val numLedsListener: (Int) -> Unit = { value ->
        updatingNumLedsInput = true
        numLedsInput.setText(value.toString())
        numLedsInput.setSelection(numLedsInput.text.length)
        updatingNumLedsInput = false
        numLedsActions.visibility = android.view.View.GONE
    }

    // RX/TX обнаруживаются уже после базового GATT-подключения. Обновляем строку
    // устройства и по этому событию, чтобы не ждать ручного обновления списка.
    private val connectionReadyStatusListener: (String) -> Unit = { message ->
        if (message.startsWith("Подключено! BLE RX:") || message.startsWith("Подключено, но BLE")) {
            ensureConnectedDeviceListed()
            refreshDeviceRows()
        }
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            runOnUiThread {
                try {
                    val device = result.device
                    val address = device.address
                    val index = devices.indexOfFirst { it.address == address }
                    val name = result.scanRecord?.deviceName
                        ?: try { device.name } catch (_: SecurityException) { null }
                    baseNames[address] = name?.takeIf { it.isNotBlank() } ?: baseNames[address] ?: "noname"
                    if (index == -1) devices.add(device) else devices[index] = device
                    refreshDeviceRows()
                } catch (_: SecurityException) {
                    Toast.makeText(this@SettingsActivity, "Нет разрешения Bluetooth", Toast.LENGTH_SHORT).show()
                }
            }
        }

        override fun onScanFailed(errorCode: Int) {
            runOnUiThread {
                handler.removeCallbacks(scanTimeout)
                isScanning = false
                Toast.makeText(this@SettingsActivity, "Ошибка сканирования: $errorCode", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        val rootLayout = findViewById<android.view.View>(R.id.rootLayout)
        val basePaddingLeft = rootLayout.paddingLeft
        val basePaddingTop = rootLayout.paddingTop
        val basePaddingRight = rootLayout.paddingRight
        val basePaddingBottom = rootLayout.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(rootLayout) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            view.setPadding(
                basePaddingLeft + bars.left,
                basePaddingTop + bars.top,
                basePaddingRight + bars.right,
                basePaddingBottom + maxOf(bars.bottom, ime.bottom)
            )
            insets
        }
        ViewCompat.requestApplyInsets(rootLayout)

        deviceList = findViewById(R.id.listDevices)
        numLedsInput = findViewById(R.id.etNumLeds)
        numLedsActions = findViewById(R.id.numLedsActions)
        findViewById<Button>(R.id.btnClearSaves).setOnClickListener { showClearSavesDialog() }
        findViewById<Button>(R.id.btnNumLedsOk).setOnClickListener {
            val value = numLedsInput.text.toString().toIntOrNull()
            if (value == null || value !in 1..5000) {
                numLedsInput.error = "Введите число от 1 до 5000"
            } else if (BleManager.sendCommand(this, "setNumleds:$value;")) {
                numLedsActions.visibility = android.view.View.GONE
                Toast.makeText(this, "Количество сохранено. ESP32 перезагрузится.", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "Нет BLE-соединения", Toast.LENGTH_SHORT).show()
            }
        }
        findViewById<Button>(R.id.btnNumLedsCancel).setOnClickListener {
            BleManager.sendCommand(this, "getNumleds:;")
            numLedsActions.visibility = android.view.View.GONE
        }
        numLedsInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (!updatingNumLedsInput) numLedsActions.visibility = android.view.View.VISIBLE
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })
        bluetoothAdapter = (getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter

        if (bluetoothAdapter == null) {
            Toast.makeText(this, "Bluetooth не поддерживается", Toast.LENGTH_SHORT).show()
            return
        }
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)) {
            Toast.makeText(this, "BLE не поддерживается телефоном", Toast.LENGTH_SHORT).show()
            return
        }

        listAdapter = ArrayAdapter(this, R.layout.item_ble_device, R.id.txtBleDevice, deviceNames)
        deviceList.adapter = listAdapter
        deviceList.setOnItemClickListener { _, _, position, _ ->
            if (position in devices.indices) onDeviceClicked(devices[position])
        }
        deviceList.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    deviceList.animate().cancel()
                    swipeStartY = event.y
                    swipeStartedAtTop = isDeviceListAtTop()
                }
                MotionEvent.ACTION_MOVE -> {
                    val pulledDown = event.y - swipeStartY
                    if (swipeStartedAtTop && pulledDown > 0f) {
                        deviceList.translationY = (pulledDown * 0.42f)
                            .coerceAtMost(34f * resources.displayMetrics.density)
                    }
                }
                MotionEvent.ACTION_UP -> {
                    val pulledDown = event.y - swipeStartY
                    if (swipeStartedAtTop && pulledDown >= swipeDistance) checkPermissionsAndScan()
                    animateScreenBack()
                    swipeStartedAtTop = false
                }
                MotionEvent.ACTION_CANCEL -> {
                    animateScreenBack()
                    swipeStartedAtTop = false
                }
            }
            false
        }

        checkPermissionsAndScan()
    }

    override fun onStart() {
        super.onStart()
        BleManager.onActivityStarted(this)
        BleManager.setStatusListener(connectionReadyStatusListener)
        BleManager.setConnectionListener(connectionStateListener)
        BleManager.setNumLedsListener(numLedsListener)
        reconnectSavedDeviceForCurrentItem()
        ensureConnectedDeviceListed()
        refreshDeviceRows()
    }

    override fun onResume() {
        super.onResume()
        ensureConnectedDeviceListed()
        refreshDeviceRows()
    }

    override fun onStop() {
        stopBleScan()
        BleManager.clearStatusListener(connectionReadyStatusListener)
        BleManager.clearConnectionListener(connectionStateListener)
        BleManager.clearNumLedsListener(numLedsListener)
        BleManager.onActivityStopped()
        super.onStop()
    }

    /** Восстанавливает устройство, назначенное текущему элементу главного экрана. */
    private fun reconnectSavedDeviceForCurrentItem() {
        val itemId = currentItemId ?: return
        val address = BleManager.savedDeviceAddressForItem(this, itemId) ?: return
        if (BleManager.isConnectedTo(address) || BleManager.isConnectingTo(address)) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) return
        if (!BleManager.connectSavedDeviceForItem(this, itemId)) {
            Toast.makeText(this, "Не удалось восстановить подключение к $address", Toast.LENGTH_SHORT).show()
        }
    }

    private fun requestNumLeds() {
        if (!BleManager.isConnected) return
        BleManager.sendCommand(this, "getNumleds:;")
    }

    private fun showClearSavesDialog() {
        AlertDialog.Builder(this)
            .setMessage("Удалить все сохранения эффектов?")
            .setPositiveButton("ОК") {
                _, _ -> BleManager.sendCommand(this, "clearSaves:;")
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun requiredPermissions(): Array<String> = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && applicationInfo.targetSdkVersion >= Build.VERSION_CODES.S ->
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ->
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        else -> emptyArray()
    }

    private fun hasBluetoothPermissions(): Boolean = requiredPermissions().all {
        ActivityCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
    }

    private fun checkPermissionsAndScan() {
        if (hasBluetoothPermissions()) startBleScan()
        else ActivityCompat.requestPermissions(this, requiredPermissions(), REQUEST_BLUETOOTH_PERMISSION)
    }

    @Deprecated("Deprecated in Android API; permission result is still delivered through this callback")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_BLUETOOTH_PERMISSION) {
            if (hasBluetoothPermissions()) {
                reconnectSavedDeviceForCurrentItem()
                startBleScan()
            } else Toast.makeText(this, "Необходимо разрешение Bluetooth", Toast.LENGTH_SHORT).show()
        }
    }

    private fun startBleScan() {
        if (!hasBluetoothPermissions()) {
            checkPermissionsAndScan()
            return
        }

        val adapter = bluetoothAdapter
        if (adapter == null) {
            Toast.makeText(this, "Bluetooth недоступен", Toast.LENGTH_SHORT).show()
            return
        }

        try {
            if (!adapter.isEnabled) {
                Toast.makeText(this, "Включите Bluetooth на телефоне", Toast.LENGTH_SHORT).show()
                return
            }
            val scanner = adapter.bluetoothLeScanner
            if (scanner == null) {
                Toast.makeText(this, "BLE-сканер недоступен", Toast.LENGTH_SHORT).show()
                return
            }

            stopBleScan()
            keepConnectedDeviceInList()
            refreshDeviceRows()
            scanner.startScan(scanCallback)
            isScanning = true
            handler.postDelayed(scanTimeout, SCAN_PERIOD)
        } catch (_: SecurityException) {
            Toast.makeText(this, "Нет разрешения на Bluetooth", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Ошибка сканирования: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun ensureConnectedDeviceListed() {
        if (!BleManager.isConnected) return
        val address = BleManager.currentDeviceAddress() ?: return
        if (devices.any { it.address.equals(address, ignoreCase = true) }) return
        val device = try { bluetoothAdapter?.getRemoteDevice(address) } catch (_: Exception) { null } ?: return
        devices.add(0, device)
        baseNames[address] = try {
            device.name?.takeIf { it.isNotBlank() } ?: "noname"
        } catch (_: SecurityException) { "noname" }
    }

    private fun keepConnectedDeviceInList() {
        val connectedAddress = if (BleManager.isConnected) BleManager.currentDeviceAddress() else null
        val existingIndex = connectedAddress?.let { address -> devices.indexOfFirst { it.address == address } } ?: -1
        val keepDevice = when {
            existingIndex >= 0 -> devices[existingIndex]
            connectedAddress != null -> try { bluetoothAdapter?.getRemoteDevice(connectedAddress) } catch (_: Exception) { null }
            else -> null
        }
        val keepName = if (existingIndex >= 0) connectedAddress?.let { baseNames[it] } else null
        devices.clear()
        baseNames.clear()
        if (keepDevice != null) {
            devices.add(keepDevice)
            baseNames[keepDevice.address] = keepName ?: try {
                keepDevice.name?.takeIf { it.isNotBlank() } ?: "noname"
            } catch (_: SecurityException) { "noname" }
        }
    }

    private fun stopBleScan() {
        handler.removeCallbacks(scanTimeout)
        try {
            if (isScanning) bluetoothAdapter?.bluetoothLeScanner?.stopScan(scanCallback)
        } catch (_: SecurityException) {
            // Разрешение могло быть отозвано во время сканирования.
        } catch (_: Exception) {
            // Ошибка остановки сканирования не мешает дальнейшей работе экрана.
        }
        isScanning = false
    }

    private fun onDeviceClicked(device: BluetoothDevice) {
        if (!hasBluetoothPermissions()) {
            checkPermissionsAndScan()
            return
        }
        when {
            BleManager.isConnectedTo(device.address) -> {
                stopBleScan()
                BleManager.disconnect()
            }
            BleManager.isConnectingTo(device.address) -> {
                BleManager.disconnect()
            }
            else -> connectToDevice(device)
        }
        refreshDeviceRows()
    }

    private fun connectToDevice(device: BluetoothDevice) {
        if (!hasBluetoothPermissions()) {
            checkPermissionsAndScan()
            return
        }
        stopBleScan()
        if (!BleManager.connect(this, device, currentItemId)) {
            Toast.makeText(this, "Не удалось начать подключение", Toast.LENGTH_SHORT).show()
        }
        ensureConnectedDeviceListed()
        refreshDeviceRows()
    }

    private fun refreshDeviceRows() {
        if (!::listAdapter.isInitialized) return
        deviceNames.clear()
        devices.forEach { device ->
            val address = try { device.address } catch (_: SecurityException) { return@forEach }
            val name = baseNames[address] ?: "noname"
            val state = when {
                BleManager.isConnectedTo(address) -> "Подключено"
                BleManager.isConnectingTo(address) -> "Подключение..."
                else -> ""
            }
            deviceNames.add("$name\n$address\n$state")
        }
        listAdapter.notifyDataSetChanged()
    }

    private fun animateScreenBack() {
        deviceList.animate().translationY(0f).setDuration(220L)
            .setInterpolator(DecelerateInterpolator()).start()
    }

    private fun isDeviceListAtTop(): Boolean = deviceList.firstVisiblePosition == 0 &&
            (deviceList.childCount == 0 || deviceList.getChildAt(0).top >= deviceList.paddingTop)

}
