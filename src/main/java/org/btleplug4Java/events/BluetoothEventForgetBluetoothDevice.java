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

import org.btleplug4Java.BluetoothDevice;

/**
 * Event requesting a specific bluetooth device be forgotten.
 */
public class BluetoothEventForgetBluetoothDevice implements BluetoothEvent{

    /**
     * Factory method to create a forget-device event.
     *
     * @param bluetoothDevice the Bluetooth device to be forgotten
     * @return a new {@code BluetoothEventForgetBluetoothDevice}
     */
    public static BluetoothEventForgetBluetoothDevice buildBluetoothEventForgetBluetoothDevice(BluetoothDevice bluetoothDevice){
        return new BluetoothEventForgetBluetoothDevice(bluetoothDevice);
    }

    /**
     * The Bluetooth device to be forgotten.
     */
    private final BluetoothDevice bluetoothDevice;

    private BluetoothEventForgetBluetoothDevice(BluetoothDevice bluetoothDevice){
        this.bluetoothDevice = bluetoothDevice;
    }

    /**
     * Returns the Bluetooth device to be forgotten.
     *
     * @return the Bluetooth device
     */
    public BluetoothDevice getBluetoothDevice(){
        return bluetoothDevice;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String getDeviceId() {
        BluetoothDevice bluetoothDevice = getBluetoothDevice();
        return bluetoothDevice.getDeviceID();
    }
}
