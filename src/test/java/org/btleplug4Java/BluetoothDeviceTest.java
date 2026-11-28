/*
 * Copyright 2026. Xenomorph816
 *
 * Redistribution and use in source and binary forms, with or without modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this list of conditions and the following disclaimer.
 *
 * 2. Redistributions in binary form must reproduce the above copyright notice, this list of conditions and the following disclaimer in the documentation and/or other materials provided with the distribution.
 *
 * 3. Neither the name of the copyright holder nor the names of its contributors may be used to endorse or promote products derived from this software without specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS “AS IS” AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package org.btleplug4Java;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests for the {@link BluetoothDevice} class.
 * Verifies device state, service management, and listener processing.
 */
class BluetoothDeviceTest {

    /**
     * Tests constructor initialization and getters.
     */
    @Test
    void testConstructorAndGetters() {
        BluetoothDevice device = new BluetoothDevice("device-1", "Test Device");
        assertEquals("device-1", device.getDeviceID());
        assertEquals("Test Device", device.getDeviceName());
    }

    /**
     * Tests factory method to build a basic device.
     */
    @Test
    void testBuildBluetoothDevice() {
        BluetoothDevice device = BluetoothDevice.buildBluetoothDevice("device-1", "Test Device");
        assertEquals("device-1", device.getDeviceID());
        assertEquals("Test Device", device.getDeviceName());
    }

    /**
     * Tests factory method to build a device with services.
     */
    @Test
    void testBuildBluetoothDeviceWithServices() {
        Set<String> services = Set.of("service-1", "service-2");
        BluetoothDevice device = BluetoothDevice.buildBluetoothDevice("device-1", "Test Device", services);
        assertEquals(services, device.getServiceUUIDSet());
    }

    /**
     * Tests adding a single service UUID to a device.
     */
    @Test
    void testAddService() {
        BluetoothDevice device = new BluetoothDevice("device-1", "Test Device");
        device.addService("service-1");
        assertTrue(device.getServiceUUIDSet().contains("service-1"));
    }

    /**
     * Tests adding multiple service UUIDs to a device.
     */
    @Test
    void testAddMultipleServices() {
        BluetoothDevice device = new BluetoothDevice("device-1", "Test Device");
        device.addService(Set.of("service-1", "service-2"));
        assertEquals(Set.of("service-1", "service-2"), device.getServiceUUIDSet());
    }

    /**
     * Tests adding a characteristic to an existing service on a device.
     */
    @Test
    void testAddBluetoothCharacteristic() {
        BluetoothDevice device = new BluetoothDevice("device-1", "Test Device");
        device.addService("service-1");
        BluetoothCharacteristic characteristic = createCharacteristic("service-1", "char-1");
        device.addBluetoothCharacteristic(characteristic);
        Set<BluetoothCharacteristic> chars = device.getCharacteristicUUIDSet("service-1");
        assertNotNull(chars);
        assertTrue(chars.contains(characteristic));
    }

    /**
     * Tests that adding a characteristic implicitly creates the service if it does not exist.
     */
    @Test
    void testAddBluetoothCharacteristicCreatesService() {
        BluetoothDevice device = new BluetoothDevice("device-1", "Test Device");
        BluetoothCharacteristic characteristic = createCharacteristic("service-1", "char-1");
        device.addBluetoothCharacteristic(characteristic);
        assertTrue(device.getServiceUUIDSet().contains("service-1"));
    }

    /**
     * Tests retrieving characteristics for an unknown service returns null.
     */
    @Test
    void testGetCharacteristicUUIDSetForUnknownService() {
        BluetoothDevice device = new BluetoothDevice("device-1", "Test Device");
        assertNull(device.getCharacteristicUUIDSet("unknown-service"));
    }

    /**
     * Tests updating and retrieving the connection state.
     */
    @Test
    void testConnectionState() {
        BluetoothDevice device = new BluetoothDevice("device-1", "Test Device");
        assertFalse(device.isConnected());
        device.setConnected();
        assertTrue(device.isConnected());
        device.setDisconnected();
        assertFalse(device.isConnected());
    }

