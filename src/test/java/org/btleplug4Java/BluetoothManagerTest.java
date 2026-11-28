package org.btleplug4Java;

import org.btleplug4Java.events.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mockito;

import java.util.Set;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests for the {@link BluetoothManager} class.
 * Verifies event queue handling and listener management.
 */
@ExtendWith(NativeLibraryMockExtension.class)
@Timeout(value = 10, unit = TimeUnit.SECONDS)
class BluetoothManagerTest {

    private BluetoothManager manager;

    /**
     * Initializes the manager before each test.
     */
    @BeforeEach
    void setUp() {
        BtleplugNativeLibrary mockNativeLibrary = Mockito.mock(BtleplugNativeLibrary.class);
        BtleplugNativeLibrary.setMock(mockNativeLibrary);
        // Not initialized on purpose: these tests exercise the manager's state and
        // queue directly, without the event-loop thread consuming events.
        manager = new BluetoothManager();
    }

    /**
     * Cleans up the manager after each test.
     * @throws Exception if an error occurs during cleanup
     */
    @AfterEach
    void cleanUp() throws Exception {
        manager.close();
    }

    /**
     * Tests adding a service listener to the manager.
     */
    @Test
    void testAddBluetoothServiceListener() {
        BluetoothServiceListener listener = new BluetoothServiceListener() {
            @Override
            public void processBluetoothDeviceFoundEvent(BluetoothDeviceFoundEvent bluetoothDeviceFoundEvent) {
            }

            @Override
            public void processOnDiscoveryComplete(BluetoothDevice bluetoothDevice) {
            }

            @Override
            public void processOnError(BluetoothEventError bluetoothEventError) {

            }

            @Override
            public String getServiceUUID() {
                return "service-uuid-1";
            }
        };
        manager.addBluetoothServiceListener(listener);
        assertSame(listener, manager.getBluetoothServiceListener("service-uuid-1"));
    }

    /**
     * Tests that a duplicate service listener does not overwrite the existing one.
     */
    @Test
    void testAddDuplicateServiceListener() {
        BluetoothServiceListener listener = new BluetoothServiceListener() {
            @Override
            public void processBluetoothDeviceFoundEvent(BluetoothDeviceFoundEvent bluetoothDeviceFoundEvent) {
            }

            @Override
            public void processOnDiscoveryComplete(BluetoothDevice bluetoothDevice) {
            }

            @Override
            public void processOnError(BluetoothEventError bluetoothEventError) {

            }

            @Override
            public String getServiceUUID() {
                return "service-uuid-1";
            }
        };
        manager.addBluetoothServiceListener(listener);
        BluetoothServiceListener listener2 = new BluetoothServiceListener() {
            @Override
            public void processBluetoothDeviceFoundEvent(BluetoothDeviceFoundEvent bluetoothDeviceFoundEvent) {
            }

            @Override
            public void processOnDiscoveryComplete(BluetoothDevice bluetoothDevice) {
            }

            @Override
            public void processOnError(BluetoothEventError bluetoothEventError) {

            }

            @Override
            public String getServiceUUID() {
                return "service-uuid-1";
            }
        };
        manager.addBluetoothServiceListener(listener2);
        assertSame(listener, manager.getBluetoothServiceListener("service-uuid-1"),
                "First listener should not be replaced");
    }

    /**
     * Tests fetching a service listener that does not exist.
     */
    @Test
    void testGetBluetoothServiceListenerUnknown() {
        assertNull(manager.getBluetoothServiceListener("unknown-service"));
    }

    /**
     * Tests that the detected devices list is initially empty.
     */
    @Test
    void testDetectedDevicesEmpty() {
        assertTrue(manager.getAllDetectedBluetoothDevices().isEmpty());
    }

    /**
     * Tests retrieving a detected device by its ID.
     */
    @Test
    void testGetDetectedDeviceById() {
        BluetoothDevice device = new BluetoothDevice("device-1", "Test Device");
        manager.getDetectedBluetoothDevices().put("device-1", device);
        assertSame(device, manager.getDetectedBluetoothDevice("device-1"));
    }

    /**
     * Tests retrieving a detected device by an unknown ID returns null.
     */
    @Test
    void testGetDetectedDeviceByUnknownId() {
        assertNull(manager.getDetectedBluetoothDevice("unknown-device"));
    }

    /**
     * Tests retrieving all detected devices.
     */
    @Test
    void testGetAllDetectedDevices() {
        manager.getDetectedBluetoothDevices().put("device-1", new BluetoothDevice("device-1", "Device 1"));
        manager.getDetectedBluetoothDevices().put("device-2", new BluetoothDevice("device-2", "Device 2"));
        Set<BluetoothDevice> allDevices = manager.getAllDetectedBluetoothDevices();
        assertEquals(2, allDevices.size());
    }

    /**
     * Tests retrieving only the devices that are currently connected.
     */
    @Test
    void testGetAllConnectedDevices() {
        BluetoothDevice device1 = new BluetoothDevice("device-1", "Device 1");
        device1.setConnected();

        manager.getDetectedBluetoothDevices().put("device-1", device1);
        manager.getDetectedBluetoothDevices().put("device-2", new BluetoothDevice("device-2", "Device 2"));

        Set<BluetoothDevice> connected = manager.getAllConnectedBluetoothDevices();
        assertEquals(1, connected.size());
        assertTrue(connected.contains(device1));
    }

    /**
     * Tests polling from an empty queue returns null without blocking indefinitely.
     *
     * @throws InterruptedException if the thread is interrupted while waiting
     */
    @Test
    void testPollEmptyQueue() throws InterruptedException {
        assertNull(manager.getBluetoothEventQueue().poll(100, TimeUnit.MILLISECONDS));
    }

    /**
     * Tests that multiple added events maintain their order when polled.
     *
     * @throws InterruptedException if the thread is interrupted while waiting
     */
    @Test
    void testAddMultipleEventsOrder() throws InterruptedException {
        BluetoothDataEventReadFromCharacteristics event1 =
                BluetoothDataEventReadFromCharacteristics.buildBluetoothDataEventReadFromCharacteristics(
                        "d1", "s1", "c1");
        BluetoothDataEventWriteToCharacteristics event2 =
                BluetoothDataEventWriteToCharacteristics.buildBluetoothDataEventWriteToCharacteristics(
                        "d2", "s2", "c2", new byte[]{1});

        manager.addBluetoothEvent(event1);
        manager.addBluetoothEvent(event2);

        assertSame(event1, manager.getBluetoothEventQueue().poll(1, TimeUnit.SECONDS));
        assertSame(event2, manager.getBluetoothEventQueue().poll(1, TimeUnit.SECONDS));
        assertNull(manager.getBluetoothEventQueue().poll(100, TimeUnit.MILLISECONDS));
    }

    /**
     * Tests adding an event to the manager and polling it back.
     *
     * @throws InterruptedException if the thread is interrupted while waiting
     */
    @Test
    void testAddAndPollEvent() throws InterruptedException {
        BluetoothDataEventReadFromCharacteristics event =
                BluetoothDataEventReadFromCharacteristics.buildBluetoothDataEventReadFromCharacteristics(
                        "device-1", "service-1", "char-1");

        manager.addBluetoothEvent(event);

        assertSame(event, manager.getBluetoothEventQueue().poll(1, TimeUnit.SECONDS));
        assertNull(manager.getBluetoothEventQueue().poll(100, TimeUnit.MILLISECONDS));
    }
}