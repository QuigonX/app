package com.example.led_app

import android.Manifest
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattConnectionSettings
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.app.ActivityCompat
import java.util.ArrayDeque
import java.util.UUID
import android.util.Log

/** Общая BLE-сессия, доступная из всех Activity приложения. */
object BleManager {
    private val NUS_RX_UUID: UUID = UUID.fromString("6e400002-b5a3-f393-e0a9-e50e24dcca9e")
    private val NUS_TX_UUID: UUID = UUID.fromString("6e400003-b5a3-f393-e0a9-e50e24dcca9e")
    private val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    private const val PREFS_NAME = "ble_connection"
    private const val KEY_ITEM_DEVICE_PREFIX = "device_"

    private var appContext: Context? = null
    private var bluetoothGatt: BluetoothGatt? = null
    private var writeCharacteristic: BluetoothGattCharacteristic? = null
    private var notifyCharacteristicUuid: UUID? = null
    private var notificationsReady = false
    private var savedSlotsListener: ((Int, Int, Int, Int) -> Unit)? = null
    private var currentEffectListener: ((Int, Int, Boolean, Boolean, Int, Int) -> Unit)? = null
    private var favoriteListListener: ((List<Int>) -> Unit)? = null
    private var favoriteTimeListener: ((Int, Int) -> Unit)? = null
    private var favoriteEffectFilterListener: ((Int) -> Unit)? = null
    private var stepSlotsListener: ((Int, Int, Int) -> Unit)? = null
    private var rainbowSettingsListener: ((List<Int>) -> Unit)? = null
    private var noiseSettingsListener: ((List<Int>) -> Unit)? = null
    private var effectSettingsListener: ((String, List<Int>) -> Unit)? = null
    private var numLedsListener: ((Int) -> Unit)? = null
    private val incomingBuffer = StringBuilder()
    private val incomingLock = Any()
    private var writeType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
    private var autoConnectEnabled = false

    @Volatile
    private var connectedAddress: String? = null

    @Volatile
    private var connectingAddress: String? = null

    @Volatile
    private var connectionItemId: String? = null
    private val writeQueue = ArrayDeque<ByteArray>()
    private var writeInProgress = false
    private var connectionListener: ((Boolean) -> Unit)? = null
    private var statusListener: ((String) -> Unit)? = null

    @Volatile
    var isConnected = false
        private set
    private val mainHandler = Handler(Looper.getMainLooper())
    private var startedActivities = 0
    private val backgroundDisconnectRunnable = Runnable {
        if (startedActivities == 0) closeCurrentGatt()
    }

    /** Учитывает видимые Activity: переходы между экранами не разрывают BLE-соединение. */
    fun onActivityStarted(context: Context) {
        mainHandler.removeCallbacks(backgroundDisconnectRunnable)
        startedActivities++
        appContext = context.applicationContext
    }

    /** Когда все экраны приложения скрыты, закрывает текущий GATT-сеанс. */
    fun onActivityStopped() {
        if (startedActivities > 0) startedActivities--
        if (startedActivities == 0) mainHandler.postDelayed(backgroundDisconnectRunnable, 500L)
    }

    fun setSavedSlotsListener(listener: ((Int, Int, Int, Int) -> Unit)?) {
        savedSlotsListener = listener
    }

    fun clearSavedSlotsListener(listener: (Int, Int, Int, Int) -> Unit) {
        if (savedSlotsListener === listener) savedSlotsListener = null
    }

    fun setCurrentEffectListener(listener: ((Int, Int, Boolean, Boolean, Int, Int) -> Unit)?) {
        currentEffectListener = listener
    }

    fun clearCurrentEffectListener(listener: (Int, Int, Boolean, Boolean, Int, Int) -> Unit) {
        if (currentEffectListener === listener) currentEffectListener = null
    }

    fun setFavoriteListListener(listener: ((List<Int>) -> Unit)?) {
        favoriteListListener = listener
    }

    fun clearFavoriteListListener(listener: (List<Int>) -> Unit) {
        if (favoriteListListener === listener) favoriteListListener = null
    }

