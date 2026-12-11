package org.btleplug4Java;

import com.sun.jna.Memory;
import org.btleplug4Java.events.BluetoothDataEventReadFromCharacteristicsCompleted;
import org.btleplug4Java.events.BluetoothDataEventSubscribeToCharacteristicsCompleted;
import org.btleplug4Java.events.BluetoothDataEventUnsubscribeFromCharacteristicsCompleted;
import org.btleplug4Java.events.BluetoothDataEventWriteToCharacteristicsCompleted;
import org.btleplug4Java.events.BluetoothDeviceDiscoveryCompleteEvent;
import org.btleplug4Java.events.BluetoothDeviceFoundEvent;
import org.btleplug4Java.events.BluetoothEvent;
import org.btleplug4Java.events.BluetoothEventConnectionComplete;
import org.btleplug4Java.events.BluetoothEventDisconnectionComplete;
import org.btleplug4Java.events.BluetoothEventError;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;

import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests the native callbacks that {@link BluetoothManager} registers with the
 * native library.
 * <p>
 * The callbacks are captured from the {@link BlueToothCallbacks} structure passed
 * to {@code blue_tooth_initialize}, then invoked directly to simulate events
 * arriving from the native side.
 * </p>
 */
@ExtendWith(NativeLibraryMockExtension.class)
@Timeout(value = 10, unit = TimeUnit.SECONDS)
class BluetoothManagerCallbackTest {

    private BtleplugNativeLibrary nativeLibrary;
    private BluetoothManager manager;
    private BlueToothCallbacks callbacks;

    @BeforeEach
    void setUp() throws Exception {
        nativeLibrary = mock(BtleplugNativeLibrary.class);
        when(nativeLibrary.blue_tooth_initialize(any(BlueToothCallbacks.class)))
                .thenReturn(BtleplugNativeLibrary.SUCCESS);
        BtleplugNativeLibrary.setMock(nativeLibrary);

        manager = new BluetoothManager();
        manager.initialize();

        ArgumentCaptor<BlueToothCallbacks> captor = ArgumentCaptor.forClass(BlueToothCallbacks.class);
        verify(nativeLibrary).blue_tooth_initialize(captor.capture());
        callbacks = captor.getValue();
    }

    @AfterEach
    void tearDown() throws Exception {
        manager.close();
    }

    private BluetoothDevice addConnectedDevice(String deviceId,
                                               String serviceUUID,
                                               String characteristicUUID,
                                               boolean read,
                                               boolean write,
                                               boolean notify) {
        BluetoothDevice device = TestFixtures.deviceWithCharacteristic(
                deviceId, serviceUUID, characteristicUUID, read, write, false, notify, false);
        device.setConnected();
        manager.getDetectedBluetoothDevices().put(deviceId, device);
        return device;
    }

    // ------------------------------------------------------------
    // on_device_found
    // ------------------------------------------------------------

    @Test
    void deviceFoundCachesDispatchesCompletesFutureAndPublishes() throws Exception {
        TestFixtures.RecordingDeviceListener deviceListener = new TestFixtures.RecordingDeviceListener();
        manager.addBluetoothDeviceListener(deviceListener);
        TestFixtures.RecordingServiceListener serviceListener =
                new TestFixtures.RecordingServiceListener("service-1");
        manager.addBluetoothServiceListener(serviceListener);
        CompletableFuture<BluetoothDeviceFoundEvent> future = new CompletableFuture<>();
        manager.setCompletableFutureOnDeviceFoundEvent(future);
        TestFixtures.CollectingSubscriber subscriber = new TestFixtures.CollectingSubscriber();
        manager.subscribe(subscriber);

        Memory services = TestFixtures.stringArray("service-1");
        callbacks.getDeviceFoundCallBack().invoke("device-1", "Device 1", (short) -42, services, 1);

        BluetoothDevice detected = manager.getDetectedBluetoothDevice("device-1");
        assertNotNull(detected);
        assertEquals("Device 1", detected.getDeviceName());
        assertEquals((short) -42, detected.getRssi());
        assertEquals(Set.of("service-1"), detected.getServiceUUIDSet());

        assertTrue(deviceListener.foundLatch.await(2, TimeUnit.SECONDS));
        assertEquals("device-1", deviceListener.foundEvent.get().getDeviceId());
        assertEquals("Device 1", deviceListener.foundEvent.get().getName());

        assertTrue(serviceListener.foundLatch.await(2, TimeUnit.SECONDS));
        assertEquals(Set.of("service-1"), serviceListener.foundEvent.get().getSetOfServices());

        BluetoothDeviceFoundEvent futureEvent = future.get(2, TimeUnit.SECONDS);
        assertEquals("device-1", futureEvent.getDeviceId());

        assertInstanceOf(BluetoothDeviceFoundEvent.class, subscriber.poll(2, TimeUnit.SECONDS));
    }

