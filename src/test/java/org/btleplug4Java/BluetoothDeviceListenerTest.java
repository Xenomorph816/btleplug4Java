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
 * Tests for the {@link BluetoothDeviceListener} interface behavior.
 */
class BluetoothDeviceListenerTest {

    /**
     * Tests processing a Bluetooth device found event.
     */
    @Test
    void testProcessBluetoothDeviceFoundEvent() {
        AtomicReference<BluetoothDeviceFoundEvent> capturedEvent = new AtomicReference<>();
        BluetoothDeviceListener listener = new BluetoothDeviceListener() {
            @Override
            public void processBluetoothDeviceFoundEvent(BluetoothDeviceFoundEvent bluetoothDeviceFoundEvent) {
                capturedEvent.set(bluetoothDeviceFoundEvent);
            }

            @Override
            public void processDiscoveryComplete(BluetoothDevice bluetoothDevice) {
            }

            @Override
            public void processOnError(BluetoothEventError bluetoothEventError) {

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
    void testProcessDiscoveryComplete() {
        AtomicReference<BluetoothDevice> capturedDevice = new AtomicReference<>();
        BluetoothDeviceListener listener = new BluetoothDeviceListener() {
            @Override
            public void processBluetoothDeviceFoundEvent(BluetoothDeviceFoundEvent bluetoothDeviceFoundEvent) {
            }

            @Override
            public void processDiscoveryComplete(BluetoothDevice bluetoothDevice) {
                capturedDevice.set(bluetoothDevice);
            }

            @Override
            public void processOnError(BluetoothEventError bluetoothEventError) {
            }
        };
        BluetoothDevice device = new BluetoothDevice("id", "name");
        listener.processDiscoveryComplete(device);
        assertSame(device, capturedDevice.get());
    }

    /**
     * Tests processing an error event.
     */
    @Test
    void testProcessOnError() {
        AtomicReference<BluetoothEventError> capturedError = new AtomicReference<>();
        BluetoothDeviceListener listener = new BluetoothDeviceListener() {
            @Override
            public void processBluetoothDeviceFoundEvent(BluetoothDeviceFoundEvent bluetoothDeviceFoundEvent) {
            }

            @Override
            public void processDiscoveryComplete(BluetoothDevice bluetoothDevice) {
            }

            @Override
            public void processOnError(BluetoothEventError bluetoothEventError) {
                capturedError.set(bluetoothEventError);
            }
        };
        BluetoothEventError error = BluetoothEventError.buildBluetoothEventError("id", "error message");
        listener.processOnError(error);
        assertSame(error, capturedError.get());
    }

}
