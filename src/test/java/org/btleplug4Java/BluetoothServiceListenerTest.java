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

import org.btleplug4Java.events.BluetoothDeviceFoundEvent;
import org.btleplug4Java.events.BluetoothEventError;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests for the {@link BluetoothServiceListener} interface behavior.
 */
class BluetoothServiceListenerTest {

    /**
     * Tests compareTo when both listeners target the same service UUID.
     */
    @Test
    void testCompareToEqual() {
        BluetoothServiceListener a = createListener("service-uuid-1");
        BluetoothServiceListener b = createListener("service-uuid-1");
        assertEquals(0, a.compareTo(b));
    }

    /**
     * Tests compareTo with different service UUIDs.
     */
    @Test
    void testCompareToDifferent() {
        BluetoothServiceListener a = createListener("b");
        BluetoothServiceListener b = createListener("a");
        assertTrue(a.compareTo(b) > 0);
    }

    /**
     * Tests compareTo handles null properly.
     */
    @Test
    void testCompareToNull() {
        BluetoothServiceListener a = createListener("service-uuid-1");
        assertTrue(a.compareTo(null) > 0);
    }

    /**
     * Verifies that the listener interface implements Comparable.
     */
    @Test
    void testImplementsComparable() {
        BluetoothServiceListener listener = createListener("uuid-1");
        assertInstanceOf(Comparable.class, listener);
    }

    /**
     * Tests processing a Bluetooth device found event.
     */
    @Test
    void testProcessBluetoothDeviceFoundEvent() {
        AtomicReference<BluetoothDeviceFoundEvent> capturedEvent = new AtomicReference<>();
        BluetoothServiceListener listener = new BluetoothServiceListener() {
            @Override
            public void processBluetoothDeviceFoundEvent(BluetoothDeviceFoundEvent bluetoothDeviceFoundEvent) {
                capturedEvent.set(bluetoothDeviceFoundEvent);
            }

            @Override
            public void processOnDiscoveryComplete(BluetoothDevice bluetoothDevice) {

            }

            @Override
            public void processOnError(BluetoothEventError bluetoothEventError) {

            }

            @Override
            public String getServiceUUID() {
                return "service-uuid-1";
            }
        };
        BluetoothDeviceFoundEvent event = BluetoothDeviceFoundEvent.buildBluetoothDeviceFoundEvent(
                "id", "name", (short) -50, Set.of("s1"));
        listener.processBluetoothDeviceFoundEvent(event);
        assertSame(event, capturedEvent.get());
    }

    /**
     * Tests processing when device discovery is complete.
     */
    @Test
    void testProcessOnDiscoveryComplete() {
        AtomicReference<BluetoothDevice> capturedDevice = new AtomicReference<>();
        BluetoothServiceListener listener = new BluetoothServiceListener() {
            @Override
            public void processBluetoothDeviceFoundEvent(BluetoothDeviceFoundEvent bluetoothDeviceFoundEvent) {
            }

            @Override
            public void processOnDiscoveryComplete(BluetoothDevice bluetoothDevice) {
                capturedDevice.set(bluetoothDevice);
            }

            @Override
            public void processOnError(BluetoothEventError bluetoothEventError) {
            }

            @Override
            public String getServiceUUID() {
                return "service-uuid-1";
            }
        };
        BluetoothDevice device = new BluetoothDevice("id", "name");
        listener.processOnDiscoveryComplete(device);
        assertSame(device, capturedDevice.get());
    }

    /**
     * Tests processing an error event.
     */
    @Test
    void testProcessOnError() {
        AtomicReference<BluetoothEventError> capturedError = new AtomicReference<>();
        BluetoothServiceListener listener = new BluetoothServiceListener() {
            @Override
            public void processBluetoothDeviceFoundEvent(BluetoothDeviceFoundEvent bluetoothDeviceFoundEvent) {
            }

            @Override
            public void processOnDiscoveryComplete(BluetoothDevice bluetoothDevice) {
            }

            @Override
            public void processOnError(BluetoothEventError bluetoothEventError) {
                capturedError.set(bluetoothEventError);
            }

            @Override
            public String getServiceUUID() {
                return "service-uuid-1";
            }
        };
        BluetoothEventError error = BluetoothEventError.buildBluetoothEventError("id", "error message");
        listener.processOnError(error);
        assertSame(error, capturedError.get());
    }

     /**
     * @param uuid the service UUID to listen to
     * @return a test {@link BluetoothServiceListener}
     */
    private static BluetoothServiceListener createListener(String uuid) {
        return new BluetoothServiceListener() {
            @Override
            public void processBluetoothDeviceFoundEvent(BluetoothDeviceFoundEvent bluetoothDeviceFoundEvent) {
            }

            @Override
            public void processOnDiscoveryComplete(BluetoothDevice bluetoothDevice) {

            }

            @Override
            public void processOnError(BluetoothEventError bluetoothEventError) {

            }

            @Override
            public String getServiceUUID() {
                return uuid;
            }
        };
    }
}
