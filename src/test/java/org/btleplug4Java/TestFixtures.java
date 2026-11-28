package org.btleplug4Java;

import com.google.gson.JsonObject;
import com.sun.jna.Memory;
import com.sun.jna.Native;
import org.btleplug4Java.events.BluetoothDeviceFoundEvent;
import org.btleplug4Java.events.BluetoothEvent;
import org.btleplug4Java.events.BluetoothEventError;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Flow;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Shared helpers for the Bluetooth manager/device tests.
 */
final class TestFixtures {

    private TestFixtures() {
    }

    /**
     * Builds a characteristic with the requested GATT properties.
     */
    static BluetoothCharacteristic characteristic(String serviceUUID,
                                                 String characteristicUUID,
                                                 boolean read,
                                                 boolean write,
                                                 boolean writeWithoutResponse,
                                                 boolean notify,
                                                 boolean indicate) {
        JsonObject jsonObject = new JsonObject();
        jsonObject.addProperty(BluetoothCharacteristic.SERVICE_UUID_JSON_KEY, serviceUUID);
        jsonObject.addProperty(BluetoothCharacteristic.CHARACTERISTICS_UUID_JSON_KEY, characteristicUUID);

        JsonObject properties = new JsonObject();
        properties.addProperty(BluetoothCharacteristic.PROPERTIES_BROADCAST_JSON_KEY, false);
        properties.addProperty(BluetoothCharacteristic.PROPERTIES_READ_JSON_KEY, read);
        properties.addProperty(BluetoothCharacteristic.PROPERTIES_WRITE_WITHOUT_RESPONSE_JSON_KEY, writeWithoutResponse);
        properties.addProperty(BluetoothCharacteristic.PROPERTIES_WRITE_JSON_KEY, write);
        properties.addProperty(BluetoothCharacteristic.PROPERTIES_NOTIFY_JSON_KEY, notify);
        properties.addProperty(BluetoothCharacteristic.PROPERTIES_INDICATE_JSON_KEY, indicate);
        jsonObject.add(BluetoothCharacteristic.CHARACTERISTICS_PROPERTIES_JSON_KEY, properties);

        return BluetoothCharacteristic.buildBluetoothCharacteristic(jsonObject);
    }

    /**
     * Builds a device with one characteristic.
     */
    static BluetoothDevice deviceWithCharacteristic(String deviceID,
                                                    String serviceUUID,
                                                    String characteristicUUID,
                                                    boolean read,
                                                    boolean write,
                                                    boolean writeWithoutResponse,
                                                    boolean notify,
                                                    boolean indicate) {
        BluetoothDevice device = new BluetoothDevice(deviceID, "Device " + deviceID);
        device.addBluetoothCharacteristic(characteristic(
                serviceUUID,
                characteristicUUID,
                read,
                write,
                writeWithoutResponse,
                notify,
                indicate));
        return device;
    }

    /**
     * Builds a native array of null-terminated UTF-8 strings.
     * <p>
     * The returned {@link Memory} contains both the pointer array and the string
     * data, so the caller only has to keep the returned object reachable for the
     * duration of the callback.
     * </p>
     */
    static Memory stringArray(String... values) {
        int pointerSize = Native.POINTER_SIZE;
        int headerSize = pointerSize * values.length;
        byte[][] encoded = new byte[values.length][];
        int[] offsets = new int[values.length];

        int totalSize = headerSize;
        for (int i = 0; i < values.length; i++) {
            encoded[i] = values[i].getBytes(StandardCharsets.UTF_8);
            offsets[i] = totalSize;
            totalSize += encoded[i].length + 1;
        }

        Memory memory = new Memory(Math.max(totalSize, 1));
        for (int i = 0; i < values.length; i++) {
            memory.write(offsets[i], encoded[i], 0, encoded[i].length);
            memory.setByte(offsets[i] + encoded[i].length, (byte) 0);
            memory.setPointer((long) pointerSize * i, memory.share(offsets[i]));
        }
        return memory;
    }

    /**
     * Copies bytes into native memory.
     */
    static Memory dataPointer(byte... data) {
        Memory memory = new Memory(Math.max(data.length, 1));
        if (data.length > 0) {
            memory.write(0, data, 0, data.length);
        }
        return memory;
    }

    /**
     * Collects every event published by a {@link Flow.Publisher}.
     */
    static final class CollectingSubscriber implements Flow.Subscriber<BluetoothEvent> {

