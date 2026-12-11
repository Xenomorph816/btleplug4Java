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

import com.sun.jna.Callback;
import com.sun.jna.Pointer;

/**
 * Defines the JNA callback interfaces used to receive asynchronous events from the native btleplug library.
 * <p>
 * Each inner interface maps to a C function pointer in the native struct and is invoked when the corresponding
 * native event occurs (device found, connected, data received, etc.).
 * </p>
 */
public interface BtleplugCallbacks {

    /**
     * Callback interface invoked when a Bluetooth device is discovered during a scan.
     */
    interface DeviceFoundCallBack extends Callback {
        /**
         * Callback invoked when a Bluetooth device is discovered during a scan.
         *
         * @param id                the device identifier
         * @param name              the human-readable device name, may be empty
         * @param rssi              the Received Signal Strength Indicator in dBm
         * @param servicesPointer   pointer to an array of null-terminated service UUID strings
         * @param servicesCount     the number of service UUIDs in the array (u32)
         */
        void invoke(String id, String name, short rssi, Pointer servicesPointer, int servicesCount);
    }

    /**
     * Callback interface invoked when the connection state of a device changes.
     */
    interface ConnectionCallBack extends Callback {
        /**
         * Callback invoked when the connection state of a device changes.
         *
         * @param deviceId  the device identifier
         * @param connected {@code 1} if connected, {@code 0} if disconnected
         */
        void invoke(String deviceId, byte connected);
    }

    /**
     * Callback interface invoked when GATT service/characteristic discovery completes for a device.
     */
    interface DiscoveryCallBack extends Callback {
        /**
         * Callback invoked when GATT service/characteristic discovery completes for a device.
         *
         * @param deviceId           the device identifier
         * @param characteristicsJson JSON string describing the discovered characteristics
         */
        void invoke(String deviceId, String characteristicsJson);
    }

    /**
     * Callback interface invoked when data has been written to a device characteristic.
     */
    interface DataWrittenToDeviceCallback extends Callback {
        /**
         * Callback invoked when data has been written to a characteristic.
         *
         * @param deviceId           the device identifier
         * @param characteristics_uuid the characteristic UUID
         * @param data               pointer to the byte buffer that was written
         * @param len                number of bytes written
         */
        void invoke(String deviceId, String characteristics_uuid, Pointer data, int len);
    }

    /**
     * Callback interface invoked when data is read from a device characteristic.
     */
    interface DataReadCallBack extends Callback {
        /**
         * Callback invoked when an explicit read from a characteristic completes.
         *
         * @param deviceId           the device identifier
         * @param characteristics_uuid the characteristic UUID
         * @param data               pointer to the byte buffer read from the characteristic
         * @param len                number of bytes read
         */
        void invoke(String deviceId, String characteristics_uuid, Pointer data, int len);
    }

    /**
     * Callback interface invoked when data is received from a device characteristic via a subscription.
     */
    interface DataReceivedCallBack extends Callback {
        /**
         * Callback invoked when a notification or indication is received for a subscribed characteristic.
         *
         * @param deviceId           the device identifier
         * @param characteristics_uuid the characteristic UUID
         * @param data               pointer to the received byte buffer
         * @param len                number of bytes received
         */
        void invoke(String deviceId, String characteristics_uuid, Pointer data, int len);
    }

    /**
     * Callback interface invoked when a subscribe operation completes.
     */
    interface SubscribeCompleteCallBack extends Callback {
        /**
         * Callback invoked when a subscribe operation (enable notification/indication) completes.
         *
         * @param deviceId           the device identifier
         * @param characteristics_uuid the characteristic UUID
         * @param success            {@code 1} if subscription succeeded, {@code 0} otherwise
         */
        void invoke(String deviceId, String characteristics_uuid, byte success);
    }

    /**
     * Callback interface invoked when an unsubscribe operation completes.
     */
    interface UnsubscribeCompleteCallBack extends Callback {
        /**
         * Callback invoked when an unsubscribe operation (disable notification/indication) completes.
         *
         * @param deviceId           the device identifier
         * @param characteristics_uuid the characteristic UUID
         * @param success            {@code 1} if unsubscription succeeded, {@code 0} otherwise
         */
        void invoke(String deviceId, String characteristics_uuid, byte success);
    }

    /**
     * Callback interface invoked when an error occurs during a Bluetooth operation.
     */
    interface ErrorCallBack extends Callback {
        /**
         * Callback invoked when an error occurs during a Bluetooth operation.
         *
         * @param deviceId            the device identifier, may be {@code null} for global errors
         * @param characteristicsUuid the characteristic UUID associated with the failure, may be
         *                            {@code null} when the failure is not tied to a characteristic
         * @param errorCode           the standardized asynchronous error code (a positive value)
         * @param errorMessage        a human-readable error description
         */
        void invoke(String deviceId, String characteristicsUuid, int errorCode, String errorMessage);
    }

    /**
     * Returns the {@link DeviceFoundCallBack}.
     *
     * @return the device-found callback
     */
    DeviceFoundCallBack getDeviceFoundCallBack();

    /**
     * Returns the {@link ConnectionCallBack}.
     *
     * @return the connection-state-change callback
     */
    ConnectionCallBack getConnectionCallBack();

    /**
     * Returns the {@link DiscoveryCallBack}.
     *
     * @return the discovery-complete callback
     */
    DiscoveryCallBack getDiscoveryCallBack();

    /**
     * Returns the {@link DataWrittenToDeviceCallback}.
     *
     * @return the write-complete callback
     */
    DataWrittenToDeviceCallback getDataWrittenToDeviceCallback();

    /**
     * Returns the {@link DataReadCallBack}.
     *
     * @return the read-complete callback
     */
    DataReadCallBack getDataReadCallBack();

    /**
     * Returns the {@link DataReceivedCallBack}.
     *
     * @return the data-received callback
     */
    DataReceivedCallBack getDataReceivedCallBack();

    /**
     * Returns the {@link SubscribeCompleteCallBack}.
     *
     * @return the subscribe-complete callback
     */
    SubscribeCompleteCallBack getSubscribeCompleteCallBack();

    /**
     * Returns the {@link UnsubscribeCompleteCallBack}.
     *
     * @return the unsubscribe-complete callback
     */
    UnsubscribeCompleteCallBack getUnsubscribeCompleteCallBack();

    /**
     * Returns the {@link ErrorCallBack}.
     *
     * @return the error callback
     */
    ErrorCallBack getErrorCallBack();

}