    fun setFavoriteTimeListener(listener: ((Int, Int) -> Unit)?) {
        favoriteTimeListener = listener
    }

    fun clearFavoriteTimeListener(listener: (Int, Int) -> Unit) {
        if (favoriteTimeListener === listener) favoriteTimeListener = null
    }

    fun setFavoriteEffectFilterListener(listener: ((Int) -> Unit)?) {
        favoriteEffectFilterListener = listener
    }

    fun clearFavoriteEffectFilterListener(listener: (Int) -> Unit) {
        if (favoriteEffectFilterListener === listener) favoriteEffectFilterListener = null
    }

    fun setStepSlotsListener(listener: ((Int, Int, Int) -> Unit)?) {
        stepSlotsListener = listener
    }

    fun clearStepSlotsListener(listener: (Int, Int, Int) -> Unit) {
        if (stepSlotsListener === listener) stepSlotsListener = null
    }

    fun setRainbowSettingsListener(listener: ((List<Int>) -> Unit)?) {
        rainbowSettingsListener = listener
    }

    fun clearRainbowSettingsListener(listener: (List<Int>) -> Unit) {
        if (rainbowSettingsListener === listener) rainbowSettingsListener = null
    }

    fun setNoiseSettingsListener(listener: ((List<Int>) -> Unit)?) {
        noiseSettingsListener = listener
    }

    fun clearNoiseSettingsListener(listener: (List<Int>) -> Unit) {
        if (noiseSettingsListener === listener) noiseSettingsListener = null
    }

    fun setEffectSettingsListener(listener: ((String, List<Int>) -> Unit)?) {
        effectSettingsListener = listener
    }

    fun clearEffectSettingsListener(listener: (String, List<Int>) -> Unit) {
        if (effectSettingsListener === listener) effectSettingsListener = null
    }

    fun setConnectionListener(listener: ((Boolean) -> Unit)?) {
        connectionListener = listener
        listener?.invoke(isConnected)
    }

    /** Сигнал о завершении обнаружения BLE-характеристик, используемый экраном настроек. */
    fun setStatusListener(listener: ((String) -> Unit)?) {
        statusListener = listener
    }

    fun setNumLedsListener(listener: ((Int) -> Unit)?) {
        numLedsListener = listener
    }

    fun clearNumLedsListener(listener: (Int) -> Unit) {
        if (numLedsListener === listener) numLedsListener = null
    }

    fun clearStatusListener(listener: (String) -> Unit) {
        if (statusListener === listener) statusListener = null
    }

    /** Снимает только тот listener, который зарегистрировал вызывающий Activity. */
    fun clearConnectionListener(listener: (Boolean) -> Unit) {
        if (connectionListener === listener) connectionListener = null
    }

    private fun itemDeviceKey(itemId: String) = KEY_ITEM_DEVICE_PREFIX + itemId

    /** Возвращает BLE-адрес, сохранённый именно для выбранного элемента MainActivity. */
    fun savedDeviceAddressForItem(context: Context, itemId: String): String? =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(itemDeviceKey(itemId), null)?.takeIf { it.isNotBlank() }

    /** Удаляет привязку BLE-устройства вместе с элементом MainActivity. */
    fun removeDeviceForItem(context: Context, itemId: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .remove(itemDeviceKey(itemId)).apply()
    }