    @Test
    void deviceFoundForKnownDeviceOnlyAddsNewServices() throws Exception {
        BluetoothDevice existing = new BluetoothDevice("device-1", "Device 1");
        existing.addService("service-1");
        manager.getDetectedBluetoothDevices().put("device-1", existing);

        TestFixtures.RecordingServiceListener existingServiceListener =
                new TestFixtures.RecordingServiceListener("service-1");
        manager.addBluetoothServiceListener(existingServiceListener);
        TestFixtures.RecordingServiceListener newServiceListener =
                new TestFixtures.RecordingServiceListener("service-2");
        manager.addBluetoothServiceListener(newServiceListener);
        CompletableFuture<BluetoothDeviceFoundEvent> future = new CompletableFuture<>();
        manager.setCompletableFutureOnDeviceFoundEvent(future);

        Memory services = TestFixtures.stringArray("service-1", "service-2");
        callbacks.getDeviceFoundCallBack().invoke("device-1", "Device 1", (short) -10, services, 2);

        assertSame(existing, manager.getDetectedBluetoothDevice("device-1"));
        assertEquals(Set.of("service-1", "service-2"), existing.getServiceUUIDSet());

        assertTrue(newServiceListener.foundLatch.await(2, TimeUnit.SECONDS));
        assertEquals(Set.of("service-2"), newServiceListener.foundEvent.get().getSetOfServices());
        assertFalse(existingServiceListener.foundLatch.await(200, TimeUnit.MILLISECONDS),
                "No event should be raised for an already-known service");
        assertFalse(future.isDone(), "An existing device should not complete the device-found future");
    }

    @Test
    void deviceFoundWithNoServicesStillCachesDevice() {
        callbacks.getDeviceFoundCallBack().invoke("device-1", "Device 1", (short) -5, null, 0);

        BluetoothDevice detected = manager.getDetectedBluetoothDevice("device-1");
        assertNotNull(detected);
        assertTrue(detected.getServiceUUIDSet().isEmpty());
    }

    // ------------------------------------------------------------
    // on_connection_state
    // ------------------------------------------------------------

    @Test
    void connectionCallbackConnectedCompletesFutureAndPublishes() throws Exception {
        BluetoothDevice device = new BluetoothDevice("device-1", "Device 1");
        manager.getDetectedBluetoothDevices().put("device-1", device);
        CompletableFuture<BluetoothEventConnectionComplete> future = new CompletableFuture<>();
        manager.setCompletableFutureOnDeviceConnectionCompleteEvent(future);
        TestFixtures.CollectingSubscriber subscriber = new TestFixtures.CollectingSubscriber();
        manager.subscribe(subscriber);

        callbacks.getConnectionCallBack().invoke("device-1", (byte) 1);

        BluetoothEventConnectionComplete event = future.get(2, TimeUnit.SECONDS);
        assertSame(device, event.getBluetoothDevice());
        assertEquals("device-1", event.getDeviceId());
        assertInstanceOf(BluetoothEventConnectionComplete.class, subscriber.poll(2, TimeUnit.SECONDS));
    }

