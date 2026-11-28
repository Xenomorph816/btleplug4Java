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
 * Data class representing a Bluetooth event that contains processed data.
 */
public class BluetoothEventProcessData implements BluetoothEvent{

    /**
     * Factory method to create a new instance of {@link BluetoothEventProcessData}.
     *
     * @param deviceID           the unique identifier of the Bluetooth device
     * @param characteristicUUID the UUID of the characteristic that triggered the event
     * @param data               the raw byte data received
     * @param isExplicitRead     the boolean that determines if the data is from an explicit read or a notification
     * @return a new {@code BluetoothEventProcessData}
     */
    public static BluetoothEventProcessData buildBluetoothDataEventProcessData(String deviceID,
                                                                                 String characteristicUUID,
                                                                                 byte[] data,
                                                                               boolean isExplicitRead){
        return new BluetoothEventProcessData(deviceID,characteristicUUID,data,isExplicitRead);
    }

    private final String deviceID;
    private final String characteristicUUID;
    private final byte[] data;
    private final boolean isExplicitRead;

    private BluetoothEventProcessData(String deviceID,
                                      String characteristicUUID,
                                      byte[] data,
                                      boolean isExplicitRead){
        this.deviceID = deviceID;
        this.characteristicUUID = characteristicUUID;
        this.data = data;
        this.isExplicitRead = isExplicitRead;
    }

    /**
     * Gets the raw byte data associated with this event.
     *
     * @return The byte array containing the data.
     */
    public byte[] getData(){
        return data;
    }

    /**
     * Gets the UUID of the characteristic associated with this event.
     *
     * @return The characteristic UUID string.
     */
    public String getCharacteristicsUUID() {
        return characteristicUUID;
    }


    /**
     * Gets the boolean associated with this event that indicates if it is from an explicit read or a notification.
     *
     * @return The is Explicit Read boolean.
     */
    public boolean isExplicitRead() {
        return isExplicitRead;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String getDeviceId() {
        return deviceID;
    }
}