    /** Подключается к устройству, ранее выбранному для конкретного элемента. */
    fun connectSavedDeviceForItem(context: Context, itemId: String): Boolean {
        val app = context.applicationContext
        appContext = app
        val address = savedDeviceAddressForItem(app, itemId) ?: return false
        if (isConnectedTo(address) || isConnectingTo(address)) {
            connectionItemId = itemId
            return true
        }
        if (!hasConnectPermission(app)) return false
        return try {
            val adapter =
                (app.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
                    ?: return false
            connectInternal(
                app, adapter.getRemoteDevice(address), autoConnect = false, itemId = itemId
            )
        } catch (_: IllegalArgumentException) {
            false
        } catch (_: SecurityException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    /** Ручное подключение из SettingsActivity; успешное соединение привязывается к itemId. */
    fun connect(context: Context, device: BluetoothDevice, itemId: String? = null): Boolean {
        return connectInternal(
            context.applicationContext, device, autoConnect = false, itemId = itemId
        )
    }

    /** MAC-адрес устройства, с которым сейчас открыт GATT-сеанс. */
    fun currentDeviceAddress(): String? {
        if (!isConnected) return null
        connectedAddress?.let { return it }
        val context = appContext ?: return null
        if (!hasConnectPermission(context)) return null
        return try {
            bluetoothGatt?.device?.address
        } catch (_: SecurityException) {
            null
        }
    }

    /** Проверяет подключение именно к выбранному устройству по адресу из события GATT. */
    fun isConnectedTo(address: String): Boolean =
        isConnected && currentDeviceAddress()?.equals(address, ignoreCase = true) == true

    /** Проверяет, устанавливается ли сейчас соединение с выбранным устройством. */
    fun isConnectingTo(address: String): Boolean =
        !isConnected && connectingAddress?.equals(address, ignoreCase = true) == true

    /** Отключает текущий GATT-сеанс, не удаляя привязку устройства к элементу. */
    fun disconnect(): Boolean {
        if (bluetoothGatt == null && connectingAddress == null) return false
        closeCurrentGatt()
        return true
    }

    private fun connectInternal(
        context: Context, device: BluetoothDevice, autoConnect: Boolean, itemId: String?
    ): Boolean {
        if (!hasConnectPermission(context)) return false
        appContext = context
        closeCurrentGatt()
        autoConnectEnabled = autoConnect
        connectionItemId = itemId
        updateConnectionState(false)
        connectingAddress = try {
            device.address
        } catch (_: SecurityException) {
            null
        }

        return try {
            val gatt = if (Build.VERSION.SDK_INT >= 37) {
                val settings =
                    BluetoothGattConnectionSettings.Builder().setAutoConnectEnabled(autoConnect)
                        .setTransport(BluetoothDevice.TRANSPORT_LE).build()
                device.connectGatt(settings, context.mainExecutor, gattCallback)
            } else {
                connectLegacy(context, device, autoConnect)
            }
            synchronized(this) { bluetoothGatt = gatt }
            if (gatt == null) {
                autoConnectEnabled = false
                connectingAddress = null
                connectionItemId = null
            }
            gatt != null
        } catch (_: SecurityException) {
            autoConnectEnabled = false
            connectingAddress = null
            connectionItemId = null
            false
        } catch (_: Exception) {
            autoConnectEnabled = false
            connectingAddress = null
            connectionItemId = null
            false
        }
    }

    @Suppress("DEPRECATION")
    private fun connectLegacy(
        context: Context, device: BluetoothDevice, autoConnect: Boolean
    ): BluetoothGatt? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) return null

        return try {
            device.connectGatt(context, autoConnect, gattCallback, BluetoothDevice.TRANSPORT_LE)
        } catch (e: SecurityException) {
            null
        }
    }

    fun sendCommand(context: Context, command: String): Boolean {
        val app = context.applicationContext
        if (!hasConnectPermission(app)) return false
        val gatt = bluetoothGatt ?: return false
        val framedCommand = if (command.endsWith(";")) command else "$command;"
        synchronized(this) {
            writeQueue.addLast(framedCommand.toByteArray(Charsets.UTF_8))
            if (isConnected) writeNextLocked(gatt)
        }
        return true
    }

    private fun writeNextLocked(gatt: BluetoothGatt) {
        if (writeInProgress || !notificationsReady) return
        val characteristic = writeCharacteristic ?: return
        val data = writeQueue.pollFirst() ?: return
        val context = appContext ?: return
        if (!hasConnectPermission(context)) return
        writeInProgress = true
        try {
            val started = if (Build.VERSION.SDK_INT >= 33) {
//                Log.d("BLE_TX", "Отправка ESP32: ${String(data, Charsets.UTF_8)}")
                gatt.writeCharacteristic(characteristic, data, writeType) == BluetoothStatusCodes.SUCCESS
            } else {
                @Suppress("DEPRECATION") run {
                    characteristic.writeType = writeType
                    characteristic.value = data
//                    Log.d("BLE_TX", "Отправка ESP32: ${String(data, Charsets.UTF_8)}")
                    gatt.writeCharacteristic(characteristic)
                }
            }
            if (!started) {
                writeInProgress = false
                writeNextLocked(gatt)
            }
        } catch (_: SecurityException) {
            writeInProgress = false
        }
    }

    private fun discoverServices(gatt: BluetoothGatt) {
        if (bluetoothGatt !== gatt) return
        val context = appContext ?: return
        if (!hasConnectPermission(context)) return
        try {
            gatt.discoverServices()
        } catch (_: SecurityException) {
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            // connectGatt() может вызвать callback до того, как вернёт BluetoothGatt.
            // В таком случае bluetoothGatt ещё null, поэтому принимаем callback по адресу
            // ожидаемого устройства и сразу закрепляем этот GATT-сеанс.
            val callbackAddress = try {
                gatt.device.address
            } catch (_: SecurityException) {
                null
            }
            val isCurrentGatt = synchronized(this@BleManager) {
                when {
                    bluetoothGatt === gatt -> true
                    bluetoothGatt == null && newState == BluetoothProfile.STATE_CONNECTED && callbackAddress != null && connectingAddress?.equals(
                        callbackAddress, ignoreCase = true
                    ) == true -> {
                        bluetoothGatt = gatt
                        true
                    }

                    else -> false
                }
            }
            if (!isCurrentGatt) {
                // Закрываем запоздавший GATT, например если пользователь вернулся на MainActivity
                // пока подключение ещё устанавливалось.
                closeGatt(gatt, disconnectFirst = newState == BluetoothProfile.STATE_CONNECTED)
                return
            }
            when {
                status == BluetoothGatt.GATT_SUCCESS && newState == BluetoothProfile.STATE_CONNECTED -> {
                    connectingAddress = null
                    updateConnectionState(true, callbackAddress)
                    try {
                        saveDeviceAddressForCurrentItem(gatt.device.address)
                    } catch (_: SecurityException) {
                    }
                    val mtuRequested = try {
                        gatt.requestMtu(64)
                    } catch (_: SecurityException) {
                        false
                    }
                    if (!mtuRequested) discoverServices(gatt)
                }

                newState == BluetoothProfile.STATE_DISCONNECTED -> {
                    connectingAddress = null
                    synchronized(this@BleManager) {
                        writeCharacteristic = null
                        notifyCharacteristicUuid = null
                        notificationsReady = false
                        synchronized(incomingLock) { incomingBuffer.clear() }
                        writeQueue.clear()
                        writeInProgress = false
                        if (!autoConnectEnabled && bluetoothGatt === gatt) {
                            bluetoothGatt = null
                            connectionItemId = null
                        }
                    }
                    updateConnectionState(false)
                    // Для autoConnect=true сохраняем GATT, чтобы Android мог автоматически восстановить связь.
                    if (!autoConnectEnabled) closeGatt(gatt)
                }
            }
        }

        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            if (bluetoothGatt !== gatt) return
            discoverServices(gatt)
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (bluetoothGatt !== gatt) return
            if (status != BluetoothGatt.GATT_SUCCESS) return
            // Успешное обнаружение BLE-сервисов означает, что GATT-соединение уже установлено.
            // Повторно синхронизируем состояние здесь: на некоторых устройствах Android callback
            // STATE_CONNECTED может прийти до присвоения bluetoothGatt и быть пропущен.
            val address = try {
                gatt.device.address
            } catch (_: SecurityException) {
                connectingAddress
            }
            connectingAddress = null
            updateConnectionState(true, address)
            if (address != null) {
                try {
                    saveDeviceAddressForCurrentItem(address)
                } catch (_: SecurityException) {
                }
            }
            try {
                val characteristics =
                    gatt.services.asSequence().flatMap { it.characteristics.asSequence() }.toList()
                val writeProperties =
                    BluetoothGattCharacteristic.PROPERTY_WRITE or BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE
                val notifyProperties =
                    BluetoothGattCharacteristic.PROPERTY_NOTIFY or BluetoothGattCharacteristic.PROPERTY_INDICATE
                // Для BLEStream выбираем именно NUS RX/TX, а не произвольную характеристику сервиса.
                val characteristic =
                    characteristics.firstOrNull { it.uuid == NUS_RX_UUID && it.properties and writeProperties != 0 }
                        ?: characteristics.firstOrNull { it.properties and writeProperties != 0 }
                val notifyCharacteristic =
                    characteristics.firstOrNull { it.uuid == NUS_TX_UUID && it.properties and notifyProperties != 0 }
                        ?: characteristics.firstOrNull { it.properties and notifyProperties != 0 }
                synchronized(this@BleManager) {
                    writeCharacteristic = characteristic
                    notifyCharacteristicUuid = notifyCharacteristic?.uuid
                    notificationsReady = notifyCharacteristic == null
                    writeType = when {
                        characteristic == null -> BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                        (characteristic.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0 -> BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                        (characteristic.properties and BluetoothGattCharacteristic.PROPERTY_WRITE) != 0 -> BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                        else -> BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                    }
                    writeInProgress = false
                }
                if (notifyCharacteristic != null) {
                    enableNotifications(gatt, notifyCharacteristic)
                } else {
                    synchronized(this@BleManager) { writeNextLocked(gatt) }
                }
                // Повторно подтверждаем состояние именно после обнаружения RX/TX.
                // Этот callback также заставляет SettingsActivity обновить строку устройства.
                connectingAddress = null
                updateConnectionState(true, address)
                updateStatus(
                    when {
                        characteristic == null -> "Подключено, но BLE RX-характеристика не найдена"
                        notifyCharacteristic == null -> "Подключено, но BLE TX-уведомления не найдены"
                        else -> "Подключено! BLE RX: ${characteristic.uuid}, TX: ${notifyCharacteristic.uuid}"
                    }
                )
            } catch (_: SecurityException) {
                updateStatus("Нет разрешения на чтение BLE-сервисов")
            }
        }

        override fun onCharacteristicWrite(
            gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int
        ) {
            synchronized(this@BleManager) {
                if (bluetoothGatt === gatt) {
                    writeInProgress = false
                    writeNextLocked(gatt)
                }
            }
        }

        override fun onDescriptorWrite(
            gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int
        ) {
            synchronized(this@BleManager) {
                if (bluetoothGatt === gatt) {
                    notificationsReady = true
                    writeNextLocked(gatt)
                }
            }
        }

        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic
        ) {
            if (bluetoothGatt === gatt && characteristic.uuid == notifyCharacteristicUuid) {
                characteristic.value?.let(::handleIncomingData)
            }
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray
        ) {
            if (bluetoothGatt === gatt && characteristic.uuid == notifyCharacteristicUuid) handleIncomingData(
                value
            )
        }
    }