    @Test
    void connectionCallbackDisconnectedCompletesFutureAndPublishes() throws Exception {
        BluetoothDevice device = new BluetoothDevice("device-1", "Device 1");
        device.setConnected();
        manager.getDetectedBluetoothDevices().put("device-1", device);
        CompletableFuture<BluetoothEventDisconnectionComplete> future = new CompletableFuture<>();
        manager.setCompletableFutureOnDeviceDisconnectionCompleteEvent(future);
        TestFixtures.CollectingSubscriber subscriber = new TestFixtures.CollectingSubscriber();
        manager.subscribe(subscriber);

        callbacks.getConnectionCallBack().invoke("device-1", (byte) 0);

        BluetoothEventDisconnectionComplete event = future.get(2, TimeUnit.SECONDS);
        assertEquals("device-1", event.getDeviceId());
        assertFalse(device.isConnected());
        assertInstanceOf(BluetoothEventDisconnectionComplete.class, subscriber.poll(2, TimeUnit.SECONDS));
    }

    @Test
    void connectionCallbackForUnknownDeviceIsIgnored() throws Exception {
        CompletableFuture<BluetoothEventConnectionComplete> future = new CompletableFuture<>();
        manager.setCompletableFutureOnDeviceConnectionCompleteEvent(future);

        callbacks.getConnectionCallBack().invoke("unknown-device", (byte) 1);

        assertNull(manager.getBluetoothEventQueue().poll(200, TimeUnit.MILLISECONDS));
        assertFalse(future.isDone());
    }

    // ------------------------------------------------------------
    // on_discovery_complete
    // ------------------------------------------------------------

    @Test
    void discoveryCallbackAddsCharacteristicsMarksConnectedAndPublishes() throws Exception {
        BluetoothDevice device = new BluetoothDevice("device-1", "Device 1");
        manager.getDetectedBluetoothDevices().put("device-1", device);

        TestFixtures.RecordingDeviceListener deviceListener = new TestFixtures.RecordingDeviceListener();
        manager.addBluetoothDeviceListener(deviceListener);
        TestFixtures.RecordingServiceListener serviceListener =
                new TestFixtures.RecordingServiceListener("service-1");
        manager.addBluetoothServiceListener(serviceListener);
        CompletableFuture<BluetoothDeviceDiscoveryCompleteEvent> future = new CompletableFuture<>();
        manager.setCompletableFutureOnDiscoveryCompleteEvent(future);
        TestFixtures.CollectingSubscriber subscriber = new TestFixtures.CollectingSubscriber();
        manager.subscribe(subscriber);

        String json = """
                [{
                  "service_uuid": "service-1",
                  "uuid": "char-1",
                  "properties": {
                    "broadcast": false,
                    "read": true,
                    "write_without_response": false,
                    "write": true,
                    "notify": true,
                    "indicate": false
                  }
                }]
                """;
        callbacks.getDiscoveryCallBack().invoke("device-1", json);

        assertTrue(device.isConnected());
        BluetoothCharacteristic characteristic = device.getBluetoothCharacteristic("service-1", "char-1");
        assertNotNull(characteristic);
        assertTrue(characteristic.supportsRead());
        assertTrue(characteristic.supportsWrite());
        assertTrue(characteristic.supportsNotify());
        assertFalse(characteristic.supportsIndicate());

        assertTrue(deviceListener.discoveryLatch.await(2, TimeUnit.SECONDS));
        assertSame(device, deviceListener.discoveredDevice.get());
        assertTrue(serviceListener.discoveryLatch.await(2, TimeUnit.SECONDS));
        assertSame(device, serviceListener.discoveredDevice.get());

        BluetoothDeviceDiscoveryCompleteEvent event = future.get(2, TimeUnit.SECONDS);
        assertSame(device, event.getBluetoothDevice());
        assertEquals("device-1", event.getDeviceId());

        assertInstanceOf(BluetoothDeviceDiscoveryCompleteEvent.class,
                subscriber.poll(2, TimeUnit.SECONDS));
    }

