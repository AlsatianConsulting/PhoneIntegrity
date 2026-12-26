package dev.alsatianconsulting.phoneintegrity.collectors

import android.content.Context
import android.content.Intent
import android.hardware.usb.UsbManager
import dev.alsatianconsulting.phoneintegrity.data.repository.IntegrityRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class UsbCollector(context: Context, repository: IntegrityRepository) : BaseCollector(context, repository) {
    override val name = "UsbCollector"
    private var lastUsbState: String? = null

    override fun start(scope: CoroutineScope) {
        register(scope, listOf(UsbManager.ACTION_USB_DEVICE_ATTACHED, UsbManager.ACTION_USB_DEVICE_DETACHED, Intent.ACTION_POWER_CONNECTED, Intent.ACTION_POWER_DISCONNECTED, ACTION_USB_STATE)) { intent ->
            if (intent.action == ACTION_USB_STATE) {
                logUsbState(intent)
                return@register
            }
            repository.activeSession()?.let {
                val device = intent.getParcelableExtra<android.hardware.usb.UsbDevice>(UsbManager.EXTRA_DEVICE)
                repository.appendEvent(it, "Peripheral Actions", "usb_event", name, buildJsonObject {
                    put("action", intent.action ?: "")
                    put("device", device?.deviceName ?: "")
                    put("vendorId", device?.vendorId ?: -1)
                    put("productId", device?.productId ?: -1)
                    put("deviceClass", device?.deviceClass ?: -1)
                    put("deviceSubclass", device?.deviceSubclass ?: -1)
                    put("interfaceCount", device?.interfaceCount ?: 0)
                    put("possibleComputerConnection", device == null && intent.action == Intent.ACTION_POWER_CONNECTED)
                })
            }
        }
    }

    /**
     * The phone's own USB port as a device: whether it is connected to a host
     * (a computer) and which data functions are on (file transfer, ADB, ...).
     * This broadcast is sticky, so the state at session start is logged too.
     */
    private suspend fun logUsbState(intent: Intent) {
        val connected = intent.getBooleanExtra("connected", false)
        val configured = intent.getBooleanExtra("configured", false)
        val functions = USB_FUNCTIONS.filter { intent.getBooleanExtra(it, false) }
        val state = "$connected/$configured/${functions.joinToString(",")}"
        if (state == lastUsbState) return
        lastUsbState = state
        repository.activeSession()?.let {
            repository.appendEvent(it, "Peripheral Actions", "usb_data_connection", name, buildJsonObject {
                put("connected", connected)
                put("configured", configured)
                put("functions", functions.joinToString(","))
                put("computerConnection", connected && configured)
                put("dataFunctions", functions.any { f -> f != "charging" && f != "none" })
            })
        }
    }

    companion object {
        /** UsbManager.ACTION_USB_STATE (hidden constant, public broadcast). */
        const val ACTION_USB_STATE = "android.hardware.usb.action.USB_STATE"
        private val USB_FUNCTIONS = listOf("mtp", "ptp", "adb", "rndis", "midi", "accessory", "audio_source", "ncm", "uvc")
    }
}
