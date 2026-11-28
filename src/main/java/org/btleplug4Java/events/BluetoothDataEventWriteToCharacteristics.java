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
 * Event requesting a write operation on a GATT characteristic.
 * <p>
 * Enqueued by application code and processed by the event loop, which writes
 * the provided data to the target characteristic.
 * </p>
 */
public class BluetoothDataEventWriteToCharacteristics implements BluetoothDataEvent {

    /**
     * Factory method to create a write-characteristic event.
     *
     * @param deviceId           the target device ID
     * @param serviceUUID        the parent GATT service UUID
     * @param characteristicUUID the characteristic UUID to write to
     * @param data               the byte array to write
     * @return a new {@code BluetoothDataEventWriteToCharacteristics}
     */
    public static BluetoothDataEventWriteToCharacteristics buildBluetoothDataEventWriteToCharacteristics(String deviceId, String serviceUUID, String characteristicUUID, byte[] data){
        return new BluetoothDataEventWriteToCharacteristics(deviceId, serviceUUID, characteristicUUID, data);
    }

    /**
     * The target device ID.
     */
    private final String deviceId;
    /**
     * The parent GATT service UUID.
     */
    private final String serviceUUID;
    /**
     * The characteristic UUID to write to.
     */
    private final String characteristicUUID;
    /**
     * The byte array to write.
     */
    private final byte[] data;
    /**
     * The length of the data to be written.
     */
    private final int dataLength;

    /**
     * Constructs a write event.
     *
     * @param deviceId           the target device ID
     * @param serviceUUID        the service UUID
     * @param characteristicUUID the characteristic UUID
     * @param data               the data to write
     */
    public BluetoothDataEventWriteToCharacteristics(String deviceId, String serviceUUID, String characteristicUUID, byte[] data){
        this.deviceId = deviceId;
        this.serviceUUID = serviceUUID;
        this.characteristicUUID = characteristicUUID;
        this.data = data;
        this.dataLength = data.length;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String getDeviceId() {
        return deviceId;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String getCharacteristicUUID() {
        return characteristicUUID;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String getServiceUUID() {
        return serviceUUID;
    }

    /**
     * Returns the data to be written.
     *
     * @return the byte array
     */
    public byte[] getData() {
        return data;
    }

    /**
     * Returns the length of the data to be written.
     *
     * @return the number of bytes
     */
    public int getDataLength() {
        return dataLength;
    }

}
