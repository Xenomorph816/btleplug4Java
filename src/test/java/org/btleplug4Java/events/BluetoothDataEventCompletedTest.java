package org.btleplug4Java.events;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests the four data-operation completion events.
 */
class BluetoothDataEventCompletedTest {

    @Test
    void readCompletedExposesAllFields() {
        byte[] data = {1, 2, 3};

        BluetoothDataEventReadFromCharacteristicsCompleted event =
                BluetoothDataEventReadFromCharacteristicsCompleted
                        .bluetoothDataEventReadFromCharacteristicsCompleted(
                                "device-1", "char-1", data, data.length);

        assertEquals("device-1", event.getDeviceId());
        assertEquals("char-1", event.getCharacteristicsUUID());
        assertSame(data, event.getData());
        assertEquals(data.length, event.getDataLen());
    }

    @Test
    void writeCompletedExposesAllFields() {
        BluetoothDataEventWriteToCharacteristicsCompleted event =
                BluetoothDataEventWriteToCharacteristicsCompleted
                        .buildBluetoothDataEventWriteToCharacteristicsCompleted(
                                "device-1", "service-1", "char-1");

        assertEquals("device-1", event.getDeviceId());
        assertEquals("service-1", event.getServiceUUID());
        assertEquals("char-1", event.getCharacteristicUUID());
    }

    @Test
    void writeCompletedAllowsMissingServiceUuid() {
        BluetoothDataEventWriteToCharacteristicsCompleted event =
                BluetoothDataEventWriteToCharacteristicsCompleted
                        .buildBluetoothDataEventWriteToCharacteristicsCompleted(
                                "device-1", null, "char-1");

        assertEquals("device-1", event.getDeviceId());
        assertNull(event.getServiceUUID());
        assertEquals("char-1", event.getCharacteristicUUID());
    }

    @Test
    void subscribeCompletedExposesSuccessStatus() {
        BluetoothDataEventSubscribeToCharacteristicsCompleted success =
                BluetoothDataEventSubscribeToCharacteristicsCompleted
                        .buildBluetoothDataEventSubscribeToCharacteristicsCompleted(
                                "device-1", "char-1", true);
        BluetoothDataEventSubscribeToCharacteristicsCompleted failure =
                BluetoothDataEventSubscribeToCharacteristicsCompleted
                        .buildBluetoothDataEventSubscribeToCharacteristicsCompleted(
                                "device-1", "char-1", false);

        assertEquals("device-1", success.getDeviceId());
        assertEquals("char-1", success.getCharacteristicsUUID());
        assertTrue(success.getStatus());
        assertFalse(failure.getStatus());
    }

    @Test
    void unsubscribeCompletedExposesSuccessStatus() {
        BluetoothDataEventUnsubscribeFromCharacteristicsCompleted success =
                BluetoothDataEventUnsubscribeFromCharacteristicsCompleted
                        .buildBluetoothDataEventUnsubscribeFromCharacteristicsCompleted(
                                "device-1", "char-1", true);
        BluetoothDataEventUnsubscribeFromCharacteristicsCompleted failure =
                BluetoothDataEventUnsubscribeFromCharacteristicsCompleted
                        .buildBluetoothDataEventUnsubscribeFromCharacteristicsCompleted(
                                "device-1", "char-1", false);

        assertEquals("device-1", success.getDeviceId());
        assertEquals("char-1", success.getCharacteristicsUUID());
        assertTrue(success.getStatus());
        assertFalse(failure.getStatus());
    }
}
