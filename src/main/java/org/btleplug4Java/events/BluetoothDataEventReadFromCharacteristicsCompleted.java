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

/**
 * Event fired when a read operation on a GATT characteristic has completed.
 * <p>
 * Contains the device ID, characteristic UUID, and the data retrieved.
 * </p>
 */
public class BluetoothDataEventReadFromCharacteristicsCompleted implements BluetoothEvent{

    /**
     * Factory method that creates a read-characteristic completed event.
     *
     * @param deviceId           the target device ID
     * @param characteristicUUID the characteristic UUID
     * @param data               the data read from the characteristic
     * @param dataLen            the length of the data read from the characteristic
     * @return a new {@code BluetoothDataEventReadFromCharacteristicsCompleted}
     */
    public static BluetoothDataEventReadFromCharacteristicsCompleted bluetoothDataEventReadFromCharacteristicsCompleted(String deviceId,
                                                                                                                         String characteristicUUID,
                                                                                                                         byte[] data,
                                                                                                                         int dataLen){

        return new BluetoothDataEventReadFromCharacteristicsCompleted(deviceId,characteristicUUID,data,dataLen);
    }


    /**
     * The target device ID.
     */
    private final String deviceId;
    /**
     * The characteristic UUID.
     */
    private final String characteristicUUID;
    /**
     * The data read from the characteristic.
     */
    private final byte[] data;
    /**
     * The length of the data read from the characteristic.
     */
    private final int dataLen;

    private BluetoothDataEventReadFromCharacteristicsCompleted(String deviceId,
                                                               String characteristicUUID,
                                                               byte[] data,
                                                               int dataLen) {
        this.deviceId = deviceId;
        this.characteristicUUID = characteristicUUID;
        this.data = data;
        this.dataLen = dataLen;
    }


    /**
     * {@inheritDoc}
     */
    @Override
    public String getDeviceId() {
        return deviceId;
    }

    /**
     * Returns the characteristic UUID.
     *
     * @return the characteristic UUID
     */
    public String getCharacteristicsUUID() {
        return characteristicUUID;
    }

    /**
     * Returns the data read from the characteristic.
     *
     * @return the byte array containing the data
     */
    public byte[] getData() {
        return data;
    }

    /**
     * Returns the length of the data read from the characteristic.
     *
     * @return the length of the data
     */
    public int getDataLen() {
        return dataLen;
    }
}
