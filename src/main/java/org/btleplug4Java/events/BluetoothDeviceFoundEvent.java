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

import java.util.Set;
import java.util.concurrent.ConcurrentSkipListSet;

/**
 * Event fired when a Bluetooth device is discovered during scanning.
 * <p>
 * Contains the device identifier, human-readable name, signal strength (RSSI),
 * and the set of service UUIDs the device advertises.
 * </p>
 */
public class BluetoothDeviceFoundEvent implements BluetoothEvent {

    /**
     * Factory method that creates a device-found event.
     *
     * @param id            the device identifier (MAC or UUID)
     * @param name          the human-readable device name
     * @param rssi          the signal strength in dBm
     * @param setOfServices the set of advertised service UUIDs
     * @return a new {@code BluetoothDeviceFoundEvent}
     */
    public static BluetoothDeviceFoundEvent buildBluetoothDeviceFoundEvent(String id,
                                                                           String name,
                                                                           short rssi,
                                                                           Set<String> setOfServices){
        return new BluetoothDeviceFoundEvent(id, name, rssi, setOfServices);
    }

    /**
     * Factory method that creates a device-found event with a single service UUID.
     *
     * @param id          the device identifier (MAC or UUID)
     * @param name        the human-readable device name
     * @param rssi        the signal strength in dBm
     * @param serviceUUID the advertised service UUID
     * @return a new {@code BluetoothDeviceFoundEvent}
     */
    public static BluetoothDeviceFoundEvent buildBluetoothDeviceFoundEvent(String id,
                                                                            String name,
                                                                            short rssi,
                                                                            String serviceUUID){

        Set<String> setOfServices = new ConcurrentSkipListSet<>();
        setOfServices.add(serviceUUID);
        return BluetoothDeviceFoundEvent.buildBluetoothDeviceFoundEvent(id,name,rssi,setOfServices);
    }

    /**
     * The device identifier (MAC or UUID).
     */
    private final String id;
    /**
     * The human-readable device name.
     */
    private final String name;
    /**
     * The signal strength in dBm.
     */
    private final short rssi;
    /**
     * The set of advertised service UUIDs.
     */
    private final Set<String> setOfServices;

    /**
     * Constructs a device-found event.
     *
     * @param id            the device identifier
     * @param name          the device name
     * @param rssi          the RSSI value
     * @param setOfServices the service UUIDs
     */
    private BluetoothDeviceFoundEvent(String id,
                                     String name,
                                     short rssi,
                                     Set<String> setOfServices) {
        this.id = id;
        this.name = name;
        this.rssi = rssi;
        this.setOfServices = setOfServices;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String getDeviceId() {
        return id;
    }

    /**
     * Returns the human-readable device name.
     *
     * @return the device name
     */
    public String getName() {
        return name;
    }

    /**
     * Returns the Received Signal Strength Indicator in dBm.
     *
     * @return the RSSI value
     */
    public short getRssi() {
        return rssi;
    }

    /**
     * Returns the set of advertised service UUIDs.
     *
     * @return the service UUIDs
     */
    public Set<String> getSetOfServices() {
        return setOfServices;
    }

}
