package org.btleplug4Java;

import com.sun.jna.Memory;
import org.btleplug4Java.events.BluetoothEvent;
import org.btleplug4Java.events.BluetoothEventDisconnectionComplete;
import org.btleplug4Java.events.BluetoothEventError;
import org.btleplug4Java.exception.Btleplug4JavaAlreadyInitializedException;
import org.btleplug4Java.exception.Btleplug4JavaNotInitializedException;
import org.btleplug4Java.exception.Btleplug4JavaNullPointerException;
import org.btleplug4Java.exception.Btleplug4JavaShutDownException;
import org.btleplug4Java.exception.Btleplug4JavaTokioRuntimeException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests the lifecycle operations of {@link BluetoothManager}: initialization
 * error mapping, scanning, shutdown/close, and simple accessors.
 */
@ExtendWith(NativeLibraryMockExtension.class)
@Timeout(value = 10, unit = TimeUnit.SECONDS)
class BluetoothManagerLifecycleTest {

    private BtleplugNativeLibrary nativeLibrary;
    private BluetoothManager manager;

    @BeforeEach
    void setUp() {
        nativeLibrary = mock(BtleplugNativeLibrary.class);
        BtleplugNativeLibrary.setMock(nativeLibrary);
        manager = new BluetoothManager();
    }

    @AfterEach
    void tearDown() throws Exception {
        manager.close();
    }

    private static Stream<Arguments> initializationErrorMappings() {
        return Stream.of(
                Arguments.of(BtleplugNativeLibrary.ERROR_SHUTDOWN,
                        Btleplug4JavaShutDownException.class),
                Arguments.of(BtleplugNativeLibrary.ERROR_ALREADY_INITIALIZED,
                        Btleplug4JavaAlreadyInitializedException.class),
                Arguments.of(BtleplugNativeLibrary.ERROR_NULL_POINTER,
                        Btleplug4JavaNullPointerException.class),
                Arguments.of(BtleplugNativeLibrary.ERROR_TOKIO_RUNTIME,
                        Btleplug4JavaTokioRuntimeException.class),
                Arguments.of(-99, RuntimeException.class));
    }

    private static Stream<Arguments> scanErrorMappings() {
        return Stream.of(
                Arguments.of(BtleplugNativeLibrary.ERROR_SHUTDOWN,
                        Btleplug4JavaShutDownException.class),
                Arguments.of(BtleplugNativeLibrary.ERROR_NOT_INITIALIZED,
                        Btleplug4JavaNotInitializedException.class),
                Arguments.of(-99, RuntimeException.class));
    }

    // ------------------------------------------------------------
    // Initialization
    // ------------------------------------------------------------

    @Test
    void buildBluetoothManagerInitializesNativeRuntime() {
        when(nativeLibrary.blue_tooth_initialize(any(BlueToothCallbacks.class)))
                .thenReturn(BtleplugNativeLibrary.SUCCESS);

        BluetoothManager built = BluetoothManager.buildBluetoothManager();

        assertNotNull(built);
        verify(nativeLibrary).blue_tooth_initialize(any(BlueToothCallbacks.class));
        try {
            built.close();
        } catch (Exception exception) {
            throw new AssertionError("Failed to close manager", exception);
        }
    }

    @ParameterizedTest
    @MethodSource("initializationErrorMappings")
    void initializeMapsErrorCodes(int errorCode, Class<? extends Exception> expectedType) {
        when(nativeLibrary.blue_tooth_initialize(any(BlueToothCallbacks.class)))
                .thenReturn(errorCode);

        Exception exception = assertThrows(Exception.class, manager::initialize);

        assertEquals(expectedType, exception.getClass());
    }

    @Test
    void initializeSuccessStartsEventProcessing() throws Exception {
        when(nativeLibrary.blue_tooth_initialize(any(BlueToothCallbacks.class)))
                .thenReturn(BtleplugNativeLibrary.SUCCESS);
        TestFixtures.RecordingDeviceListener listener = new TestFixtures.RecordingDeviceListener();
        manager.addBluetoothDeviceListener(listener);

        manager.initialize();
        manager.addBluetoothEvent(BluetoothEventError.buildBluetoothEventError("device-1", "boom"));

        assertTrue(listener.errorLatch.await(2, TimeUnit.SECONDS));
        verify(nativeLibrary).blue_tooth_initialize(any(BlueToothCallbacks.class));
    }

