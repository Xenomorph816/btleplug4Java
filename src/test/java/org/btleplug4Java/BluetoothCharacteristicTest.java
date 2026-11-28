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

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests for the {@link BluetoothCharacteristic} class.
 * Ensures that properties are correctly parsed and capabilities are accurately represented.
 */
class BluetoothCharacteristicTest {

    /** Default service UUID used for testing. */
    private static final String SERVICE_UUID = "0000180a-0000-1000-8000-00805f9b34fb";
    /** Default characteristic UUID used for testing. */
    private static final String CHAR_UUID = "00002a24-0000-1000-8000-00805f9b34fb";

    /**
     * Verifies that all characteristic properties are correctly read from JSON when they are present and true.
     */
    @Test
    void testBuildFromJsonWithAllProperties() {
        JsonObject jsonObject = new JsonObject();
        jsonObject.addProperty(BluetoothCharacteristic.SERVICE_UUID_JSON_KEY, SERVICE_UUID);
        jsonObject.addProperty(BluetoothCharacteristic.CHARACTERISTICS_UUID_JSON_KEY, CHAR_UUID);
        JsonObject properties = new JsonObject();
        properties.addProperty(BluetoothCharacteristic.PROPERTIES_BROADCAST_JSON_KEY, true);
        properties.addProperty(BluetoothCharacteristic.PROPERTIES_READ_JSON_KEY, true);
        properties.addProperty(BluetoothCharacteristic.PROPERTIES_WRITE_WITHOUT_RESPONSE_JSON_KEY, true);
        properties.addProperty(BluetoothCharacteristic.PROPERTIES_WRITE_JSON_KEY, true);
        properties.addProperty(BluetoothCharacteristic.PROPERTIES_NOTIFY_JSON_KEY, true);
        properties.addProperty(BluetoothCharacteristic.PROPERTIES_INDICATE_JSON_KEY, true);
        jsonObject.add(BluetoothCharacteristic.CHARACTERISTICS_PROPERTIES_JSON_KEY, properties);

        BluetoothCharacteristic bluetoothCharacteristic = BluetoothCharacteristic.buildBluetoothCharacteristic(jsonObject);

        assertEquals(SERVICE_UUID, bluetoothCharacteristic.getServiceUUID());
        assertEquals(CHAR_UUID, bluetoothCharacteristic.getCharacteristicUUID());
        assertTrue(bluetoothCharacteristic.supportsBroadcast());
        assertTrue(bluetoothCharacteristic.supportsRead());
        assertTrue(bluetoothCharacteristic.supportsWriteWithoutResponse());
        assertTrue(bluetoothCharacteristic.supportsWrite());
        assertTrue(bluetoothCharacteristic.supportsNotify());
        assertTrue(bluetoothCharacteristic.supportsIndicate());
    }

    /**
     * Verifies that characteristic properties correctly default to false when set to false in JSON.
     */
    @Test
    void testBuildFromJsonWithNoProperties() {
        JsonObject jsonObject = new JsonObject();
        jsonObject.addProperty(BluetoothCharacteristic.SERVICE_UUID_JSON_KEY, SERVICE_UUID);
        jsonObject.addProperty(BluetoothCharacteristic.CHARACTERISTICS_UUID_JSON_KEY, CHAR_UUID);
        JsonObject properties = new JsonObject();
        properties.addProperty(BluetoothCharacteristic.PROPERTIES_BROADCAST_JSON_KEY, false);
        properties.addProperty(BluetoothCharacteristic.PROPERTIES_READ_JSON_KEY, false);
        properties.addProperty(BluetoothCharacteristic.PROPERTIES_WRITE_WITHOUT_RESPONSE_JSON_KEY, false);
        properties.addProperty(BluetoothCharacteristic.PROPERTIES_WRITE_JSON_KEY, false);
        properties.addProperty(BluetoothCharacteristic.PROPERTIES_NOTIFY_JSON_KEY, false);
        properties.addProperty(BluetoothCharacteristic.PROPERTIES_INDICATE_JSON_KEY, false);
        jsonObject.add(BluetoothCharacteristic.CHARACTERISTICS_PROPERTIES_JSON_KEY, properties);

        BluetoothCharacteristic bluetoothCharacteristic = BluetoothCharacteristic.buildBluetoothCharacteristic(jsonObject);

        assertFalse(bluetoothCharacteristic.supportsBroadcast());
        assertFalse(bluetoothCharacteristic.supportsRead());
        assertFalse(bluetoothCharacteristic.supportsWriteWithoutResponse());
        assertFalse(bluetoothCharacteristic.supportsWrite());
        assertFalse(bluetoothCharacteristic.supportsNotify());
        assertFalse(bluetoothCharacteristic.supportsIndicate());
    }

    /**
     * Tests equality when both service and characteristic UUIDs are the same.
     */
    @Test
    void testEqualsWhenSameUuids() {
        BluetoothCharacteristic bluetoothCharacteristic1 = createCharacteristic(SERVICE_UUID, CHAR_UUID);
        BluetoothCharacteristic bluetoothCharacteristic2 = createCharacteristic(SERVICE_UUID, CHAR_UUID);
        assertEquals(bluetoothCharacteristic1, bluetoothCharacteristic2);
    }

    /**
     * Tests that instances are not equal if their service UUIDs differ.
     */
    @Test
    void testEqualsWhenDifferentServiceUuid() {
        BluetoothCharacteristic bluetoothCharacteristic1 = createCharacteristic(SERVICE_UUID, CHAR_UUID);
        BluetoothCharacteristic bluetoothCharacteristic2 = createCharacteristic("0000180f-0000-1000-8000-00805f9b34fb", CHAR_UUID);
        assertNotEquals(bluetoothCharacteristic1, bluetoothCharacteristic2);
    }

