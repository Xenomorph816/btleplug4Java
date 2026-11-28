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
package org.btleplug4Java.events;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests for the {@link BluetoothDataEventWriteToCharacteristics} class.
 */
class BluetoothDataEventWriteToCharacteristicsTest {

    /**
     * Verifies that the event is correctly built with the provided device ID, service UUID, characteristic UUID, and data.
     */
    @Test
    void testBuildEvent() {
        String deviceId = "device-1";
        String serviceUuid = "service-uuid-1";
        String charUuid = "char-uuid-1";
        byte[] data = "hello".getBytes(StandardCharsets.UTF_8);

        BluetoothDataEventWriteToCharacteristics event =
                BluetoothDataEventWriteToCharacteristics.buildBluetoothDataEventWriteToCharacteristics(
                        deviceId, serviceUuid, charUuid, data);

        assertEquals(deviceId, event.getDeviceId());
        assertEquals(serviceUuid, event.getServiceUUID());
        assertEquals(charUuid, event.getCharacteristicUUID());
        assertArrayEquals(data, event.getData());
        assertEquals(data.length, event.getDataLength());
    }

    /**
     * Verifies that the event is correctly built and handles empty data arrays properly.
     */
    @Test
    void testEmptyData() {
        byte[] data = new byte[0];
        BluetoothDataEventWriteToCharacteristics event =
                BluetoothDataEventWriteToCharacteristics.buildBluetoothDataEventWriteToCharacteristics(
                        "d", "s", "c", data);
        assertEquals(0, event.getDataLength());
        assertArrayEquals(data, event.getData());
    }

    /**
     * Verifies that the event correctly implements the {@link BluetoothDataEvent} interface.
     */
    @Test
    void testImplementsBluetoothDataEvent() {
        BluetoothDataEventWriteToCharacteristics event =
                BluetoothDataEventWriteToCharacteristics.buildBluetoothDataEventWriteToCharacteristics(
                        "d", "s", "c", new byte[]{1, 2, 3});
        assertInstanceOf(BluetoothDataEvent.class, event);
    }
}
