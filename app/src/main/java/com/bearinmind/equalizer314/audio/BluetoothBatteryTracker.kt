package com.bearinmind.equalizer314.audio

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import java.util.concurrent.ConcurrentHashMap

/**
 * Battery levels of connected Bluetooth devices, for the notification's chips.
 *
 * Android has no public API for this. Two semi-official sources are used,
 * both guarded so a phone that blocks them simply shows no chips:
 *  - the system broadcast BATTERY_LEVEL_CHANGED (sent when a headset reports a new level);
 *  - BluetoothDevice.getBatteryLevel() via reflection, to seed levels on start.
 * Needs BLUETOOTH_CONNECT (Android 12+); without it, nothing is tracked.
 */
class BluetoothBatteryTracker(private val context: Context, private val onChange: () -> Unit) {

    companion object {
        private const val TAG = "BtBattery"
        const val ACTION_BATTERY_LEVEL_CHANGED = "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED"
        const val EXTRA_BATTERY_LEVEL = "android.bluetooth.device.extra.BATTERY_LEVEL"
        private const val MAX_DEVICES = 8

        fun hasPermission(context: Context): Boolean =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
    }

    private val devices = ConcurrentHashMap<String, BatteryChips.Device>()
    @Volatile private var started = false
    /** Whether getBatteryLevel() worked at least once on this phone (for the problem report). */
    @Volatile var reflectionWorks: Boolean? = null
        private set

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            val dev = deviceOf(intent) ?: return
            when (intent.action) {
                ACTION_BATTERY_LEVEL_CHANGED -> {
                    val level = intent.getIntExtra(EXTRA_BATTERY_LEVEL, -1)
                    if (level in 0..100) put(dev, level) else remove(dev.address)
                }
                BluetoothDevice.ACTION_ACL_CONNECTED -> readLevel(dev).takeIf { it in 0..100 }?.let { put(dev, it) }
                BluetoothDevice.ACTION_ACL_DISCONNECTED -> remove(dev.address)
            }
        }
    }

    /** Starts listening if allowed and not yet started; safe to call often. */
    fun ensureStarted() {
        if (started || !hasPermission(context)) return
        started = true
        val filter = IntentFilter().apply {
            addAction(ACTION_BATTERY_LEVEL_CHANGED)
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
        }
        try {
            // System broadcasts: they come from the Bluetooth service, so the receiver must be exported.
            ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        } catch (e: Exception) {
            Log.w(TAG, "register failed: ${e.message}")
            started = false
            return
        }
        seed()
    }

    fun stop() {
        if (!started) return
        started = false
        try { context.unregisterReceiver(receiver) } catch (_: Exception) {}
        devices.clear()
    }

    fun snapshot(): List<BatteryChips.Device> = devices.values.toList()

    /** Levels for Bluetooth audio outputs that are connected right now. */
    @SuppressLint("MissingPermission")
    private fun seed() {
        try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val adapter = (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter ?: return
            val btTypes = mutableSetOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) btTypes += AudioDeviceInfo.TYPE_BLE_HEADSET
            am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                .filter { it.type in btTypes && it.address.isNotBlank() }
                .map { it.address }.distinct()
                .forEach { addr ->
                    if (!android.bluetooth.BluetoothAdapter.checkBluetoothAddress(addr)) return@forEach
                    val dev = adapter.getRemoteDevice(addr)
                    readLevel(dev).takeIf { it in 0..100 }?.let { put(dev, it) }
                }
        } catch (e: Exception) {
            Log.w(TAG, "seed failed: ${e.message}")
        }
    }

    private fun readLevel(dev: BluetoothDevice): Int = try {
        val v = (BluetoothDevice::class.java.getMethod("getBatteryLevel").invoke(dev) as? Int) ?: -1
        reflectionWorks = true
        v
    } catch (e: Exception) {
        if (reflectionWorks == null) reflectionWorks = false
        -1
    }

    @SuppressLint("MissingPermission")
    private fun nameOf(dev: BluetoothDevice): String = try {
        (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) dev.alias else null) ?: dev.name ?: ""
    } catch (_: SecurityException) { "" }

    private fun put(dev: BluetoothDevice, level: Int) {
        val name = nameOf(dev).take(64)
        if (name.isBlank()) return
        if (!devices.containsKey(dev.address) && devices.size >= MAX_DEVICES) return
        val old = devices.put(dev.address, BatteryChips.Device(dev.address, name, level))
        if (old?.level != level || old.name != name) onChange()
    }

    private fun remove(address: String) {
        if (devices.remove(address) != null) onChange()
    }

    private fun deviceOf(intent: Intent): BluetoothDevice? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        else @Suppress("DEPRECATION") intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
}
