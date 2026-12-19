package com.example.led_app

import android.app.Activity
import java.util.WeakHashMap

/** Восстанавливает BLE-соединение и повторно запрашивает настройки открытого эффекта. */
object EffectBleReconnect {
    private const val SLOT_PREFS = "effect_slot_selection"
    private const val MAX_SAVE_SLOTS = 15
    private val listeners = WeakHashMap<Activity, (Boolean) -> Unit>()

    fun onStart(activity: Activity, effectMode: Int) {
        val itemId = activity.intent.getStringExtra(EffectsActivity.EXTRA_ITEM_ID) ?: return
        val address = BleManager.savedDeviceAddressForItem(activity, itemId) ?: return

        val listener: (Boolean) -> Unit = { connected ->
            if (connected && BleManager.isConnectedTo(address)) requestEffect(activity, effectMode)
        }
        listeners[activity] = listener
        BleManager.setConnectionListener(listener)

        val alreadyConnected = BleManager.isConnectedTo(address)
        if (BleManager.connectSavedDeviceForItem(activity, itemId) && alreadyConnected) {
            requestEffect(activity, effectMode)
        }
    }

    fun onStop(activity: Activity) {
        listeners.remove(activity)?.let(BleManager::clearConnectionListener)
    }

    private fun requestEffect(activity: Activity, effectMode: Int) {
        val slot = activity.getSharedPreferences(SLOT_PREFS, Activity.MODE_PRIVATE)
            .getInt("slot_$effectMode", 1).coerceIn(1, MAX_SAVE_SLOTS)
        BleManager.sendCommand(activity, "eff:$effectMode&$slot;")
    }
}