    /**
     * Tests that instances are not equal if their characteristic UUIDs differ.
     */
    @Test
    void testEqualsWhenDifferentCharUuid() {
        BluetoothCharacteristic bluetoothCharacteristic1 = createCharacteristic(SERVICE_UUID, CHAR_UUID);
        BluetoothCharacteristic bluetoothCharacteristic2 = createCharacteristic(SERVICE_UUID, "00002a25-0000-1000-8000-00805f9b34fb");
        assertNotEquals(bluetoothCharacteristic1, bluetoothCharacteristic2);
    }

    /**
     * Tests that a characteristic is not equal to an object of a different type.
     */
    @Test
    void testEqualsWithNonBluetoothCharacteristic() {
        BluetoothCharacteristic bluetoothCharacteristic = createCharacteristic(SERVICE_UUID, CHAR_UUID);
        assertNotEquals(bluetoothCharacteristic, "not a characteristic");
    }

    /**
     * Tests that the hashCode remains consistent across multiple invocations on the same object.
     */
    @Test
    void testHashCodeConsistency() {
        BluetoothCharacteristic bluetoothCharacteristic = createCharacteristic(SERVICE_UUID, CHAR_UUID);
        int hash1 = bluetoothCharacteristic.hashCode();
        int hash2 = bluetoothCharacteristic.hashCode();
        assertEquals(hash1, hash2);
    }

    /**
     * Tests that two equal objects produce the same hash code.
     */
    @Test
    void testHashCodeEqualForEqualObjects() {
        BluetoothCharacteristic bluetoothCharacteristic1 = createCharacteristic(SERVICE_UUID, CHAR_UUID);
        BluetoothCharacteristic bluetoothCharacteristic2 = createCharacteristic(SERVICE_UUID, CHAR_UUID);
        assertEquals(bluetoothCharacteristic1.hashCode(), bluetoothCharacteristic2.hashCode());
    }

    /**
     * Tests compareTo when both characteristics are identical.
     */
    @Test
    void testCompareToEqual() {
        BluetoothCharacteristic bluetoothCharacteristic1 = createCharacteristic(SERVICE_UUID, CHAR_UUID);
        BluetoothCharacteristic bluetoothCharacteristic2 = createCharacteristic(SERVICE_UUID, CHAR_UUID);
        assertEquals(0, bluetoothCharacteristic1.compareTo(bluetoothCharacteristic2));
    }

    /**
     * Tests compareTo with different service UUIDs.
     */
    @Test
    void testCompareToDifferentService() {
        BluetoothCharacteristic bluetoothCharacteristic1 = createCharacteristic("b", CHAR_UUID);
        BluetoothCharacteristic bluetoothCharacteristic2 = createCharacteristic("a", CHAR_UUID);
        assertTrue(bluetoothCharacteristic1.compareTo(bluetoothCharacteristic2) > 0);
    }

    /**
     * Tests compareTo with same service UUID but different characteristic UUIDs.
     */
    @Test
    void testCompareToSameServiceDifferentChar() {
        BluetoothCharacteristic bluetoothCharacteristic1 = createCharacteristic(SERVICE_UUID, "b");
        BluetoothCharacteristic bluetoothCharacteristic2 = createCharacteristic(SERVICE_UUID, "a");
        assertTrue(bluetoothCharacteristic1.compareTo(bluetoothCharacteristic2) > 0);
    }

    /**
     * Tests compareTo handles null properly.
     */
    @Test
    void testCompareToNull() {
        BluetoothCharacteristic bluetoothCharacteristic = createCharacteristic(SERVICE_UUID, CHAR_UUID);
        assertTrue(bluetoothCharacteristic.compareTo(null) > 0);
    }

    /**
     * Verifies that the class implements the Comparable interface.
     */
    @Test
    void testImplementsComparable() {
        BluetoothCharacteristic bluetoothCharacteristic = createCharacteristic(SERVICE_UUID, CHAR_UUID);
        assertInstanceOf(Comparable.class, bluetoothCharacteristic);
    }

    /**
     * Helper method to create a characteristic for testing.
     *
     * @param serviceUuid the service UUID
     * @param charUuid    the characteristic UUID
     * @return the created BluetoothCharacteristic
     */
    private static BluetoothCharacteristic createCharacteristic(String serviceUuid, String charUuid) {
        JsonObject jsonObject = new JsonObject();
        jsonObject.addProperty(BluetoothCharacteristic.SERVICE_UUID_JSON_KEY, serviceUuid);
        jsonObject.addProperty(BluetoothCharacteristic.CHARACTERISTICS_UUID_JSON_KEY, charUuid);
        JsonObject properties = new JsonObject();
        properties.addProperty(BluetoothCharacteristic.PROPERTIES_BROADCAST_JSON_KEY, true);
        properties.addProperty(BluetoothCharacteristic.PROPERTIES_READ_JSON_KEY, true);
        properties.addProperty(BluetoothCharacteristic.PROPERTIES_WRITE_WITHOUT_RESPONSE_JSON_KEY, true);
        properties.addProperty(BluetoothCharacteristic.PROPERTIES_WRITE_JSON_KEY, true);
        properties.addProperty(BluetoothCharacteristic.PROPERTIES_NOTIFY_JSON_KEY, true);
        properties.addProperty(BluetoothCharacteristic.PROPERTIES_INDICATE_JSON_KEY, true);
        jsonObject.add(BluetoothCharacteristic.CHARACTERISTICS_PROPERTIES_JSON_KEY, properties);
        return BluetoothCharacteristic.buildBluetoothCharacteristic(jsonObject);
    }
}
