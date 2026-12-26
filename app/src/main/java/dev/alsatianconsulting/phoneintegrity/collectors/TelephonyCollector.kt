package dev.alsatianconsulting.phoneintegrity.collectors

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.CellIdentityCdma
import android.telephony.CellIdentityGsm
import android.telephony.CellIdentityLte
import android.telephony.CellIdentityNr
import android.telephony.CellIdentityTdscdma
import android.telephony.CellIdentityWcdma
import android.telephony.CellInfo
import android.telephony.CellInfoCdma
import android.telephony.CellInfoGsm
import android.telephony.CellInfoLte
import android.telephony.CellInfoNr
import android.telephony.CellInfoTdscdma
import android.telephony.CellInfoWcdma
import android.telephony.TelephonyManager
import dev.alsatianconsulting.phoneintegrity.data.repository.IntegrityRepository
import dev.alsatianconsulting.phoneintegrity.collectors.TelephonyValueSanitizer.putTelephonyInt
import dev.alsatianconsulting.phoneintegrity.collectors.TelephonyValueSanitizer.putTelephonyLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class TelephonyCollector(context: Context, repository: IntegrityRepository) : BaseCollector(context, repository) {
    override val name = "TelephonyCollector"
    private var running = true
    private var lastSignature: String? = null

    override fun start(scope: CoroutineScope) {
        scope.launchCollector {
            val telephony = context.getSystemService(TelephonyManager::class.java)
            while (running) {
                val hasPhonePermission = context.checkSelfPermission(android.Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
                val hasLocationPermission =
                    context.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                        context.checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                if (!hasPhonePermission || !hasLocationPermission) {
                    scope.log("Network Actions", "cell_tower_unavailable", buildJsonObject {
                        put("readPhoneStateGranted", hasPhonePermission)
                        put("locationGranted", hasLocationPermission)
                        put("reason", "Cell identity requires phone and location permissions on this device")
                    }, evidence = "Unavailable")
                    delay(60_000L)
                    continue
                }
                val cells = runCatching { telephony.allCellInfo.orEmpty().mapNotNull { it.toObservation() } }
                    .getOrElse {
                        scope.log("Network Actions", "cell_tower_unavailable", buildJsonObject {
                            put("reason", it.javaClass.simpleName)
                        }, evidence = "Unavailable")
                        emptyList()
                    }
                val signature = cells.joinToString("|")
                if (cells.isNotEmpty() && signature != lastSignature) {
                    repository.activeSession()?.let { session ->
                        cells.forEach { observation ->
                            repository.appendEvent(session, "Network Actions", "cell_tower_identity", name, observation)
                        }
                    }
                    lastSignature = signature
                } else if (cells.isEmpty()) {
                    scope.log("Network Actions", "cell_tower_unavailable", buildJsonObject {
                        put("reason", "TelephonyManager returned no exposed cell identities")
                    }, evidence = "Unavailable")
                }
                delay(60_000L)
            }
        }
    }

    override fun stop() {
        running = false
        super.stop()
    }

    private fun CellInfo.toObservation() = when (this) {
        is CellInfoLte -> {
            val identity = cellIdentity as CellIdentityLte
            buildCellPayload("LTE", isRegistered, cellSignalStrength.dbm) {
                put("mcc", identity.mccString.orEmpty())
                put("mnc", identity.mncString.orEmpty())
                putTelephonyInt("tac", identity.tac)
                putTelephonyInt("ci", identity.ci)
                putTelephonyInt("pci", identity.pci)
            }
        }
        is CellInfoNr -> {
            val identity = cellIdentity as? CellIdentityNr
            identity?.let {
                buildCellPayload("NR", isRegistered, cellSignalStrength.dbm) {
                    put("mcc", it.mccString.orEmpty())
                    put("mnc", it.mncString.orEmpty())
                    putTelephonyInt("tac", it.tac)
                    putTelephonyLong("nci", it.nci)
                    putTelephonyInt("pci", it.pci)
                }
            }
        }
        is CellInfoGsm -> {
            val identity = cellIdentity as CellIdentityGsm
            buildCellPayload("GSM", isRegistered, cellSignalStrength.dbm) {
                put("mcc", identity.mccString.orEmpty())
                put("mnc", identity.mncString.orEmpty())
                putTelephonyInt("lac", identity.lac)
                putTelephonyInt("cid", identity.cid)
            }
        }
        is CellInfoWcdma -> {
            val identity = cellIdentity as CellIdentityWcdma
            buildCellPayload("WCDMA", isRegistered, cellSignalStrength.dbm) {
                put("mcc", identity.mccString.orEmpty())
                put("mnc", identity.mncString.orEmpty())
                putTelephonyInt("lac", identity.lac)
                putTelephonyInt("cid", identity.cid)
                putTelephonyInt("psc", identity.psc)
            }
        }
        is CellInfoCdma -> {
            val identity = cellIdentity as CellIdentityCdma
            buildCellPayload("CDMA", isRegistered, cellSignalStrength.dbm) {
                putTelephonyInt("networkId", identity.networkId)
                putTelephonyInt("systemId", identity.systemId)
                putTelephonyInt("basestationId", identity.basestationId)
                putTelephonyInt("latitude", identity.latitude)
                putTelephonyInt("longitude", identity.longitude)
            }
        }
        is CellInfoTdscdma -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val identity = cellIdentity as CellIdentityTdscdma
            buildCellPayload("TDSCDMA", isRegistered, cellSignalStrength.dbm) {
                put("mcc", identity.mccString.orEmpty())
                put("mnc", identity.mncString.orEmpty())
                putTelephonyInt("lac", identity.lac)
                putTelephonyInt("cid", identity.cid)
                putTelephonyInt("cpid", identity.cpid)
            }
        } else {
            null
        }
        else -> null
    }

    private fun buildCellPayload(
        type: String,
        registered: Boolean,
        dbm: Int,
        fields: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit
    ) = buildJsonObject {
        put("radioType", type)
        put("registered", registered)
        putTelephonyInt("signalDbm", dbm)
        put("source", "TelephonyManager.allCellInfo")
        fields()
    }
}