    /**
     * Tests updating and retrieving the write-in-progress state.
     */
    @Test
    void testWriteInProgressState() {
        BluetoothDevice device = new BluetoothDevice("device-1", "Test Device");
        assertFalse(device.isWriteInProgress());
        device.setWriteInProgress();
        assertTrue(device.isWriteInProgress());
        device.clearWriteInProgress();
        assertFalse(device.isWriteInProgress());
    }

    /**
     * Tests processing read data when a listener is registered.
     */
    @Test
    void testProcessReadDataWithListener() {
        BluetoothDevice device = new BluetoothDevice("device-1", "Test Device");
        final byte[][] capturedData = new byte[1][];
        final int[] capturedLen = new int[1];
        BluetoothDataListener listener = new BluetoothDataListener() {
            @Override
            public void processData(byte[] data, int len) {
                capturedData[0] = data;
                capturedLen[0] = len;
            }
            @Override
            public String getCharacteristicsUUID() {
                return "char-1";
            }
        };
        BluetoothCharacteristic characteristic = createCharacteristic("service-1", "char-1");
        device.addService("service-1");
        device.addBluetoothCharacteristic(characteristic);
        addListenerToDevice(device, "char-1", listener);

        byte[] testData = new byte[]{10, 20, 30};
        device.processReadData("char-1", testData, 3);
        assertArrayEquals(testData, capturedData[0]);
        assertEquals(3, capturedLen[0]);
    }

    /**
     * Tests processing read data when no listener is registered.
     */
    @Test
    void testProcessReadDataWithoutListener() {
        BluetoothDevice device = new BluetoothDevice("device-1", "Test Device");
        // Should not throw
        device.processReadData("char-1", new byte[]{1, 2, 3}, 3);
    }

    /**
     * Tests processing write completion.
     */
    @Test
    void testProcessWriteData() {
        BluetoothDevice device = new BluetoothDevice("device-1", "Test Device");
        device.setWriteInProgress();
        assertTrue(device.isWriteInProgress());
        device.processWriteData("char-1", new byte[]{1, 2, 3}, 3);
        assertFalse(device.isWriteInProgress());
    }

    /**
     * Tests processing subscribe completion.
     */
    @Test
    void testProcessSubscribeComplete() {
        BluetoothDevice device = new BluetoothDevice("device-1", "Test Device");
        device.setWriteInProgress();
        assertTrue(device.isWriteInProgress());
        device.processSubscribeComplete("char-1", true);
        assertFalse(device.isWriteInProgress());
    }

    /**
     * Tests processing unsubscribe completion on success removes the listener.
     */
    @Test
    void testProcessUnsubscribeCompleteWithListenerAndSuccess() {
        BluetoothDevice device = new BluetoothDevice("device-1", "Test Device");
        BluetoothDataListener listener = new BluetoothDataListener() {
            @Override
            public void processData(byte[] data, int len) {}
            @Override
            public String getCharacteristicsUUID() { return "char-1"; }
        };
        addListenerToDevice(device, "char-1", listener);
        device.processUnsubscribeComplete("char-1", true);
        assertNull(device.getBluetoothDataListener("char-1"));
    }

    /**
     * Tests processing unsubscribe completion on failure retains the listener.
     */
    @Test
    void testProcessUnsubscribeCompleteWithFailure() {
        BluetoothDevice device = new BluetoothDevice("device-1", "Test Device");
        BluetoothDataListener listener = new BluetoothDataListener() {
            @Override
            public void processData(byte[] data, int len) {}
            @Override
            public String getCharacteristicsUUID() { return "char-1"; }
        };
        addListenerToDevice(device, "char-1", listener);
        device.processUnsubscribeComplete("char-1", false);
        assertNotNull(device.getBluetoothDataListener("char-1"));
    }

    /**
     * Tests equality when device IDs match.
     */
    @Test
    void testEqualsSameDevice() {
        BluetoothDevice a = new BluetoothDevice("device-1", "Test Device");
        BluetoothDevice b = new BluetoothDevice("device-1", "Test Device");
        assertEquals(a, b);
    }

    /**
     * Tests inequality when device IDs differ.
     */
    @Test
    void testEqualsDifferentDevice() {
        BluetoothDevice a = new BluetoothDevice("device-1", "Test Device");
        BluetoothDevice b = new BluetoothDevice("device-2", "Test Device");
        assertNotEquals(a, b);
    }