        private final BlockingQueue<BluetoothEvent> events = new LinkedBlockingQueue<>();
        private final CountDownLatch complete = new CountDownLatch(1);

        @Override
        public void onSubscribe(Flow.Subscription subscription) {
            subscription.request(Long.MAX_VALUE);
        }

        @Override
        public void onNext(BluetoothEvent item) {
            events.add(item);
        }

        @Override
        public void onError(Throwable throwable) {
        }

        @Override
        public void onComplete() {
            complete.countDown();
        }

        BluetoothEvent poll(long timeout, TimeUnit unit) throws InterruptedException {
            return events.poll(timeout, unit);
        }

        BluetoothEvent poll() throws InterruptedException {
            return poll(200, TimeUnit.MILLISECONDS);
        }

        boolean awaitComplete(long timeout, TimeUnit unit) throws InterruptedException {
            return complete.await(timeout, unit);
        }
    }

    /**
     * Device listener that records every callback it receives.
     */
    static final class RecordingDeviceListener implements BluetoothDeviceListener {

        final AtomicReference<BluetoothDeviceFoundEvent> foundEvent = new AtomicReference<>();
        final AtomicReference<BluetoothDevice> discoveredDevice = new AtomicReference<>();
        final AtomicReference<BluetoothEventError> errorEvent = new AtomicReference<>();

        final CountDownLatch foundLatch = new CountDownLatch(1);
        final CountDownLatch discoveryLatch = new CountDownLatch(1);
        final CountDownLatch errorLatch = new CountDownLatch(1);

        @Override
        public void processBluetoothDeviceFoundEvent(BluetoothDeviceFoundEvent bluetoothDeviceFoundEvent) {
            foundEvent.set(bluetoothDeviceFoundEvent);
            foundLatch.countDown();
        }

        @Override
        public void processDiscoveryComplete(BluetoothDevice bluetoothDevice) {
            discoveredDevice.set(bluetoothDevice);
            discoveryLatch.countDown();
        }

        @Override
        public void processOnError(BluetoothEventError bluetoothEventError) {
            errorEvent.set(bluetoothEventError);
            errorLatch.countDown();
        }
    }

    /**
     * Service listener that records every callback it receives.
     */
    static final class RecordingServiceListener implements BluetoothServiceListener {

        private final String serviceUUID;

        final AtomicReference<BluetoothDeviceFoundEvent> foundEvent = new AtomicReference<>();
        final AtomicReference<BluetoothDevice> discoveredDevice = new AtomicReference<>();
        final AtomicReference<BluetoothEventError> errorEvent = new AtomicReference<>();

        final CountDownLatch foundLatch = new CountDownLatch(1);
        final CountDownLatch discoveryLatch = new CountDownLatch(1);
        final CountDownLatch errorLatch = new CountDownLatch(1);

        RecordingServiceListener(String serviceUUID) {
            this.serviceUUID = serviceUUID;
        }

        @Override
        public void processBluetoothDeviceFoundEvent(BluetoothDeviceFoundEvent bluetoothDeviceFoundEvent) {
            foundEvent.set(bluetoothDeviceFoundEvent);
            foundLatch.countDown();
        }

        @Override
        public void processOnDiscoveryComplete(BluetoothDevice bluetoothDevice) {
            discoveredDevice.set(bluetoothDevice);
            discoveryLatch.countDown();
        }

        @Override
        public void processOnError(BluetoothEventError bluetoothEventError) {
            errorEvent.set(bluetoothEventError);
            errorLatch.countDown();
        }

        @Override
        public String getServiceUUID() {
            return serviceUUID;
        }
    }

    /**
     * Data listener that records the bytes and length it receives.
     */
    static final class RecordingDataListener implements BluetoothDataListener {

        private final String characteristicUUID;

        final AtomicReference<byte[]> data = new AtomicReference<>();
        final AtomicInteger length = new AtomicInteger(-1);
        final CountDownLatch latch = new CountDownLatch(1);

        RecordingDataListener(String characteristicUUID) {
            this.characteristicUUID = characteristicUUID;
        }

        @Override
        public void processData(byte[] data, int len) {
            this.data.set(data);
            this.length.set(len);
            latch.countDown();
        }

        @Override
        public String getCharacteristicsUUID() {
            return characteristicUUID;
        }
    }
}
