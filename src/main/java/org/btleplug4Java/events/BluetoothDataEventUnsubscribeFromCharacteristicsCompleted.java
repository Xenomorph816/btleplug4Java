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
 * Event fired when an unsubscribe operation (disable notification/indication) on a GATT characteristic has completed.
 */
public class BluetoothDataEventUnsubscribeFromCharacteristicsCompleted implements BluetoothEvent{

    /**
     * Factory method that creates an unsubscribe-characteristic completed event.
     *
     * @param deviceId           the target device ID
     * @param characteristicUUID the characteristic UUID
     * @param status             whether the operation completed successfully
     * @return a new {@code BluetoothDataEventUnsubscribeFromCharacteristicsCompleted}
     */
    public static BluetoothDataEventUnsubscribeFromCharacteristicsCompleted buildBluetoothDataEventUnsubscribeFromCharacteristicsCompleted(String deviceId, String characteristicUUID, boolean status){
        return new BluetoothDataEventUnsubscribeFromCharacteristicsCompleted(deviceId, characteristicUUID, status);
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
     * Whether the operation completed successfully.
     */
    private final boolean status;

    private BluetoothDataEventUnsubscribeFromCharacteristicsCompleted(String deviceId,
                                                                  String characteristicUUID,
                                                                  boolean status) {
        this.deviceId = deviceId;
        this.characteristicUUID = characteristicUUID;
        this.status = status;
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
     * Returns whether the operation completed successfully.
     *
     * @return true if successful, false otherwise
     */
    public boolean getStatus() {
        return status;
    }

}
