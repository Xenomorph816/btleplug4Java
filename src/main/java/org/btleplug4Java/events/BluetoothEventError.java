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
 * Represents an error event in Bluetooth operations.
 */
public class BluetoothEventError implements BluetoothEvent {

    /** Error code used when no more specific code is available. */
    public static final int ERROR_CODE_UNKNOWN = 1;

    /**
     * Factory method to create a new BluetoothEventError.
     *
     * @param deviceID            the ID of the device associated with the error, may be {@code null}
     *                            for global/adapter errors
     * @param characteristicUUID  the UUID of the characteristic associated with the error, or
     *                            {@code null} when the failure is not tied to one
     * @param errorCode           the standardized asynchronous error code
     * @param errorMsg            the error message
     * @return a new instance of {@link BluetoothEventError}
     */
    public static BluetoothEventError buildBluetoothEventError(String deviceID,
                                                                String characteristicUUID,
                                                                int errorCode,
                                                                String errorMsg) {
        return new BluetoothEventError(deviceID, characteristicUUID, errorCode, errorMsg);
    }

    /**
     * Backwards-compatible factory for an error with an unknown code and no characteristic UUID.
     *
     * @param deviceID  the ID of the device associated with the error
     * @param errorMsg  the error message
     * @return a new instance of {@link BluetoothEventError}
     */
    public static BluetoothEventError buildBluetoothEventError(String deviceID, String errorMsg) {
        return new BluetoothEventError(deviceID, null, ERROR_CODE_UNKNOWN, errorMsg);
    }

    private final String deviceID;
    private final String characteristicUUID;
    private final int errorCode;
    private final String errorMessage;

    /**
     * Constructs a new BluetoothEventError.
     *
     * @param deviceID           The ID of the device associated with the error, may be {@code null}.
     * @param characteristicUUID The UUID of the characteristic associated with the error, or {@code null}.
     * @param errorCode          The standardized asynchronous error code.
     * @param errorMessage       The error message.
     */
    public BluetoothEventError(String deviceID,
                               String characteristicUUID,
                               int errorCode,
                               String errorMessage) {
        this.deviceID = deviceID;
        this.characteristicUUID = characteristicUUID;
        this.errorCode = errorCode;
        this.errorMessage = errorMessage;
    }

    /**
     * Backwards-compatible constructor for an error with an unknown code and no characteristic UUID.
     *
     * @param deviceID     The ID of the device associated with the error.
     * @param errorMessage The error message.
     */
    public BluetoothEventError(String deviceID, String errorMessage) {
        this(deviceID, null, ERROR_CODE_UNKNOWN, errorMessage);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String getDeviceId() {
        return deviceID;
    }

    /**
     * Gets the UUID of the characteristic associated with this error.
     *
     * @return the characteristic UUID, or {@code null} when the failure is not tied to one
     */
    public String getCharacteristicUUID() {
        return characteristicUUID;
    }

    /**
     * Gets the standardized asynchronous error code associated with this event.
     *
     * @return the error code
     */
    public int getErrorCode() {
        return errorCode;
    }

    /**
     * Gets the error message associated with this event.
     *
     * @return The error message.
     */
    public String getErrorMessage() {
        return errorMessage;
    }
}