    /**
     * Tests inequality with non-device objects.
     */
    @Test
    void testEqualsWithNonBluetoothDevice() {
        BluetoothDevice a = new BluetoothDevice("device-1", "Test Device");
        assertNotEquals(a, "not a device");
    }

    /**
     * Tests hash code consistency.
     */
    @Test
    void testHashCodeConsistency() {
        BluetoothDevice a = new BluetoothDevice("device-1", "Test Device");
        assertEquals(a.hashCode(), a.hashCode());
    }

    /**
     * Tests equal hash codes for equal objects.
     */
    @Test
    void testHashCodeEqualForEqualObjects() {
        BluetoothDevice a = new BluetoothDevice("device-1", "Test Device");
        BluetoothDevice b = new BluetoothDevice("device-1", "Test Device");
        assertEquals(a.hashCode(), b.hashCode());
    }

    /**
     * Tests compareTo with equal devices.
     */
    @Test
    void testCompareToEqual() {
        BluetoothDevice a = new BluetoothDevice("device-1", "Test Device");
        BluetoothDevice b = new BluetoothDevice("device-1", "Test Device");
        assertEquals(0, a.compareTo(b));
    }

    /**
     * Tests compareTo with different device IDs.
     */
    @Test
    void testCompareToDifferentDeviceId() {
        BluetoothDevice a = new BluetoothDevice("b", "Test Device");
        BluetoothDevice b = new BluetoothDevice("a", "Test Device");
        assertTrue(a.compareTo(b) > 0);
    }

    /**
     * Tests compareTo falls back to name when IDs match.
     */
    @Test
    void testCompareToSameDeviceIdDifferentName() {
        BluetoothDevice a = new BluetoothDevice("device-1", "b");
        BluetoothDevice b = new BluetoothDevice("device-1", "a");
        assertTrue(a.compareTo(b) > 0);
    }

    /**
     * Tests compareTo handles null properly.
     */
    @Test
    void testCompareToNull() {
        BluetoothDevice a = new BluetoothDevice("device-1", "Test Device");
        assertTrue(a.compareTo(null) > 0);
    }

    /**
     * Verifies the device implements Comparable.
     */
    @Test
    void testImplementsComparable() {
        BluetoothDevice a = new BluetoothDevice("device-1", "Test Device");
        assertInstanceOf(Comparable.class, a);
    }

    /**
     * Helper method to create a characteristic.
     *
     * @param serviceUuid the service UUID
     * @param charUuid    the characteristic UUID
     * @return the created BluetoothCharacteristic
     */
    private static BluetoothCharacteristic createCharacteristic(String serviceUuid, String charUuid) {
        com.google.gson.JsonObject json = new com.google.gson.JsonObject();
        json.addProperty(BluetoothCharacteristic.SERVICE_UUID_JSON_KEY, serviceUuid);
        json.addProperty(BluetoothCharacteristic.CHARACTERISTICS_UUID_JSON_KEY, charUuid);
        com.google.gson.JsonObject props = new com.google.gson.JsonObject();
        props.addProperty(BluetoothCharacteristic.PROPERTIES_BROADCAST_JSON_KEY, false);
        props.addProperty(BluetoothCharacteristic.PROPERTIES_READ_JSON_KEY, true);
        props.addProperty(BluetoothCharacteristic.PROPERTIES_WRITE_WITHOUT_RESPONSE_JSON_KEY, false);
        props.addProperty(BluetoothCharacteristic.PROPERTIES_WRITE_JSON_KEY, true);
        props.addProperty(BluetoothCharacteristic.PROPERTIES_NOTIFY_JSON_KEY, true);
        props.addProperty(BluetoothCharacteristic.PROPERTIES_INDICATE_JSON_KEY, false);
        json.add(BluetoothCharacteristic.CHARACTERISTICS_PROPERTIES_JSON_KEY, props);
        return BluetoothCharacteristic.buildBluetoothCharacteristic(json);
    }

    /**
     * Helper method to add a listener for testing.
     *
     * @param device   the BluetoothDevice
     * @param charUuid the characteristic UUID
     * @param listener the listener to add
     */
    private static void addListenerToDevice(BluetoothDevice device, String charUuid, BluetoothDataListener listener) {
        device.addBluetoothDataListener(listener);
    }
}
