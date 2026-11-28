package org.btleplug4Java;

import org.btleplug4Java.events.BluetoothDataEventReadFromCharacteristics;
import org.btleplug4Java.events.BluetoothDataEventReadFromCharacteristicsCompleted;
import org.btleplug4Java.events.BluetoothDataEventSubscribeToCharacteristics;
import org.btleplug4Java.events.BluetoothDataEventSubscribeToCharacteristicsCompleted;
import org.btleplug4Java.events.BluetoothDataEventUnsubscribeFromCharacteristics;
import org.btleplug4Java.events.BluetoothDataEventUnsubscribeFromCharacteristicsCompleted;
import org.btleplug4Java.events.BluetoothDataEventWriteToCharacteristics;
import org.btleplug4Java.events.BluetoothDataEventWriteToCharacteristicsCompleted;
import org.btleplug4Java.events.BluetoothEvent;
import org.btleplug4Java.events.BluetoothEventConnectionComplete;
import org.btleplug4Java.events.BluetoothEventConnectToDevice;
import org.btleplug4Java.events.BluetoothEventDisconnectFromDevice;
import org.btleplug4Java.events.BluetoothEventDisconnectionComplete;
import org.btleplug4Java.events.BluetoothEventError;
import org.btleplug4Java.events.BluetoothEventProcessData;
import org.btleplug4Java.exception.Btleplug4JavaInvalidUUIDFormatException;
import org.btleplug4Java.exception.Btleplug4JavaShutDownException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.AdditionalMatchers.aryEq;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests the event loop that drains {@link BluetoothManager#getBluetoothEventQueue()}
 * and dispatches each event type.
 */
@ExtendWith(NativeLibraryMockExtension.class)
@Timeout(value = 10, unit = TimeUnit.SECONDS)
class BluetoothManagerEventLoopTest {

    private BtleplugNativeLibrary nativeLibrary;
    private BluetoothManager manager;

    @BeforeEach
    void setUp() throws Exception {
        nativeLibrary = mock(BtleplugNativeLibrary.class);
        when(nativeLibrary.blue_tooth_initialize(any(BlueToothCallbacks.class)))
                .thenReturn(BtleplugNativeLibrary.SUCCESS);
        BtleplugNativeLibrary.setMock(nativeLibrary);

        manager = new BluetoothManager();
        manager.initialize();
    }

    @AfterEach
    void tearDown() throws Exception {
        manager.close();
    }

    private BluetoothDevice addDevice(boolean read, boolean write, boolean notify) {
        BluetoothDevice device = TestFixtures.deviceWithCharacteristic(
                "device-1", "service-1", "char-1", read, write, false, notify, false);
        manager.getDetectedBluetoothDevices().put("device-1", device);
        return device;
    }

    // ------------------------------------------------------------
    // Connection requests
    // ------------------------------------------------------------

    @Test
    void connectToDeviceCallsNativeConnect() {
        addDevice(false, false, false);

        manager.addBluetoothEvent(
                BluetoothEventConnectToDevice.buildBluetoothEventConnectToDevice("device-1"));

        verify(nativeLibrary, timeout(2000)).blue_tooth_connect("device-1");
    }

    @Test
    void connectToDeviceFailureCompletesConnectionFutureExceptionally() throws Exception {
        addDevice(false, false, false);
        when(nativeLibrary.blue_tooth_connect("device-1"))
                .thenReturn(BtleplugNativeLibrary.ERROR_SHUTDOWN);
        CompletableFuture<BluetoothEventConnectionComplete> future = new CompletableFuture<>();
        manager.setCompletableFutureOnDeviceConnectionCompleteEvent(future);

        manager.addBluetoothEvent(
                BluetoothEventConnectToDevice.buildBluetoothEventConnectToDevice("device-1"));

        ExecutionException exception = assertThrows(ExecutionException.class,
                () -> future.get(2, TimeUnit.SECONDS));
        assertInstanceOf(Btleplug4JavaShutDownException.class, exception.getCause());
    }

    @Test
    void disconnectFromDeviceCallsNativeDisconnectAndMarksDeviceDisconnected() {
        BluetoothDevice device = addDevice(false, false, false);
        device.setConnected();

        manager.addBluetoothEvent(
                BluetoothEventDisconnectFromDevice.buildBluetoothEventDisconnectFromDevice(device));

        verify(nativeLibrary, timeout(2000)).blue_tooth_disconnect("device-1");
        assertFalse(device.isConnected());
    }

    @Test
    void disconnectFromDeviceFailureCompletesDisconnectionFutureExceptionally() throws Exception {
        BluetoothDevice device = addDevice(false, false, false);
        device.setConnected();
        when(nativeLibrary.blue_tooth_disconnect("device-1"))
                .thenReturn(BtleplugNativeLibrary.ERROR_SHUTDOWN);
        CompletableFuture<BluetoothEventDisconnectionComplete> future = new CompletableFuture<>();
        manager.setCompletableFutureOnDeviceDisconnectionCompleteEvent(future);

        manager.addBluetoothEvent(
                BluetoothEventDisconnectFromDevice.buildBluetoothEventDisconnectFromDevice(device));

        ExecutionException exception = assertThrows(ExecutionException.class,
                () -> future.get(2, TimeUnit.SECONDS));
        assertInstanceOf(Btleplug4JavaShutDownException.class, exception.getCause());
        assertTrue(device.isConnected());
    }

    // ------------------------------------------------------------
    // Connection / disconnection completion
    // ------------------------------------------------------------

    @Test
    void connectionCompletePublishesAndCompletesFuture() throws Exception {
        BluetoothDevice device = addDevice(false, false, false);
        CompletableFuture<BluetoothEventConnectionComplete> future = new CompletableFuture<>();
        manager.setCompletableFutureOnDeviceConnectionCompleteEvent(future);
        TestFixtures.CollectingSubscriber subscriber = new TestFixtures.CollectingSubscriber();
        manager.subscribe(subscriber);

        manager.addBluetoothEvent(
                BluetoothEventConnectionComplete.buildBluetoothEventConnectionComplete(device));

        BluetoothEventConnectionComplete event = future.get(2, TimeUnit.SECONDS);
        assertEquals("device-1", event.getDeviceId());
        assertInstanceOf(BluetoothEventConnectionComplete.class, subscriber.poll(2, TimeUnit.SECONDS));
    }

    @Test
    void connectionCompleteWithoutFutureStartsDiscovery() {
        BluetoothDevice device = addDevice(false, false, false);

        manager.addBluetoothEvent(
                BluetoothEventConnectionComplete.buildBluetoothEventConnectionComplete(device));

        verify(nativeLibrary, timeout(2000)).blue_tooth_discover_characteristics("device-1");
    }

    @Test
    void disconnectionCompleteMarksDisconnectedPublishesAndCompletesFuture() throws Exception {
        BluetoothDevice device = addDevice(false, false, false);
        device.setConnected();
        CompletableFuture<BluetoothEventDisconnectionComplete> future = new CompletableFuture<>();
        manager.setCompletableFutureOnDeviceDisconnectionCompleteEvent(future);
        TestFixtures.CollectingSubscriber subscriber = new TestFixtures.CollectingSubscriber();
        manager.subscribe(subscriber);

        manager.addBluetoothEvent(
                BluetoothEventDisconnectionComplete.buildBluetoothEventDisconnectionComplete("device-1"));

        BluetoothEventDisconnectionComplete event = future.get(2, TimeUnit.SECONDS);
        assertEquals("device-1", event.getDeviceId());
        assertFalse(device.isConnected());
        assertInstanceOf(BluetoothEventDisconnectionComplete.class,
                subscriber.poll(2, TimeUnit.SECONDS));
    }

    // ------------------------------------------------------------
    // Characteristic operations
    // ------------------------------------------------------------

    @Test
    void readEventCallsNativeRead() {
        addDevice(true, false, false);

        manager.addBluetoothEvent(
                BluetoothDataEventReadFromCharacteristics.buildBluetoothDataEventReadFromCharacteristics(
                        "device-1", "service-1", "char-1"));

        verify(nativeLibrary, timeout(2000)).blue_tooth_read_characteristic("device-1", "char-1");
    }

    @Test
    void readEventFailureCompletesReadFutureExceptionally() throws Exception {
        BluetoothDevice device = addDevice(true, false, false);
        when(nativeLibrary.blue_tooth_read_characteristic("device-1", "char-1"))
                .thenReturn(BtleplugNativeLibrary.ERROR_INVALID_UUID_FORMAT);
        CompletableFuture<BluetoothDataEventReadFromCharacteristicsCompleted> future =
                new CompletableFuture<>();
        device.addCompletableFutureOnReadFromCharacteristicsCompleted("char-1", future);

        manager.addBluetoothEvent(
                BluetoothDataEventReadFromCharacteristics.buildBluetoothDataEventReadFromCharacteristics(
                        "device-1", "service-1", "char-1"));

        ExecutionException exception = assertThrows(ExecutionException.class,
                () -> future.get(2, TimeUnit.SECONDS));
        assertInstanceOf(Btleplug4JavaInvalidUUIDFormatException.class, exception.getCause());
    }

    @Test
    void writeEventCallsNativeWrite() {
        addDevice(false, true, false);

        manager.addBluetoothEvent(
                BluetoothDataEventWriteToCharacteristics.buildBluetoothDataEventWriteToCharacteristics(
                        "device-1", "service-1", "char-1", new byte[]{1, 2, 3}));

        verify(nativeLibrary, timeout(2000)).blue_tooth_write_characteristic(
                eq("device-1"), eq("char-1"), aryEq(new byte[]{1, 2, 3}), eq(3));
    }

    @Test
    void writeEventFailureCompletesWriteFutureExceptionally() throws Exception {
        BluetoothDevice device = addDevice(false, true, false);
        when(nativeLibrary.blue_tooth_write_characteristic(
                eq("device-1"), eq("char-1"), any(byte[].class), anyInt()))
                .thenReturn(BtleplugNativeLibrary.ERROR_SHUTDOWN);
        CompletableFuture<BluetoothDataEventWriteToCharacteristicsCompleted> future =
                new CompletableFuture<>();
        device.addCompletableFutureBluetoothDataEventWriteToCharacteristicsCompleted("char-1", future);

        manager.addBluetoothEvent(
                BluetoothDataEventWriteToCharacteristics.buildBluetoothDataEventWriteToCharacteristics(
                        "device-1", "service-1", "char-1", new byte[]{1}));

        ExecutionException exception = assertThrows(ExecutionException.class,
                () -> future.get(2, TimeUnit.SECONDS));
        assertInstanceOf(Btleplug4JavaShutDownException.class, exception.getCause());
        assertFalse(device.isWriteInProgress());
    }

    @Test
    void subscribeEventCallsNativeSubscribe() {
        addDevice(false, false, true);

        manager.addBluetoothEvent(
                BluetoothDataEventSubscribeToCharacteristics.buildBluetoothDataEventSubscribeToCharacteristics(
                        "device-1", "service-1", "char-1"));

        verify(nativeLibrary, timeout(2000)).blue_tooth_subscribe("device-1", "char-1");
    }

    @Test
    void subscribeEventFailureCompletesSubscribeFutureExceptionally() throws Exception {
        BluetoothDevice device = addDevice(false, false, true);
        when(nativeLibrary.blue_tooth_subscribe("device-1", "char-1"))
                .thenReturn(BtleplugNativeLibrary.ERROR_SHUTDOWN);
        CompletableFuture<BluetoothDataEventSubscribeToCharacteristicsCompleted> future =
                new CompletableFuture<>();
        device.addCompletableFutureOnSubscribeToCharacteristicsCompleted("char-1", future);

        manager.addBluetoothEvent(
                BluetoothDataEventSubscribeToCharacteristics.buildBluetoothDataEventSubscribeToCharacteristics(
                        "device-1", "service-1", "char-1"));

        ExecutionException exception = assertThrows(ExecutionException.class,
                () -> future.get(2, TimeUnit.SECONDS));
        assertInstanceOf(Btleplug4JavaShutDownException.class, exception.getCause());
    }

    @Test
    void unsubscribeEventCallsNativeUnsubscribe() {
        addDevice(false, false, true);

        manager.addBluetoothEvent(
                BluetoothDataEventUnsubscribeFromCharacteristics.buildBluetoothDataEventUnsubscribeFromCharacteristics(
                        "device-1", "service-1", "char-1"));

        verify(nativeLibrary, timeout(2000)).blue_tooth_unsubscribe("device-1", "char-1");
    }

    @Test
    void unsubscribeEventFailureCompletesUnsubscribeFutureExceptionally() throws Exception {
        BluetoothDevice device = addDevice(false, false, true);
        when(nativeLibrary.blue_tooth_unsubscribe("device-1", "char-1"))
                .thenReturn(BtleplugNativeLibrary.ERROR_SHUTDOWN);
        CompletableFuture<BluetoothDataEventUnsubscribeFromCharacteristicsCompleted> future =
                new CompletableFuture<>();
        device.addCompletableFutureOnUnsubscribeFromCharacteristicsCompleted("char-1", future);

        manager.addBluetoothEvent(
                BluetoothDataEventUnsubscribeFromCharacteristics.buildBluetoothDataEventUnsubscribeFromCharacteristics(
                        "device-1", "service-1", "char-1"));

        ExecutionException exception = assertThrows(ExecutionException.class,
                () -> future.get(2, TimeUnit.SECONDS));
        assertInstanceOf(Btleplug4JavaShutDownException.class, exception.getCause());
    }

    // ------------------------------------------------------------
    // Incoming data
    // ------------------------------------------------------------

    @Test
    void processDataExplicitReadRoutesToDeviceReadPath() throws Exception {
        BluetoothDevice device = addDevice(false, false, false);
        device.setConnected();
        TestFixtures.RecordingDataListener listener = new TestFixtures.RecordingDataListener("char-1");
        device.addBluetoothDataListener(listener);
        CompletableFuture<BluetoothDataEventReadFromCharacteristicsCompleted> future =
                new CompletableFuture<>();
        device.addCompletableFutureOnReadFromCharacteristicsCompleted("char-1", future);
        TestFixtures.CollectingSubscriber subscriber = new TestFixtures.CollectingSubscriber();
        device.subscribe(subscriber);

        byte[] data = {1, 2, 3};
        manager.addBluetoothEvent(BluetoothEventProcessData.buildBluetoothDataEventProcessData(
                "device-1", "char-1", data, true));

        assertTrue(listener.latch.await(2, TimeUnit.SECONDS));
        assertArrayEquals(data, listener.data.get());
        assertEquals(data.length, listener.length.get());
        assertInstanceOf(BluetoothDataEventReadFromCharacteristicsCompleted.class,
                future.get(2, TimeUnit.SECONDS));
        assertInstanceOf(BluetoothDataEventReadFromCharacteristicsCompleted.class,
                subscriber.poll(2, TimeUnit.SECONDS));
    }

    @Test
    void processDataNotificationRoutesToDeviceNotificationPath() throws Exception {
        BluetoothDevice device = addDevice(false, false, false);
        device.setConnected();
        TestFixtures.RecordingDataListener listener = new TestFixtures.RecordingDataListener("char-1");
        device.addBluetoothDataListener(listener);
        CompletableFuture<BluetoothDataEventReadFromCharacteristicsCompleted> future =
                new CompletableFuture<>();
        device.addCompletableFutureOnReadFromCharacteristicsCompleted("char-1", future);
        TestFixtures.CollectingSubscriber subscriber = new TestFixtures.CollectingSubscriber();
        device.subscribe(subscriber);

        byte[] data = {4, 5};
        manager.addBluetoothEvent(BluetoothEventProcessData.buildBluetoothDataEventProcessData(
                "device-1", "char-1", data, false));

        assertTrue(listener.latch.await(2, TimeUnit.SECONDS));
        assertArrayEquals(data, listener.data.get());
        assertFalse(future.isDone());
        assertNull(subscriber.poll(200, TimeUnit.MILLISECONDS));
    }

    @Test
    void processDataForDisconnectedDeviceIsIgnored() throws Exception {
        BluetoothDevice device = addDevice(false, false, false);
        TestFixtures.RecordingDataListener listener = new TestFixtures.RecordingDataListener("char-1");
        device.addBluetoothDataListener(listener);

        manager.addBluetoothEvent(BluetoothEventProcessData.buildBluetoothDataEventProcessData(
                "device-1", "char-1", new byte[]{1}, true));

        assertFalse(listener.latch.await(200, TimeUnit.MILLISECONDS));
    }

    // ------------------------------------------------------------
    // Errors and unknown events
    // ------------------------------------------------------------

    @Test
    void errorEventFansOutToServiceAndDeviceListeners() throws Exception {
        TestFixtures.RecordingDeviceListener deviceListener = new TestFixtures.RecordingDeviceListener();
        manager.addBluetoothDeviceListener(deviceListener);
        TestFixtures.RecordingServiceListener serviceListener =
                new TestFixtures.RecordingServiceListener("service-1");
        manager.addBluetoothServiceListener(serviceListener);
        TestFixtures.CollectingSubscriber subscriber = new TestFixtures.CollectingSubscriber();
        manager.subscribe(subscriber);

        manager.addBluetoothEvent(BluetoothEventError.buildBluetoothEventError("device-1", "boom"));

        assertTrue(deviceListener.errorLatch.await(2, TimeUnit.SECONDS));
        assertEquals("boom", deviceListener.errorEvent.get().getErrorMessage());
        assertTrue(serviceListener.errorLatch.await(2, TimeUnit.SECONDS));
        assertEquals("boom", serviceListener.errorEvent.get().getErrorMessage());
        assertInstanceOf(BluetoothEventError.class, subscriber.poll(2, TimeUnit.SECONDS));
    }

    @Test
    void unknownEventDoesNotStopTheEventLoop() throws Exception {
        BluetoothEvent unknownEvent = new BluetoothEvent() {
            @Override
            public String getDeviceId() {
                return "unknown";
            }
        };
        TestFixtures.RecordingDeviceListener deviceListener = new TestFixtures.RecordingDeviceListener();
        manager.addBluetoothDeviceListener(deviceListener);

        manager.addBluetoothEvent(unknownEvent);
        manager.addBluetoothEvent(BluetoothEventError.buildBluetoothEventError("device-1", "after-unknown"));

        assertTrue(deviceListener.errorLatch.await(2, TimeUnit.SECONDS),
                "The event loop must keep running after an unknown event");
        assertEquals("after-unknown", deviceListener.errorEvent.get().getErrorMessage());
    }
}
