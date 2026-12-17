package com.bluetoothquicktile.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Unit tests for [BluetoothBatteryCache] level normalization. The cache is process-wide
 * object state, so each test uses its own device address.
 */
class BluetoothBatteryCacheTest {

    @Test
    fun reportedPercentageIsCachedPerDevice() {
        BluetoothBatteryCache.put("AA:BB:CC:DD:EE:01", 90)
        assertEquals(90, BluetoothBatteryCache.get("AA:BB:CC:DD:EE:01"))
        assertNull(BluetoothBatteryCache.get("AA:BB:CC:DD:EE:99"))
        assertNull(BluetoothBatteryCache.get(null))
    }

    @Test
    fun boundaryPercentagesAreKept() {
        BluetoothBatteryCache.put("AA:BB:CC:DD:EE:02", 0)
        BluetoothBatteryCache.put("AA:BB:CC:DD:EE:03", 100)
        assertEquals(0, BluetoothBatteryCache.get("AA:BB:CC:DD:EE:02"))
        assertEquals(100, BluetoothBatteryCache.get("AA:BB:CC:DD:EE:03"))
    }

    @Test
    fun unknownAndBluetoothOffSentinelsClearTheEntry() {
        // AOSP EXTRA_BATTERY_LEVEL sentinels: -1 unknown, -100 Bluetooth off. Neither is
        // a displayable percentage, so both drop any previously cached level.
        BluetoothBatteryCache.put("AA:BB:CC:DD:EE:04", 55)
        BluetoothBatteryCache.put("AA:BB:CC:DD:EE:04", -1)
        assertNull(BluetoothBatteryCache.get("AA:BB:CC:DD:EE:04"))

        BluetoothBatteryCache.put("AA:BB:CC:DD:EE:05", 55)
        BluetoothBatteryCache.put("AA:BB:CC:DD:EE:05", -100)
        assertNull(BluetoothBatteryCache.get("AA:BB:CC:DD:EE:05"))
    }

    @Test
    fun outOfRangeLevelsAreIgnored() {
        BluetoothBatteryCache.put("AA:BB:CC:DD:EE:06", 101)
        assertNull(BluetoothBatteryCache.get("AA:BB:CC:DD:EE:06"))
    }

    @Test
    fun clearAllDropsEveryCachedLevel() {
        BluetoothBatteryCache.put("AA:BB:CC:DD:EE:07", 42)
        BluetoothBatteryCache.put("AA:BB:CC:DD:EE:08", 43)
        BluetoothBatteryCache.clearAll()
        assertNull(BluetoothBatteryCache.get("AA:BB:CC:DD:EE:07"))
        assertNull(BluetoothBatteryCache.get("AA:BB:CC:DD:EE:08"))
    }
}
