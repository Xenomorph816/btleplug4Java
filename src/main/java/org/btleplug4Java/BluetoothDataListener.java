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

/**
 * Listener interface for receiving data from a Bluetooth characteristic.
 * <p>
 * Implementations should register with a {@link BluetoothDevice} via the characteristic UUID
 * to receive asynchronous read and notification data.
 * </p>
 */
public interface BluetoothDataListener extends Comparable<BluetoothDataListener> {

    /**
     * Called when data is received from the characteristic.
     *
     * @param data the raw byte buffer
     * @param len  the number of valid bytes in the buffer
     */
    void processData(byte [] data, int len);

    /**
     * Returns the characteristic UUID this listener is registered for.
     *
     * @return the characteristic UUID string
     */
    String getCharacteristicsUUID();

    @Override
    default int compareTo(BluetoothDataListener bluetoothDataListener){
        int compareResult = 1;
        if(bluetoothDataListener != null){
           String referenceCharacteristicsUUID = getCharacteristicsUUID();
           String testCharacteristicsUUID = bluetoothDataListener.getCharacteristicsUUID();
           compareResult = referenceCharacteristicsUUID.compareTo(testCharacteristicsUUID);
        }
        return compareResult;
    }
}
