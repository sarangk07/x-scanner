package com.xscanner.app.scan

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import com.xscanner.app.model.BleDevice
import com.xscanner.app.util.Signal
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

sealed interface ClassicEvent {
    data class Found(val device: BleDevice) : ClassicEvent
    data class Searching(val active: Boolean) : ClassicEvent
}

/**
 * Classic Bluetooth "discovery": finds phones whose Bluetooth settings screen is open,
 * and headphones, speakers, cars and other devices in pairing mode.
 * One search round takes about 12 seconds; rounds repeat while the flow is collected.
 */
class ClassicScanner(context: Context) {
    private val appContext = context.applicationContext
    private val adapter = appContext.getSystemService(BluetoothManager::class.java)?.adapter

    @SuppressLint("MissingPermission")
    fun scan(pauseMs: () -> Long): Flow<ClassicEvent> = callbackFlow {
        val a = adapter
        if (a == null) {
            close(IllegalStateException("This phone has no Bluetooth"))
            return@callbackFlow
        }

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                val i = intent ?: return
                when (i.action) {
                    BluetoothDevice.ACTION_FOUND -> i.toClassicDevice()?.let { trySend(ClassicEvent.Found(it)) }
                    BluetoothAdapter.ACTION_DISCOVERY_STARTED -> trySend(ClassicEvent.Searching(true))
                    BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> trySend(ClassicEvent.Searching(false))
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_STARTED)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
        }
        // These come from Android's own Bluetooth app (protected broadcasts that only the
        // system can send), so the receiver has to be exported to get them on every Android version.
        ContextCompat.registerReceiver(appContext, receiver, filter, ContextCompat.RECEIVER_EXPORTED)

        val loop = launch {
            while (isActive) {
                try {
                    if (!a.isDiscovering) a.startDiscovery()
                } catch (e: SecurityException) {
                    close(e)
                    break
                }
                // Wait for this round to finish (normally ~12 s), then pause before the next one.
                delay(1_000)
                var waited = 0L
                while (isActive && waited < MAX_ROUND_MS && isDiscovering(a)) {
                    delay(500)
                    waited += 500
                }
                delay(pauseMs())
            }
        }

        awaitClose {
            loop.cancel()
            try {
                a.cancelDiscovery()
            } catch (e: Exception) {
                // Bluetooth already off
            }
            try {
                appContext.unregisterReceiver(receiver)
            } catch (e: Exception) {
                // already unregistered
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun isDiscovering(a: BluetoothAdapter): Boolean = try {
        a.isDiscovering
    } catch (e: Exception) {
        false
    }

    private companion object {
        const val MAX_ROUND_MS = 20_000L
    }
}

@SuppressLint("MissingPermission")
private fun Intent.toClassicDevice(): BleDevice? {
    val device = IntentCompat.getParcelableExtra(this, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        ?: return null
    val raw = getShortExtra(BluetoothDevice.EXTRA_RSSI, Short.MIN_VALUE).toInt()
    val rssi = if (raw == Short.MIN_VALUE.toInt()) -100 else raw
    val name = getStringExtra(BluetoothDevice.EXTRA_NAME)?.takeIf { it.isNotBlank() }
        ?: try {
            device.name?.takeIf { it.isNotBlank() }
        } catch (e: SecurityException) {
            null
        }
    val cls = IntentCompat.getParcelableExtra(this, BluetoothDevice.EXTRA_CLASS, BluetoothClass::class.java)
        ?: try {
            device.bluetoothClass
        } catch (e: SecurityException) {
            null
        }
    return BleDevice(
        address = device.address,
        name = name,
        rssi = rssi,
        maker = null,
        kind = cls?.let { classLabel(it) },
        txPower = null,
        connectable = true,
        seenAtMs = SystemClock.elapsedRealtime(),
        distanceM = Signal.bleDistance(rssi),
        classic = true,
    )
}

/** What kind of device it says it is. */
private fun classLabel(c: BluetoothClass): String? {
    val d = c.deviceClass
    return when (c.majorDeviceClass) {
        BluetoothClass.Device.Major.PHONE -> "Phone"
        BluetoothClass.Device.Major.COMPUTER ->
            if (d == BluetoothClass.Device.COMPUTER_LAPTOP) "Laptop" else "Computer"
        BluetoothClass.Device.Major.AUDIO_VIDEO -> when (d) {
            BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO,
            BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE -> "Car / hands-free"
            BluetoothClass.Device.AUDIO_VIDEO_HEADPHONES,
            BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET -> "Headphones"
            BluetoothClass.Device.AUDIO_VIDEO_LOUDSPEAKER,
            BluetoothClass.Device.AUDIO_VIDEO_PORTABLE_AUDIO,
            BluetoothClass.Device.AUDIO_VIDEO_HIFI_AUDIO -> "Speaker"
            BluetoothClass.Device.AUDIO_VIDEO_VIDEO_DISPLAY_AND_LOUDSPEAKER,
            BluetoothClass.Device.AUDIO_VIDEO_VIDEO_MONITOR -> "TV / display"
            else -> "Audio device"
        }
        BluetoothClass.Device.Major.PERIPHERAL -> "Keyboard / mouse / controller"
        BluetoothClass.Device.Major.WEARABLE -> "Wearable"
        BluetoothClass.Device.Major.HEALTH -> "Health device"
        BluetoothClass.Device.Major.TOY -> "Toy"
        BluetoothClass.Device.Major.IMAGING -> "Printer / camera"
        BluetoothClass.Device.Major.NETWORKING -> "Network device"
        else -> null
    }
}
