package org.btleplug4Java;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * Tests device edge cases that are not covered by the main model tests.
 */
class BluetoothDeviceEdgeCaseTest {

    @Test
    void rssiDefaultsToZeroWhenUnset() {
        BluetoothDevice device = new BluetoothDevice("device-1", "Device 1");

        assertEquals(0, device.getRssi());
    }

    @Test
    void rssiRoundTrips() {
        BluetoothDevice device = new BluetoothDevice("device-1", "Device 1");

        device.setRssi((short) -77);

        assertEquals((short) -77, device.getRssi());
    }

    @Test
    void addBluetoothDataListenerReplacesListenerForSameCharacteristic() {
        BluetoothDevice device = new BluetoothDevice("device-1", "Device 1");
        TestFixtures.RecordingDataListener first = new TestFixtures.RecordingDataListener("char-1");
        TestFixtures.RecordingDataListener second = new TestFixtures.RecordingDataListener("char-1");

        device.addBluetoothDataListener(first);
        device.addBluetoothDataListener(second);

        assertSame(second, device.getBluetoothDataListener("char-1"));
    }

    @Test
    void equalsNullReturnsFalse() {
        BluetoothDevice device = new BluetoothDevice("device-1", "Device 1");

        assertFalse(device.equals(null));
    }

    @Test
    void equalsIncludesNameInIdentity() {
        BluetoothDevice first = new BluetoothDevice("device-1", "Name A");
        BluetoothDevice second = new BluetoothDevice("device-1", "Name B");

        assertNotEquals(first, second);
        assertNotEquals(0, first.compareTo(second));
    }

    @Test
    void processNotificationWithoutListenerDoesNotThrow() {
        BluetoothDevice device = new BluetoothDevice("device-1", "Device 1");

        device.processNotification("char-1", new byte[]{1, 2, 3}, 3);
    }
}
