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
import com.sun.jna.Structure;

import java.util.Arrays;
import java.util.List;

/**
 * JNA {@link Structure} that mirrors the C struct containing function pointers for all Bluetooth callbacks.
 * <p>
 * Each public field corresponds to a field in the native struct and holds a JNA {@link Callback} reference.
 * The field order must match the native struct layout exactly.
 * </p>
 */
public class BlueToothCallbacks extends Structure implements BtleplugCallbacks {

    /**
     * Factory method that creates a {@code BlueToothCallbacks} instance populated with the given callbacks.
     *
     * @param deviceFoundCallBack        callback for device discovery events
     * @param connectionCallBack         callback for connection state changes
     * @param discoveryCallBack          callback for GATT discovery completion
     * @param dataWrittenToDeviceCallback callback for write operation completion
     * @param dataReadCallback            callback for read operation
     * @param dataReceivedCallBack        callback for incoming data from subscriptions (notifications / indications)
     * @param subscribeCompleteCallBack   callback for subscribe completion
     * @param unsubscribeCompleteCallBack callback for unsubscribe completion
     * @param errorCallBack               callback for error events
     * @return a new {@code BlueToothCallbacks} instance
     */
    public static BlueToothCallbacks buildBlueToothCallbacks(DeviceFoundCallBack deviceFoundCallBack,
                                                             ConnectionCallBack connectionCallBack,
                                                             DiscoveryCallBack discoveryCallBack,
                                                             DataWrittenToDeviceCallback dataWrittenToDeviceCallback,
                                                             DataReadCallBack dataReadCallback,
                                                             DataReceivedCallBack dataReceivedCallBack,
                                                             SubscribeCompleteCallBack subscribeCompleteCallBack,
                                                             UnsubscribeCompleteCallBack unsubscribeCompleteCallBack,
                                                             ErrorCallBack errorCallBack){
        return new BlueToothCallbacks(deviceFoundCallBack,
                connectionCallBack,
                discoveryCallBack,
                dataWrittenToDeviceCallback,
                dataReadCallback,
                dataReceivedCallBack,
                subscribeCompleteCallBack,
                unsubscribeCompleteCallBack,
                errorCallBack);
    }

    /** Callback invoked when a device is discovered during scanning. */
    public DeviceFoundCallBack on_device_found;
    /** Callback invoked when a device connects or disconnects. */
    public ConnectionCallBack on_connection_state;
    /** Callback invoked when GATT characteristic discovery completes. */
    public DiscoveryCallBack on_discovery_complete;
    /** Callback invoked when a write operation to a characteristic completes. */
    public DataWrittenToDeviceCallback on_write_complete;
    /** Callback invoked when data is read from a characteristic. */
    public DataReadCallBack on_data_read;
    /** Callback invoked when data is received from a characteristic via a subscription. */
    public DataReceivedCallBack on_data_received;
    /** Callback invoked when a subscribe operation completes. */
    public SubscribeCompleteCallBack on_subscribe_complete;
    /** Callback invoked when an unsubscribe operation completes. */
    public UnsubscribeCompleteCallBack on_unsubscribe_complete;
    /** Callback invoked when an error occurs. */
    public ErrorCallBack on_error;

    @Override
    protected List<String> getFieldOrder() {
        return Arrays.asList(
                "on_device_found",
                "on_connection_state",
                "on_discovery_complete",
                "on_write_complete",
                "on_data_read",
                "on_data_received",
                "on_subscribe_complete",
                "on_unsubscribe_complete",
                "on_error"
        );
    }

    /**
     * Constructs a {@code BlueToothCallbacks} with all required callbacks.
     *
     * @param on_device_found        device-found callback
     * @param on_connection_state    connection-state callback
     * @param on_discovery_complete  discovery-complete callback
     * @param on_write_complete      write-complete callback
     * @param on_data_read           read-complete callback
     * @param on_data_received       data-received callback
     * @param on_subscribe_complete  subscribe-complete callback
     * @param on_unsubscribe_complete unsubscribe-complete callback
     * @param on_error               error callback
     */
    public BlueToothCallbacks(DeviceFoundCallBack on_device_found,
                              ConnectionCallBack on_connection_state,
                              DiscoveryCallBack on_discovery_complete,
                              DataWrittenToDeviceCallback on_write_complete,
                              DataReadCallBack on_data_read,
                              DataReceivedCallBack on_data_received,
                              SubscribeCompleteCallBack on_subscribe_complete,
                              UnsubscribeCompleteCallBack on_unsubscribe_complete,
                              ErrorCallBack on_error) {
        this.on_device_found = on_device_found;
        this.on_connection_state = on_connection_state;
        this.on_discovery_complete = on_discovery_complete;
        this.on_write_complete = on_write_complete;
        this.on_data_read = on_data_read;
        this.on_data_received = on_data_received;
        this.on_subscribe_complete = on_subscribe_complete;
        this.on_unsubscribe_complete = on_unsubscribe_complete;
        this.on_error = on_error;
    }

    @Override
    public DeviceFoundCallBack getDeviceFoundCallBack() {
        return on_device_found;
    }

    @Override
    public ConnectionCallBack getConnectionCallBack() {
        return on_connection_state;
    }

    @Override
    public DiscoveryCallBack getDiscoveryCallBack() {
        return on_discovery_complete;
    }

    @Override
    public DataWrittenToDeviceCallback getDataWrittenToDeviceCallback() {
        return on_write_complete;
    }

    @Override
    public DataReadCallBack getDataReadCallBack() {
        return on_data_read;
    }

    @Override
    public DataReceivedCallBack getDataReceivedCallBack() {
        return on_data_received;
    }

    @Override
    public SubscribeCompleteCallBack getSubscribeCompleteCallBack() {
        return on_subscribe_complete;
    }

    @Override
    public UnsubscribeCompleteCallBack getUnsubscribeCompleteCallBack() {
        return on_unsubscribe_complete;
    }

    @Override
    public ErrorCallBack getErrorCallBack() {
        return on_error;
    }

}
