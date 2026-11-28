package org.btleplug4Java;

import org.btleplug4Java.events.BluetoothDataEventReadFromCharacteristicsCompleted;
import org.btleplug4Java.events.BluetoothDataEventSubscribeToCharacteristicsCompleted;
import org.btleplug4Java.events.BluetoothDataEventUnsubscribeFromCharacteristicsCompleted;
import org.btleplug4Java.events.BluetoothDataEventWriteToCharacteristicsCompleted;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mockito;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests the per-characteristic completion future queues and the events published
 * by the {@code process...} methods on {@link BluetoothDevice}.
 */
@ExtendWith(NativeLibraryMockExtension.class)
@Timeout(value = 10, unit = TimeUnit.SECONDS)
class BluetoothDeviceCompletionTest {

    @BeforeEach
    void setUp() {
        BtleplugNativeLibrary.setMock(Mockito.mock(BtleplugNativeLibrary.class));
    }

    // ------------------------------------------------------------
    // FIFO queue behavior
    // ------------------------------------------------------------

    @Test
    void readFuturesAreCompletedInFifoOrder() {
        BluetoothDevice device = new BluetoothDevice("device-1", "Device 1");
        CompletableFuture<BluetoothDataEventReadFromCharacteristicsCompleted> first = new CompletableFuture<>();
        CompletableFuture<BluetoothDataEventReadFromCharacteristicsCompleted> second = new CompletableFuture<>();

        device.addCompletableFutureOnReadFromCharacteristicsCompleted("char-1", first);
        device.addCompletableFutureOnReadFromCharacteristicsCompleted("char-1", second);

        assertSame(first, device.getNextCompletableFutureBluetoothDataEventReadFromCharacteristicsCompleted("char-1"));
        assertSame(second, device.getNextCompletableFutureBluetoothDataEventReadFromCharacteristicsCompleted("char-1"));
        assertNull(device.getNextCompletableFutureBluetoothDataEventReadFromCharacteristicsCompleted("char-1"));
    }

    @Test
    void writeFuturesAreCompletedInFifoOrder() {
        BluetoothDevice device = new BluetoothDevice("device-1", "Device 1");
        CompletableFuture<BluetoothDataEventWriteToCharacteristicsCompleted> first = new CompletableFuture<>();
        CompletableFuture<BluetoothDataEventWriteToCharacteristicsCompleted> second = new CompletableFuture<>();

        device.addCompletableFutureBluetoothDataEventWriteToCharacteristicsCompleted("char-1", first);
        device.addCompletableFutureBluetoothDataEventWriteToCharacteristicsCompleted("char-1", second);

        assertSame(first, device.getNextCompletableFutureBluetoothDataEventWriteToCharacteristicsCompleted("char-1"));
        assertSame(second, device.getNextCompletableFutureBluetoothDataEventWriteToCharacteristicsCompleted("char-1"));
        assertNull(device.getNextCompletableFutureBluetoothDataEventWriteToCharacteristicsCompleted("char-1"));
    }

    @Test
    void subscribeFuturesAreCompletedInFifoOrder() {
        BluetoothDevice device = new BluetoothDevice("device-1", "Device 1");
        CompletableFuture<BluetoothDataEventSubscribeToCharacteristicsCompleted> first = new CompletableFuture<>();
        CompletableFuture<BluetoothDataEventSubscribeToCharacteristicsCompleted> second = new CompletableFuture<>();

        device.addCompletableFutureOnSubscribeToCharacteristicsCompleted("char-1", first);
        device.addCompletableFutureOnSubscribeToCharacteristicsCompleted("char-1", second);

        assertSame(first, device.getNextCompletableFutureBluetoothDataEventSubscribeToCharacteristicsCompleted("char-1"));
        assertSame(second, device.getNextCompletableFutureBluetoothDataEventSubscribeToCharacteristicsCompleted("char-1"));
        assertNull(device.getNextCompletableFutureBluetoothDataEventSubscribeToCharacteristicsCompleted("char-1"));
    }