    @Test
    void discoveryCallbackForUnknownDeviceIsIgnored() throws Exception {
        CompletableFuture<BluetoothDeviceDiscoveryCompleteEvent> future = new CompletableFuture<>();
        manager.setCompletableFutureOnDiscoveryCompleteEvent(future);

        callbacks.getDiscoveryCallBack().invoke("unknown-device", "[]");

        assertNull(manager.getBluetoothEventQueue().poll(200, TimeUnit.MILLISECONDS));
        assertFalse(future.isDone());
        assertNull(manager.getDetectedBluetoothDevice("unknown-device"));
    }

    // ------------------------------------------------------------
    // on_data_read / on_data_received
    // ------------------------------------------------------------

    @Test
    void dataReadCallbackDeliversExplicitRead() throws Exception {
        BluetoothDevice device = addConnectedDevice("device-1", "service-1", "char-1",
                true, false, false);
        TestFixtures.RecordingDataListener listener = new TestFixtures.RecordingDataListener("char-1");
        device.addBluetoothDataListener(listener);
        CompletableFuture<BluetoothDataEventReadFromCharacteristicsCompleted> future = new CompletableFuture<>();
        device.addCompletableFutureOnReadFromCharacteristicsCompleted("char-1", future);
        TestFixtures.CollectingSubscriber subscriber = new TestFixtures.CollectingSubscriber();
        device.subscribe(subscriber);

        byte[] data = {1, 2, 3};
        Memory dataPointer = TestFixtures.dataPointer(data);
        callbacks.getDataReadCallBack().invoke("device-1", "char-1", dataPointer, data.length);

        assertTrue(listener.latch.await(2, TimeUnit.SECONDS));
        assertArrayEquals(data, listener.data.get());
        assertEquals(data.length, listener.length.get());

        BluetoothDataEventReadFromCharacteristicsCompleted completed = future.get(2, TimeUnit.SECONDS);
        assertArrayEquals(data, completed.getData());
        assertInstanceOf(BluetoothDataEventReadFromCharacteristicsCompleted.class,
                subscriber.poll(2, TimeUnit.SECONDS));
    }

    @Test
    void dataReceivedCallbackDeliversNotificationWithoutPublishingEvent() throws Exception {
        BluetoothDevice device = addConnectedDevice("device-1", "service-1", "char-1",
                false, false, true);
        TestFixtures.RecordingDataListener listener = new TestFixtures.RecordingDataListener("char-1");
        device.addBluetoothDataListener(listener);
        CompletableFuture<BluetoothDataEventReadFromCharacteristicsCompleted> future = new CompletableFuture<>();
        device.addCompletableFutureOnReadFromCharacteristicsCompleted("char-1", future);
        TestFixtures.CollectingSubscriber subscriber = new TestFixtures.CollectingSubscriber();
        device.subscribe(subscriber);

        byte[] data = {7, 8};
        Memory dataPointer = TestFixtures.dataPointer(data);
        callbacks.getDataReceivedCallBack().invoke("device-1", "char-1", dataPointer, data.length);

        assertTrue(listener.latch.await(2, TimeUnit.SECONDS));
        assertArrayEquals(data, listener.data.get());
        assertFalse(future.isDone(), "A notification must not complete a pending read future");
        assertNull(subscriber.poll(200, TimeUnit.MILLISECONDS));
    }

    @Test
    void dataCallbacksIgnoreNullAndEmptyPayloads() throws Exception {
        callbacks.getDataReadCallBack().invoke("device-1", "char-1", null, 4);
        callbacks.getDataReadCallBack().invoke("device-1", "char-1", TestFixtures.dataPointer((byte) 1), 0);
        callbacks.getDataReceivedCallBack().invoke("device-1", "char-1", null, 4);
        callbacks.getDataReceivedCallBack().invoke("device-1", "char-1", TestFixtures.dataPointer((byte) 1), -1);

        assertNull(manager.getBluetoothEventQueue().poll(200, TimeUnit.MILLISECONDS));
    }

    // ------------------------------------------------------------
    // on_write_complete / on_subscribe_complete / on_unsubscribe_complete
    // ------------------------------------------------------------