    // ------------------------------------------------------------
    // Scanning
    // ------------------------------------------------------------

    @Test
    void startScanningCallsNativeLibrary() throws Exception {
        when(nativeLibrary.blue_tooth_start_scan()).thenReturn(BtleplugNativeLibrary.SUCCESS);

        manager.startScanningForBluetoothDevices();

        verify(nativeLibrary).blue_tooth_start_scan();
    }

    @ParameterizedTest
    @MethodSource("scanErrorMappings")
    void startScanningMapsErrorCodes(int errorCode, Class<? extends Exception> expectedType) {
        when(nativeLibrary.blue_tooth_start_scan()).thenReturn(errorCode);

        Exception exception = assertThrows(Exception.class,
                manager::startScanningForBluetoothDevices);

        assertEquals(expectedType, exception.getClass());
    }

    @Test
    void stopScanningCallsNativeLibrary() throws Exception {
        when(nativeLibrary.blue_tooth_stop_scan()).thenReturn(BtleplugNativeLibrary.SUCCESS);

        manager.stopScanningForBluetoothDevices();

        verify(nativeLibrary).blue_tooth_stop_scan();
    }

    @ParameterizedTest
    @MethodSource("scanErrorMappings")
    void stopScanningMapsErrorCodes(int errorCode, Class<? extends Exception> expectedType) {
        when(nativeLibrary.blue_tooth_stop_scan()).thenReturn(errorCode);

        Exception exception = assertThrows(Exception.class,
                manager::stopScanningForBluetoothDevices);

        assertEquals(expectedType, exception.getClass());
    }

    // ------------------------------------------------------------
    // Shutdown / close
    // ------------------------------------------------------------

    @Test
    void shutdownStopsScanningAndNativeRuntime() throws Exception {
        when(nativeLibrary.blue_tooth_initialize(any(BlueToothCallbacks.class)))
                .thenReturn(BtleplugNativeLibrary.SUCCESS);
        when(nativeLibrary.blue_tooth_stop_scan()).thenReturn(BtleplugNativeLibrary.SUCCESS);
        when(nativeLibrary.blue_tooth_shutdown()).thenReturn(BtleplugNativeLibrary.SUCCESS);
        manager.initialize();

        manager.shutdown();

        verify(nativeLibrary).blue_tooth_stop_scan();
        verify(nativeLibrary).blue_tooth_shutdown();
    }

    @Test
    void closeCompletesThePublisher() throws Exception {
        TestFixtures.CollectingSubscriber subscriber = new TestFixtures.CollectingSubscriber();
        manager.subscribe(subscriber);

        manager.close();

        assertTrue(subscriber.awaitComplete(2, TimeUnit.SECONDS));
    }

    // ------------------------------------------------------------
    // Accessors
    // ------------------------------------------------------------

    @Test
    void buildServiceSetFromPointerReadsAllStrings() {
        Memory services = TestFixtures.stringArray("service-a", "service-b", "service-c");

        Set<String> serviceUUIDs = manager.buildServiceSetFromPointer(services, 3);

        assertEquals(Set.of("service-a", "service-b", "service-c"), serviceUUIDs);
    }

    @Test
    void eventQueuePreservesInsertionOrder() throws Exception {
        BluetoothEvent first = BluetoothEventError.buildBluetoothEventError("device-1", "first");
        BluetoothEvent second = BluetoothEventError.buildBluetoothEventError("device-2", "second");

        manager.addBluetoothEvent(first);
        manager.addBluetoothEvent(second);

        assertSame(first, manager.getNextBluetoothEvent());
        assertSame(second, manager.getNextBluetoothEvent());
        assertTrue(manager.getBluetoothEventQueue().isEmpty());
    }

    @Test
    void disconnectionFutureCanBeSetAndRead() {
        CompletableFuture<BluetoothEventDisconnectionComplete> future = new CompletableFuture<>();

        manager.setCompletableFutureOnDeviceDisconnectionCompleteEvent(future);

        assertSame(future, manager.getCompletableFutureOnDeviceDisconnectionCompleteEvent());
    }

    @Test
    void shutdownIsBestEffortWhenNativeShutdownFails() throws Exception {
        when(nativeLibrary.blue_tooth_shutdown())
                .thenReturn(BtleplugNativeLibrary.ERROR_NOT_INITIALIZED);

        manager.shutdown();

        verify(nativeLibrary, timeout(2000)).blue_tooth_shutdown();
    }
}