    private fun enableNotifications(
        gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic
    ) {
        val context = appContext ?: return
        if (!hasConnectPermission(context)) return
        try {
            val enabled = gatt.setCharacteristicNotification(characteristic, true)
            val descriptor = characteristic.getDescriptor(CCCD_UUID)
            if (!enabled || descriptor == null) {
                synchronized(this) {
                    notificationsReady = true
                    writeNextLocked(gatt)
                }
                return
            }
            val started = if (Build.VERSION.SDK_INT >= 33) {
                gatt.writeDescriptor(
                    descriptor, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                ) == BluetoothStatusCodes.SUCCESS
            } else {
                @Suppress("DEPRECATION") run {
                    descriptor.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                    gatt.writeDescriptor(descriptor)
                }
            }
            if (!started) {
                synchronized(this) {
                    notificationsReady = true
                    writeNextLocked(gatt)
                }
            }
        } catch (_: SecurityException) {
            synchronized(this) {
                notificationsReady = true
                writeNextLocked(gatt)
            }
        }
    }

    private fun handleIncomingData(data: ByteArray) {
        val messages = mutableListOf<String>()
        synchronized(incomingLock) {
            incomingBuffer.append(String(data, Charsets.UTF_8))
            while (true) {
                val separator = incomingBuffer.indexOf(";")
                if (separator < 0) break
                val message = incomingBuffer.substring(0, separator).trim()
                incomingBuffer.delete(0, separator + 1)
                if (message.isNotEmpty()) messages.add(message)
            }
            if (incomingBuffer.length > 1024) incomingBuffer.clear()
        }
        messages.forEach { message ->
            val normalized = message.trim()
            if (normalized.startsWith("numLeds:", ignoreCase = true)) {
                val value = normalized.substringAfter(':').trim().toIntOrNull()
                if (value != null && value in 1..5000) {
                    mainHandler.post { numLedsListener?.invoke(value) }
                }
            } else if (normalized.startsWith("stepSlots:", ignoreCase = true)) {
                val values =
                    normalized.substringAfter(':').split(',').map { it.trim().toIntOrNull() }
                if ((values.size == 2 || values.size == 3) && values.all { it != null } && values[0]!! in 0..9 && values[1]!! >= 0 && (values.size == 2 || values[2]!! >= 0)) {
                    val effect = values[0]!!
                    val count = values[1]!!
                    val favoriteMask = if (values.size == 3) values[2]!! else 0
                    mainHandler.post { stepSlotsListener?.invoke(effect, count, favoriteMask) }
                }
            } else if (normalized.startsWith("currentEffect:", ignoreCase = true)) {
                val values =
                    normalized.substringAfter(':').split(',').map { it.trim().toIntOrNull() }
                val validSize = values.size == 2 || values.size == 3 || values.size == 5 || values.size == 6
                val validBase = values.size >= 2 && values[0] != null && values[1] != null &&
                        values[0]!! in 0..10 && values[1]!! in 1..20
                val validFavorite = values.size < 3 || values[2] != null && values[2]!! in 0..1
                val validBrightness = values.size < 5 ||
                        (values[3] != null && values[3]!! in 0..1 && values[4] != null && values[4]!! in 0..255)
                val validActiveEffect = values.size != 6 || (values[5] != null && values[5]!! in 0..9)
                if (validSize && validBase && validFavorite && validBrightness && validActiveEffect) {
                    val effect = values[0]!!
                    val slot = values[1]!!
                    // Новая прошивка явно передаёт effect=10 для режима избранного.
                    val favoritePlayback = (values.size >= 3 && values[2] == 1) || effect == 10
                    val maxBright = values.size >= 5 && values[3] == 1
                    val setMaxBright = if (values.size >= 5) values[4]!! else 255
                    val activeEffect = when {
                        values.size == 6 -> values[5]!!
                        effect in 2..9 -> effect
                        else -> 0
                    }
                    mainHandler.post {
                        currentEffectListener?.invoke(
                            effect, slot, favoritePlayback, maxBright, setMaxBright, activeEffect
                        )
                    }
                }
            } else if (normalized.startsWith("favoriteList:", ignoreCase = true)) {
                val values =
                    normalized.substringAfter(':').split(',').map { it.trim().toIntOrNull() }
                if (values.size == 8 && values.all { it != null && it >= 0 }) {
                    val masks = values.map { it!! }
                    mainHandler.post { favoriteListListener?.invoke(masks) }
                }
            } else if (normalized.startsWith("favoriteFilter:", ignoreCase = true)) {
                val mask = normalized.substringAfter(':').trim().toIntOrNull()
                if (mask != null && mask in 0..255) {
                    mainHandler.post { favoriteEffectFilterListener?.invoke(mask) }
                }
            } else if (normalized.startsWith("favoriteTime:", ignoreCase = true)) {
                val values =
                    normalized.substringAfter(':').split('&').map { it.trim().toIntOrNull() }
                if (values.size == 2 && values.all { it != null } && values[0]!! in 0..60 && values[1]!! in 0..59) {
                    val minutes = values[0]!!
                    val seconds = values[1]!!
                    mainHandler.post { favoriteTimeListener?.invoke(minutes, seconds) }
                }
            } else if (normalized.startsWith("slots:", ignoreCase = true)) {
                val values =
                    normalized.substringAfter(':').split(',').map { it.trim().toIntOrNull() }
                if ((values.size == 3 || values.size == 4) && values.all { it != null } && values[0]!! in 0..10 && values[1]!! in 0..20 && values[2]!! in 1..20 && (values.size == 3 || values[3]!! >= 0)) {
                    val effect = values[0]!!
                    val count = values[1]!!
                    val slot = values[2]!!
                    val favoriteMask = if (values.size == 4) values[3]!! else 0
                    mainHandler.post {
                        savedSlotsListener?.invoke(effect, count, slot, favoriteMask)
                    }
                }
            } else if (normalized.startsWith("settings:", ignoreCase = true)) {
                val parsed =
                    normalized.substringAfter(':').split(',').map { it.trim().toIntOrNull() }
                if (parsed.size == 10 && parsed.all { it != null }) {
                    val values = parsed.filterNotNull()
                    mainHandler.post {
                        rainbowSettingsListener?.invoke(values)
                    }
                }
            } else if (normalized.startsWith("noiseSettings:", ignoreCase = true)) {
                val parsed =
                    normalized.substringAfter(':').split(',').map { it.trim().toIntOrNull() }
                val values = if (parsed.all { it != null }) parsed.filterNotNull() else emptyList()
                val paletteBytes = values.getOrNull(3) ?: -1
                val valid =
                    values.size >= 4 && paletteBytes in 0..64 && paletteBytes % 4 == 0 && values.size == 4 + paletteBytes && values[0] in 0..255 && values[1] in 0..32767 && values[2] in 0..255 && values.drop(
                        4
                    ).all { it in 0..255 }
                if (valid) {
                    mainHandler.post {
                        noiseSettingsListener?.invoke(values)
                    }
                }
            } else {
                val settingsName = normalized.substringBefore(':')
                val supportedSettings = setOf(
                    "snakeSettings",
                    "flickerSettings",
                    "blinkSettings",
                    "wavesSettings",
                    "flameSettings",
                    "stepSettings"
                )
                if (settingsName in supportedSettings) {
                    val parsed = normalized.substringAfter(':', "").split(',')
                        .map { it.trim().toIntOrNull() }
                    if (parsed.isNotEmpty() && parsed.all { it != null }) {
                        val values = parsed.filterNotNull()
                        mainHandler.post {
                            effectSettingsListener?.invoke(settingsName, values)
                        }
                    }
                }
            }
        }
    }

