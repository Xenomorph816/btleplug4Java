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

/**
 * Listener interface for receiving device-found events filtered by a specific GATT service UUID.
 * <p>
 * Implementations register with {@link BluetoothManager} to be notified when a device
 * advertising the matching service is discovered during scanning.
 * </p>
 */
public interface BluetoothServiceListener extends Comparable<BluetoothServiceListener> {

    /**
     * Called when a Bluetooth device advertising the registered service UUID is found.
     *
     * @param bluetoothDeviceFoundEvent the event containing device details
     */
    void processBluetoothDeviceFoundEvent(BluetoothDeviceFoundEvent bluetoothDeviceFoundEvent);

    /**
     * Called when discovery is completed for a Bluetooth device.
     *
     * @param bluetoothDevice the Bluetooth device that has finished the discovery process
     */
    void processOnDiscoveryComplete(BluetoothDevice bluetoothDevice);

    /**
     * Called when an error occurs during a Bluetooth operation or on the adapter.
     *
     * @param bluetoothEventError the BluetoothEventError that contains the device ID (may be
     *                            {@code null} for global errors), the optional characteristic UUID,
     *                            the error code, and the associated error message
     */
    void processOnError(BluetoothEventError bluetoothEventError);


    /**
     * Returns the service UUID this listener is interested in.
     *
     * @return the service UUID string
     */
    String getServiceUUID();

    @Override
    default int compareTo(BluetoothServiceListener bluetoothServiceListener){
        int compareResult = 1;
        if(bluetoothServiceListener != null){
           String referenceServiceUUID = getServiceUUID();
           String testServiceUUID = bluetoothServiceListener.getServiceUUID();
           compareResult = referenceServiceUUID.compareTo(testServiceUUID);
        }
        return compareResult;
    }
}