    @Test
    void unsubscribeFuturesAreCompletedInFifoOrder() {
        BluetoothDevice device = new BluetoothDevice("device-1", "Device 1");
        CompletableFuture<BluetoothDataEventUnsubscribeFromCharacteristicsCompleted> first = new CompletableFuture<>();
        CompletableFuture<BluetoothDataEventUnsubscribeFromCharacteristicsCompleted> second = new CompletableFuture<>();

        device.addCompletableFutureOnUnsubscribeFromCharacteristicsCompleted("char-1", first);
        device.addCompletableFutureOnUnsubscribeFromCharacteristicsCompleted("char-1", second);

        assertSame(first, device.getNextCompletableFutureBluetoothDataEventUnsubscribeFromCharacteristicsCompleted("char-1"));
        assertSame(second, device.getNextCompletableFutureBluetoothDataEventUnsubscribeFromCharacteristicsCompleted("char-1"));
        assertNull(device.getNextCompletableFutureBluetoothDataEventUnsubscribeFromCharacteristicsCompleted("char-1"));
    }

    // ------------------------------------------------------------
    // Completion + publishing
    // ------------------------------------------------------------

    @Test
    void processReadDataCompletesFutureAndPublishesEvent() throws Exception {
        BluetoothDevice device = new BluetoothDevice("device-1", "Device 1");
        TestFixtures.CollectingSubscriber subscriber = new TestFixtures.CollectingSubscriber();
        device.subscribe(subscriber);

        TestFixtures.RecordingDataListener listener = new TestFixtures.RecordingDataListener("char-1");
        device.addBluetoothDataListener(listener);

        CompletableFuture<BluetoothDataEventReadFromCharacteristicsCompleted> future = new CompletableFuture<>();
        device.addCompletableFutureOnReadFromCharacteristicsCompleted("char-1", future);

        byte[] data = {1, 2, 3};
        device.processReadData("char-1", data, data.length);

        assertTrue(listener.latch.await(2, TimeUnit.SECONDS));
        assertArrayEquals(data, listener.data.get());
        assertEquals(data.length, listener.length.get());

        BluetoothDataEventReadFromCharacteristicsCompleted completed = future.get(2, TimeUnit.SECONDS);
        assertEquals("device-1", completed.getDeviceId());
        assertEquals("char-1", completed.getCharacteristicsUUID());
        assertArrayEquals(data, completed.getData());
        assertEquals(data.length, completed.getDataLen());

        assertInstanceOf(BluetoothDataEventReadFromCharacteristicsCompleted.class,
                subscriber.poll(2, TimeUnit.SECONDS));
    }

    @Test
    void processReadDataWithoutListenerStillCompletesFutureAndPublishesEvent() throws Exception {
        BluetoothDevice device = new BluetoothDevice("device-1", "Device 1");
        TestFixtures.CollectingSubscriber subscriber = new TestFixtures.CollectingSubscriber();
        device.subscribe(subscriber);

        CompletableFuture<BluetoothDataEventReadFromCharacteristicsCompleted> future = new CompletableFuture<>();
        device.addCompletableFutureOnReadFromCharacteristicsCompleted("char-1", future);

        device.processReadData("char-1", new byte[]{9}, 1);

        assertTrue(future.get(2, TimeUnit.SECONDS) != null);
        assertInstanceOf(BluetoothDataEventReadFromCharacteristicsCompleted.class,
                subscriber.poll(2, TimeUnit.SECONDS));
    }

    @Test
    void processWriteDataCompletesFutureClearsFlagAndPublishesEvent() throws Exception {
        BluetoothDevice device = new BluetoothDevice("device-1", "Device 1");
        TestFixtures.CollectingSubscriber subscriber = new TestFixtures.CollectingSubscriber();
        device.subscribe(subscriber);

        device.setWriteInProgress();
        CompletableFuture<BluetoothDataEventWriteToCharacteristicsCompleted> future = new CompletableFuture<>();
        device.addCompletableFutureBluetoothDataEventWriteToCharacteristicsCompleted("char-1", future);

        byte[] data = {4, 5, 6};
        device.processWriteData("char-1", data, data.length);

        assertFalse(device.isWriteInProgress());

        BluetoothDataEventWriteToCharacteristicsCompleted completed = future.get(2, TimeUnit.SECONDS);
        assertEquals("device-1", completed.getDeviceId());
        assertEquals("char-1", completed.getCharacteristicUUID());
        assertNull(completed.getServiceUUID());

        assertInstanceOf(BluetoothDataEventWriteToCharacteristicsCompleted.class,
                subscriber.poll(2, TimeUnit.SECONDS));
    }

