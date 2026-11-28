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

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests for the {@link BluetoothDeviceFoundEvent} class.
 */
class BluetoothDeviceFoundEventTest {

    /**
     * Verifies that the event is correctly built with the provided device ID, name, RSSI, and services.
     */
    @Test
    void testBuildEvent() {
        String id = "device-1";
        String name = "Test Device";
        short rssi = -60;
        Set<String> services = Set.of("service-1", "service-2");

        BluetoothDeviceFoundEvent event = BluetoothDeviceFoundEvent.buildBluetoothDeviceFoundEvent(id, name, rssi, services);

        assertEquals(id, event.getDeviceId());
        assertEquals(name, event.getName());
        assertEquals(rssi, event.getRssi());
        assertEquals(services, event.getSetOfServices());
    }

    /**
     * Verifies that the event is correctly built and handles an empty set of services properly.
     */
    @Test
    void testEmptyServices() {
        BluetoothDeviceFoundEvent event = BluetoothDeviceFoundEvent.buildBluetoothDeviceFoundEvent(
                "id", "name", (short) -70, Set.of());
        assertTrue(event.getSetOfServices().isEmpty());
    }

    /**
     * Verifies the single-service factory overload wraps the service UUID in a set.
     */
    @Test
    void testSingleServiceOverload() {
        BluetoothDeviceFoundEvent event = BluetoothDeviceFoundEvent.buildBluetoothDeviceFoundEvent(
                "id", "name", (short) -55, "service-1");

        assertEquals(Set.of("service-1"), event.getSetOfServices());
    }
}
