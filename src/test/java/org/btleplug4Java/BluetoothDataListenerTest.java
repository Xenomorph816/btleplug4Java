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

import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests for the {@link BluetoothDataListener} interface behavior.
 */
class BluetoothDataListenerTest {

    /**
     * Tests compareTo when both listeners target the same characteristic UUID.
     */
    @Test
    void testCompareToEqual() {
        BluetoothDataListener a = createListener("uuid-1");
        BluetoothDataListener b = createListener("uuid-1");
        assertEquals(0, a.compareTo(b));
    }

    /**
     * Tests compareTo with different characteristic UUIDs.
     */
    @Test
    void testCompareToDifferent() {
        BluetoothDataListener a = createListener("b");
        BluetoothDataListener b = createListener("a");
        assertTrue(a.compareTo(b) > 0);
    }

    /**
     * Tests compareTo handles null properly.
     */
    @Test
    void testCompareToNull() {
        BluetoothDataListener a = createListener("uuid-1");
        assertTrue(a.compareTo(null) > 0);
    }

    /**
     * Verifies that the listener interface implements Comparable.
     */
    @Test
    void testImplementsComparable() {
        BluetoothDataListener listener = createListener("uuid-1");
        assertInstanceOf(Comparable.class, listener);
    }

    /**
     * Tests processing of data received from the characteristic.
     */
    @Test
    void testProcessData() {
        AtomicReference<byte[]> capturedData = new AtomicReference<>();
        AtomicReference<Integer> capturedLen = new AtomicReference<>();
        BluetoothDataListener listener = new BluetoothDataListener() {
            @Override
            public void processData(byte[] data, int len) {
                capturedData.set(data);
                capturedLen.set(len);
            }

            @Override
            public String getCharacteristicsUUID() {
                return "uuid-1";
            }
        };
        byte[] testData = new byte[]{1, 2, 3};
        listener.processData(testData, 3);
        assertArrayEquals(testData, capturedData.get());
        assertEquals(3, capturedLen.get());
    }

    /**
     * Helper method to create a basic data listener for a specific UUID.
     *
     * @param uuid the characteristic UUID to listen to
     * @return a test {@link BluetoothDataListener}
     */
    private static BluetoothDataListener createListener(String uuid) {
        return new BluetoothDataListener() {
            @Override
            public void processData(byte[] data, int len) {
            }

            @Override
            public String getCharacteristicsUUID() {
                return uuid;
            }
        };
    }
}