    @Test
    void writeCompleteCallbackCompletesFutureAndClearsWriteFlag() throws Exception {
        BluetoothDevice device = addConnectedDevice("device-1", "service-1", "char-1",
                false, true, false);
        device.setWriteInProgress();
        CompletableFuture<BluetoothDataEventWriteToCharacteristicsCompleted> future = new CompletableFuture<>();
        device.addCompletableFutureBluetoothDataEventWriteToCharacteristicsCompleted("char-1", future);
        TestFixtures.CollectingSubscriber subscriber = new TestFixtures.CollectingSubscriber();
        device.subscribe(subscriber);

        byte[] data = {4, 5};
        Memory dataPointer = TestFixtures.dataPointer(data);
        callbacks.getDataWrittenToDeviceCallback().invoke("device-1", "char-1", dataPointer, data.length);

        BluetoothDataEventWriteToCharacteristicsCompleted completed = future.get(2, TimeUnit.SECONDS);
        assertEquals("device-1", completed.getDeviceId());
        assertEquals("char-1", completed.getCharacteristicUUID());
        assertFalse(device.isWriteInProgress());
        assertInstanceOf(BluetoothDataEventWriteToCharacteristicsCompleted.class,
                subscriber.poll(2, TimeUnit.SECONDS));
    }

    @Test
    void subscribeCompleteCallbackCompletesFutureAndClearsWriteFlag() throws Exception {
        BluetoothDevice device = addConnectedDevice("device-1", "service-1", "char-1",
                false, false, true);
        device.setWriteInProgress();
        CompletableFuture<BluetoothDataEventSubscribeToCharacteristicsCompleted> future = new CompletableFuture<>();
        device.addCompletableFutureOnSubscribeToCharacteristicsCompleted("char-1", future);
        TestFixtures.CollectingSubscriber subscriber = new TestFixtures.CollectingSubscriber();
        device.subscribe(subscriber);

        callbacks.getSubscribeCompleteCallBack().invoke("device-1", "char-1", (byte) 1);

        BluetoothDataEventSubscribeToCharacteristicsCompleted completed = future.get(2, TimeUnit.SECONDS);
        assertTrue(completed.getStatus());
        assertFalse(device.isWriteInProgress());
        assertInstanceOf(BluetoothDataEventSubscribeToCharacteristicsCompleted.class,
                subscriber.poll(2, TimeUnit.SECONDS));
    }

    @Test
    void unsubscribeCompleteCallbackCompletesFutureRemovesListenerAndClearsWriteFlag() throws Exception {
        BluetoothDevice device = addConnectedDevice("device-1", "service-1", "char-1",
                false, false, true);
        TestFixtures.RecordingDataListener listener = new TestFixtures.RecordingDataListener("char-1");
        device.addBluetoothDataListener(listener);
        device.setWriteInProgress();
        CompletableFuture<BluetoothDataEventUnsubscribeFromCharacteristicsCompleted> future = new CompletableFuture<>();
        device.addCompletableFutureOnUnsubscribeFromCharacteristicsCompleted("char-1", future);
        TestFixtures.CollectingSubscriber subscriber = new TestFixtures.CollectingSubscriber();
        device.subscribe(subscriber);

        callbacks.getUnsubscribeCompleteCallBack().invoke("device-1", "char-1", (byte) 1);

        BluetoothDataEventUnsubscribeFromCharacteristicsCompleted completed = future.get(2, TimeUnit.SECONDS);
        assertTrue(completed.getStatus());
        assertNull(device.getBluetoothDataListener("char-1"));
        assertFalse(device.isWriteInProgress());
        assertInstanceOf(BluetoothDataEventUnsubscribeFromCharacteristicsCompleted.class,
                subscriber.poll(2, TimeUnit.SECONDS));
    }

    @Test
    void completionCallbacksForUnknownDeviceAreIgnored() throws Exception {
        // No device with this id is registered, so the callbacks should only log.
        callbacks.getDataWrittenToDeviceCallback().invoke("unknown-device", "char-1",
                TestFixtures.dataPointer((byte) 1), 1);
        callbacks.getSubscribeCompleteCallBack().invoke("unknown-device", "char-1", (byte) 1);
        callbacks.getUnsubscribeCompleteCallBack().invoke("unknown-device", "char-1", (byte) 1);

        assertNull(manager.getBluetoothEventQueue().poll(200, TimeUnit.MILLISECONDS));
    }

