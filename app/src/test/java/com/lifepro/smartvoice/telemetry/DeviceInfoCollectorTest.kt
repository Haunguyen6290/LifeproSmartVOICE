package com.lifepro.smartvoice.telemetry

import org.junit.Assert.assertEquals
import org.junit.Test

class DeviceInfoCollectorTest {

    @Test
    fun resolveDeviceModel_followsExactPriorityOrder() {
        assertEquals(
            "MAXVISS Pro",
            DeviceInfoCollector.resolveDeviceModel("MAXVISS Pro", "BT-Name", "Adapter-Name", "Bengal for arm64")
        )
        assertEquals(
            "BT-Name",
            DeviceInfoCollector.resolveDeviceModel("  ", "BT-Name", "Adapter-Name", "Bengal for arm64")
        )
        assertEquals(
            "Adapter-Name",
            DeviceInfoCollector.resolveDeviceModel(null, "unknown", "Adapter-Name", "Bengal for arm64")
        )
        assertEquals(
            "Bengal for arm64",
            DeviceInfoCollector.resolveDeviceModel(null, "", null, "Bengal for arm64")
        )
    }

    @Test
    fun resolveDeviceModel_skipsGenericRomDeviceNameInFavorOfBluetoothName() {
        assertEquals(
            "MAXVISS S5",
            DeviceInfoCollector.resolveDeviceModel(
                globalDeviceName = "Bengal for arm64",
                secureBluetoothName = "MAXVISS S5",
                bluetoothAdapterName = null,
                propBluetoothName = null,
                buildModel = "Bengal for arm64"
            )
        )
        assertEquals(
            "Lifepro Box Pro",
            DeviceInfoCollector.resolveDeviceModel(
                globalDeviceName = "Bengal for arm64",
                secureBluetoothName = null,
                bluetoothAdapterName = null,
                propBluetoothName = "Lifepro Box Pro",
                buildModel = "Bengal for arm64"
            )
        )
    }
}