    private fun saveDeviceAddressForCurrentItem(address: String) {
        val itemId = connectionItemId ?: return
        appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)?.edit()
            ?.putString(itemDeviceKey(itemId), address)?.apply()
    }

    private fun hasConnectPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || ActivityCompat.checkSelfPermission(
            context, Manifest.permission.BLUETOOTH_CONNECT
        ) == PackageManager.PERMISSION_GRANTED

    private fun updateConnectionState(connected: Boolean, address: String? = null) {
        isConnected = connected
        connectedAddress = if (connected) address ?: connectedAddress else null
        mainHandler.post { connectionListener?.invoke(connected) }
    }

    private fun updateStatus(message: String) {
        mainHandler.post { statusListener?.invoke(message) }
    }

    private fun closeCurrentGatt() {
        val old = bluetoothGatt
        bluetoothGatt = null
        writeCharacteristic = null
        notifyCharacteristicUuid = null
        notificationsReady = false
        autoConnectEnabled = false
        connectedAddress = null
        connectingAddress = null
        connectionItemId = null
        synchronized(incomingLock) { incomingBuffer.clear() }
        synchronized(this) {
            writeQueue.clear()
            writeInProgress = false
        }
        updateConnectionState(false)
        if (old != null) closeGatt(old, disconnectFirst = true)
    }

    private fun closeGatt(gatt: BluetoothGatt, disconnectFirst: Boolean = false) {
        val context = appContext ?: return
        if (!hasConnectPermission(context)) return
        try {
            if (disconnectFirst) gatt.disconnect()
            gatt.close()
        } catch (_: SecurityException) {
        }
    }
}