    // ------------------------------------------------------------
    // on_error
    // ------------------------------------------------------------

    @Test
    void errorCallbackFansOutToListenersAndPublishes() throws Exception {
        TestFixtures.RecordingDeviceListener deviceListener = new TestFixtures.RecordingDeviceListener();
        manager.addBluetoothDeviceListener(deviceListener);
        TestFixtures.RecordingServiceListener serviceListener =
                new TestFixtures.RecordingServiceListener("service-1");
        manager.addBluetoothServiceListener(serviceListener);
        TestFixtures.CollectingSubscriber subscriber = new TestFixtures.CollectingSubscriber();
        manager.subscribe(subscriber);

        callbacks.getErrorCallBack().invoke("device-1", "char-1", BtleplugNativeLibrary.ERROR_READ_FAILED,
                "something went wrong");

        assertTrue(deviceListener.errorLatch.await(2, TimeUnit.SECONDS));
        BluetoothEventError deviceError = deviceListener.errorEvent.get();
        assertEquals("device-1", deviceError.getDeviceId());
        assertEquals("char-1", deviceError.getCharacteristicUUID());
        assertEquals(BtleplugNativeLibrary.ERROR_READ_FAILED, deviceError.getErrorCode());
        assertEquals("something went wrong", deviceError.getErrorMessage());

        assertTrue(serviceListener.errorLatch.await(2, TimeUnit.SECONDS));
        assertEquals("something went wrong", serviceListener.errorEvent.get().getErrorMessage());
        assertEquals("char-1", serviceListener.errorEvent.get().getCharacteristicUUID());
        assertEquals(BtleplugNativeLibrary.ERROR_READ_FAILED, serviceListener.errorEvent.get().getErrorCode());

        BluetoothEvent published = subscriber.poll(2, TimeUnit.SECONDS);
        assertInstanceOf(BluetoothEventError.class, published);
        assertEquals("something went wrong", ((BluetoothEventError) published).getErrorMessage());
        assertEquals("char-1", ((BluetoothEventError) published).getCharacteristicUUID());
        assertEquals(BtleplugNativeLibrary.ERROR_READ_FAILED,
                ((BluetoothEventError) published).getErrorCode());
    }

    @Test
    void errorCallbackSupportsDeviceWithoutCharacteristicUuid() throws Exception {
        TestFixtures.RecordingDeviceListener deviceListener = new TestFixtures.RecordingDeviceListener();
        manager.addBluetoothDeviceListener(deviceListener);

        callbacks.getErrorCallBack().invoke("device-2", null,
                BtleplugNativeLibrary.ERROR_CONNECT_FAILED, "connect failed");

        assertTrue(deviceListener.errorLatch.await(2, TimeUnit.SECONDS));
        BluetoothEventError error = deviceListener.errorEvent.get();
        assertEquals("device-2", error.getDeviceId());
        assertNull(error.getCharacteristicUUID());
        assertEquals(BtleplugNativeLibrary.ERROR_CONNECT_FAILED, error.getErrorCode());
        assertEquals("connect failed", error.getErrorMessage());
    }

    @Test
    void globalErrorCallbackHasNoDeviceOrCharacteristicUuid() throws Exception {
        TestFixtures.RecordingDeviceListener deviceListener = new TestFixtures.RecordingDeviceListener();
        manager.addBluetoothDeviceListener(deviceListener);

        callbacks.getErrorCallBack().invoke(null, null,
                BtleplugNativeLibrary.ERROR_NO_ADAPTER, "no adapter");

        assertTrue(deviceListener.errorLatch.await(2, TimeUnit.SECONDS));
        BluetoothEventError error = deviceListener.errorEvent.get();
        assertNull(error.getDeviceId());
        assertNull(error.getCharacteristicUUID());
        assertEquals(BtleplugNativeLibrary.ERROR_NO_ADAPTER, error.getErrorCode());
        assertEquals("no adapter", error.getErrorMessage());
    }
}
