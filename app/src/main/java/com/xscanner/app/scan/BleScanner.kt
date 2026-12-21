package com.xscanner.app.scan

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.ParcelUuid
import com.xscanner.app.model.BleDevice
import com.xscanner.app.util.Signal
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

class BleScanner(context: Context) {
    private val adapter = context.applicationContext
        .getSystemService(BluetoothManager::class.java)?.adapter

    val isSupported: Boolean
        get() = adapter != null

    val isEnabled: Boolean
        get() = try {
            adapter?.isEnabled == true
        } catch (e: SecurityException) {
            false
        }

    /** Scans while the flow is collected and stops when collection ends. */
    @SuppressLint("MissingPermission")
    fun scan(): Flow<BleDevice> = callbackFlow {
        val scanner = adapter?.bluetoothLeScanner
        if (scanner == null) {
            close(IllegalStateException("Bluetooth is off or not available"))
            return@callbackFlow
        }
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                trySend(result.toBleDevice())
            }

            override fun onBatchScanResults(results: MutableList<ScanResult>) {
                results.forEach { trySend(it.toBleDevice()) }
            }

            override fun onScanFailed(errorCode: Int) {
                close(IllegalStateException(scanErrorText(errorCode)))
            }
        }
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()
        try {
            scanner.startScan(null, settings, callback)
        } catch (e: SecurityException) {
            close(e)
            return@callbackFlow
        }
        awaitClose {
            try {
                scanner.stopScan(callback)
            } catch (e: Exception) {
                // Bluetooth already off: nothing to stop.
            }
        }
    }
}

private fun scanErrorText(code: Int): String = when (code) {
    1 -> "A scan is already running"
    2 -> "Android could not register the scanner (try turning Bluetooth off and on)"
    3 -> "Internal Bluetooth error"
    4 -> "This phone does not support this kind of scan"
    5 -> "Bluetooth hardware is busy"
    6 -> "Scanning too often, waiting a bit"
    else -> "Bluetooth scan failed (code $code)"
}

@SuppressLint("MissingPermission")
private fun ScanResult.toBleDevice(): BleDevice {
    val record = scanRecord
    val mfg = record?.manufacturerSpecificData
    val companyId = if (mfg != null && mfg.size() > 0) mfg.keyAt(0) else null
    val mfgData = if (mfg != null && companyId != null) mfg.get(companyId) else null
    val services = buildList<ParcelUuid> {
        record?.serviceUuids?.let { addAll(it) }
        record?.serviceData?.keys?.let { addAll(it) }
    }
    val name = record?.deviceName?.takeIf { it.isNotBlank() }
        ?: try {
            device.name?.takeIf { it.isNotBlank() }
        } catch (e: SecurityException) {
            null
        }
    return BleDevice(
        address = device.address,
        name = name,
        rssi = rssi,
        maker = companyId?.let { Companies.name(it) },
        kind = Companies.guessKind(companyId, mfgData, services),
        txPower = txPower.takeIf { it != ScanResult.TX_POWER_NOT_PRESENT },
        connectable = isConnectable,
        seenAtMs = timestampNanos / 1_000_000,
        distanceM = Signal.bleDistance(rssi),
    )
}
