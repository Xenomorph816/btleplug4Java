package org.btleplug4Java;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;

/**
 * Tests for the JNA callback structure.
 * <p>
 * The field order is part of the native ABI, so a mismatch would silently break
 * every callback even though the Java code still compiles.
 * </p>
 */
class BlueToothCallbacksTest {

    @Test
    void fieldOrderMatchesNativeStructLayout() {
        BtleplugCallbacks.DeviceFoundCallBack deviceFound = mock(BtleplugCallbacks.DeviceFoundCallBack.class);
        BtleplugCallbacks.ConnectionCallBack connection = mock(BtleplugCallbacks.ConnectionCallBack.class);
        BtleplugCallbacks.DiscoveryCallBack discovery = mock(BtleplugCallbacks.DiscoveryCallBack.class);
        BtleplugCallbacks.DataWrittenToDeviceCallback writeComplete = mock(BtleplugCallbacks.DataWrittenToDeviceCallback.class);
        BtleplugCallbacks.DataReadCallBack dataRead = mock(BtleplugCallbacks.DataReadCallBack.class);
        BtleplugCallbacks.DataReceivedCallBack dataReceived = mock(BtleplugCallbacks.DataReceivedCallBack.class);
        BtleplugCallbacks.SubscribeCompleteCallBack subscribeComplete = mock(BtleplugCallbacks.SubscribeCompleteCallBack.class);
        BtleplugCallbacks.UnsubscribeCompleteCallBack unsubscribeComplete = mock(BtleplugCallbacks.UnsubscribeCompleteCallBack.class);
        BtleplugCallbacks.ErrorCallBack error = mock(BtleplugCallbacks.ErrorCallBack.class);

        BlueToothCallbacks callbacks = BlueToothCallbacks.buildBlueToothCallbacks(
                deviceFound,
                connection,
                discovery,
                writeComplete,
                dataRead,
                dataReceived,
                subscribeComplete,
                unsubscribeComplete,
                error);

        List<String> expectedOrder = Arrays.asList(
                "on_device_found",
                "on_connection_state",
                "on_discovery_complete",
                "on_write_complete",
                "on_data_read",
                "on_data_received",
                "on_subscribe_complete",
                "on_unsubscribe_complete",
                "on_error");

        assertEquals(expectedOrder, callbacks.getFieldOrder());

        assertSame(deviceFound, callbacks.on_device_found);
        assertSame(connection, callbacks.on_connection_state);
        assertSame(discovery, callbacks.on_discovery_complete);
        assertSame(writeComplete, callbacks.on_write_complete);
        assertSame(dataRead, callbacks.on_data_read);
        assertSame(dataReceived, callbacks.on_data_received);
        assertSame(subscribeComplete, callbacks.on_subscribe_complete);
        assertSame(unsubscribeComplete, callbacks.on_unsubscribe_complete);
        assertSame(error, callbacks.on_error);

        assertSame(deviceFound, callbacks.getDeviceFoundCallBack());
        assertSame(connection, callbacks.getConnectionCallBack());
        assertSame(discovery, callbacks.getDiscoveryCallBack());
        assertSame(writeComplete, callbacks.getDataWrittenToDeviceCallback());
        assertSame(dataRead, callbacks.getDataReadCallBack());
        assertSame(dataReceived, callbacks.getDataReceivedCallBack());
        assertSame(subscribeComplete, callbacks.getSubscribeCompleteCallBack());
        assertSame(unsubscribeComplete, callbacks.getUnsubscribeCompleteCallBack());
        assertSame(error, callbacks.getErrorCallBack());
    }
}