    @Test
    void processSubscribeCompleteCompletesFutureClearsFlagAndPublishesEvent() throws Exception {
        BluetoothDevice device = new BluetoothDevice("device-1", "Device 1");
        TestFixtures.CollectingSubscriber subscriber = new TestFixtures.CollectingSubscriber();
        device.subscribe(subscriber);

        device.setWriteInProgress();
        CompletableFuture<BluetoothDataEventSubscribeToCharacteristicsCompleted> future = new CompletableFuture<>();
        device.addCompletableFutureOnSubscribeToCharacteristicsCompleted("char-1", future);

        device.processSubscribeComplete("char-1", true);

        assertFalse(device.isWriteInProgress());

        BluetoothDataEventSubscribeToCharacteristicsCompleted completed = future.get(2, TimeUnit.SECONDS);
        assertEquals("device-1", completed.getDeviceId());
        assertEquals("char-1", completed.getCharacteristicsUUID());
        assertTrue(completed.getStatus());

        assertInstanceOf(BluetoothDataEventSubscribeToCharacteristicsCompleted.class,
                subscriber.poll(2, TimeUnit.SECONDS));
    }

    @Test
    void processUnsubscribeCompleteRemovesListenerCompletesFutureClearsFlagAndPublishesEvent() throws Exception {
        BluetoothDevice device = new BluetoothDevice("device-1", "Device 1");
        TestFixtures.CollectingSubscriber subscriber = new TestFixtures.CollectingSubscriber();
        device.subscribe(subscriber);

        TestFixtures.RecordingDataListener listener = new TestFixtures.RecordingDataListener("char-1");
        device.addBluetoothDataListener(listener);

        device.setWriteInProgress();
        CompletableFuture<BluetoothDataEventUnsubscribeFromCharacteristicsCompleted> future = new CompletableFuture<>();
        device.addCompletableFutureOnUnsubscribeFromCharacteristicsCompleted("char-1", future);

        device.processUnsubscribeComplete("char-1", true);

        assertNull(device.getBluetoothDataListener("char-1"));
        assertFalse(device.isWriteInProgress());

        BluetoothDataEventUnsubscribeFromCharacteristicsCompleted completed = future.get(2, TimeUnit.SECONDS);
        assertEquals("device-1", completed.getDeviceId());
        assertEquals("char-1", completed.getCharacteristicsUUID());
        assertTrue(completed.getStatus());

        assertInstanceOf(BluetoothDataEventUnsubscribeFromCharacteristicsCompleted.class,
                subscriber.poll(2, TimeUnit.SECONDS));
    }

    @Test
    void processNotificationDeliversDataWithoutPublishingEvent() throws Exception {
        BluetoothDevice device = new BluetoothDevice("device-1", "Device 1");
        TestFixtures.CollectingSubscriber subscriber = new TestFixtures.CollectingSubscriber();
        device.subscribe(subscriber);

        TestFixtures.RecordingDataListener listener = new TestFixtures.RecordingDataListener("char-1");
        device.addBluetoothDataListener(listener);

        byte[] data = {7, 8};
        device.processNotification("char-1", data, data.length);

        assertTrue(listener.latch.await(2, TimeUnit.SECONDS));
        assertArrayEquals(data, listener.data.get());
        assertNull(subscriber.poll(200, TimeUnit.MILLISECONDS));
    }

    @Test
    void getBluetoothCharacteristicMatchesServiceAndCharacteristicUuid() {
        BluetoothDevice device = TestFixtures.deviceWithCharacteristic(
                "device-1", "service-1", "char-1", true, true, false, true, false);

        BluetoothCharacteristic characteristic = device.getBluetoothCharacteristic("service-1", "char-1");

        assertEquals("service-1", characteristic.getServiceUUID());
        assertEquals("char-1", characteristic.getCharacteristicUUID());
        assertNull(device.getBluetoothCharacteristic("service-1", "missing"));
        assertNull(device.getBluetoothCharacteristic("missing", "char-1"));
    }
}
