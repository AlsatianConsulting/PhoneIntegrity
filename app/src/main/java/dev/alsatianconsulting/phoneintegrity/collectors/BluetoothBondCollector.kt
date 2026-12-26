package dev.alsatianconsulting.phoneintegrity.collectors

import android.bluetooth.BluetoothDevice
import android.content.Context
import dev.alsatianconsulting.phoneintegrity.data.repository.IntegrityRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class BluetoothBondCollector(context: Context, repository: IntegrityRepository) : BaseCollector(context, repository) {
    override val name = "BluetoothBondCollector"
    override fun start(scope: CoroutineScope) {
        register(scope, listOf(BluetoothDevice.ACTION_BOND_STATE_CHANGED)) { intent ->
            repository.activeSession()?.let {
                val device = intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE)
                repository.appendEvent(it, "Peripheral Actions", "bluetooth_bond_changed", name, buildJsonObject {
                    put("name", runCatching { device?.name ?: "" }.getOrDefault(""))
                    put("address", runCatching { device?.address ?: "" }.getOrDefault(""))
                    put("bondState", intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, -1))
                })
            }
        }
    }
}
