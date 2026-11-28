package org.btleplug4Java.events;

import org.btleplug4Java.BluetoothDevice;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests the connection, discovery, error, and data-processing event DTOs.
 */
class BluetoothEventDtoTest {

    @Test
    void connectToDeviceExposesDeviceId() {
        BluetoothEventConnectToDevice event =
                BluetoothEventConnectToDevice.buildBluetoothEventConnectToDevice("device-1");

        assertEquals("device-1", event.getDeviceId());
    }

    @Test
    void connectionCompleteExposesDevice() {
        BluetoothDevice device = new BluetoothDevice("device-1", "Device 1");

        BluetoothEventConnectionComplete event =
                BluetoothEventConnectionComplete.buildBluetoothEventConnectionComplete(device);

        assertSame(device, event.getBluetoothDevice());
        assertEquals("device-1", event.getDeviceId());
    }

    @Test
    void disconnectFromDeviceExposesDevice() {
        BluetoothDevice device = new BluetoothDevice("device-1", "Device 1");

        BluetoothEventDisconnectFromDevice event =
                BluetoothEventDisconnectFromDevice.buildBluetoothEventDisconnectFromDevice(device);

        assertSame(device, event.getBluetoothDevice());
        assertEquals("device-1", event.getDeviceId());
    }

    @Test
    void disconnectionCompleteExposesDeviceId() {
        BluetoothEventDisconnectionComplete event =
                BluetoothEventDisconnectionComplete.buildBluetoothEventDisconnectionComplete("device-1");

        assertEquals("device-1", event.getDeviceId());
    }

    @Test
    void discoveryCompleteExposesDeviceAndUsesDeviceId() {
        BluetoothDevice device = new BluetoothDevice("device-1", "Friendly Name");

        BluetoothDeviceDiscoveryCompleteEvent event =
                BluetoothDeviceDiscoveryCompleteEvent.buildBluetoothDeviceDiscoveryCompleteEvent(device);

        assertSame(device, event.getBluetoothDevice());
        assertEquals("device-1", event.getDeviceId());
    }

    @Test
    void errorEventExposesDeviceIdAndMessage() {
        BluetoothEventError event =
                BluetoothEventError.buildBluetoothEventError("device-1", "something failed");

        assertEquals("device-1", event.getDeviceId());
        assertEquals("something failed", event.getErrorMessage());
    }

    @Test
    void errorEventPublicConstructorRetainsValues() {
        BluetoothEventError event = new BluetoothEventError("device-2", "another failure");

        assertEquals("device-2", event.getDeviceId());
        assertEquals("another failure", event.getErrorMessage());
    }

    @Test
    void processDataEventExposesExplicitRead() {
        byte[] data = {1, 2, 3};

        BluetoothEventProcessData event = BluetoothEventProcessData.buildBluetoothDataEventProcessData(
                "device-1", "char-1", data, true);

        assertEquals("device-1", event.getDeviceId());
        assertEquals("char-1", event.getCharacteristicsUUID());
        assertSame(data, event.getData());
        assertTrue(event.isExplicitRead());
    }

    @Test
    void processDataEventExposesNotification() {
        byte[] data = {4, 5};

        BluetoothEventProcessData event = BluetoothEventProcessData.buildBluetoothDataEventProcessData(
                "device-1", "char-1", data, false);

        assertEquals("device-1", event.getDeviceId());
        assertEquals("char-1", event.getCharacteristicsUUID());
        assertArrayEquals(data, event.getData());
        assertFalse(event.isExplicitRead());
    }
}
