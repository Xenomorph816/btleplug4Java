package org.btleplug4Java;

import org.btleplug4Java.exception.Btleplug4JavaInvalidUTF8IdException;
import org.btleplug4Java.exception.Btleplug4JavaInvalidUTF8UUIDException;
import org.btleplug4Java.exception.Btleplug4JavaInvalidUUIDFormatException;
import org.btleplug4Java.exception.Btleplug4JavaInvalidWriteLengthException;
import org.btleplug4Java.exception.Btleplug4JavaNotInitializedException;
import org.btleplug4Java.exception.Btleplug4JavaNullPointerException;
import org.btleplug4Java.exception.Btleplug4JavaShutDownException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mockito;

import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Tests the native-operation wrappers on {@link BluetoothDevice}, including every
 * documented native error-code mapping and the guard paths that must not call
 * into the native library.
 */
@ExtendWith(NativeLibraryMockExtension.class)
class BluetoothDeviceNativeOperationTest {

    private BtleplugNativeLibrary nativeLibrary;

    @BeforeEach
    void setUp() {
        nativeLibrary = Mockito.mock(BtleplugNativeLibrary.class);
        BtleplugNativeLibrary.setMock(nativeLibrary);
    }

    private static Stream<Arguments> commonErrorMappings() {
        return Stream.of(
                Arguments.of(BtleplugNativeLibrary.ERROR_SHUTDOWN, Btleplug4JavaShutDownException.class),
                Arguments.of(BtleplugNativeLibrary.ERROR_NULL_POINTER, Btleplug4JavaNullPointerException.class),
                Arguments.of(BtleplugNativeLibrary.ERROR_INVALID_UTF8_ID, Btleplug4JavaInvalidUTF8IdException.class),
                Arguments.of(BtleplugNativeLibrary.ERROR_NOT_INITIALIZED, Btleplug4JavaNotInitializedException.class),
                Arguments.of(-99, RuntimeException.class));
    }

    private static Stream<Arguments> characteristicErrorMappings() {
        return Stream.of(
                Arguments.of(BtleplugNativeLibrary.ERROR_SHUTDOWN, Btleplug4JavaShutDownException.class),
                Arguments.of(BtleplugNativeLibrary.ERROR_NULL_POINTER, Btleplug4JavaNullPointerException.class),
                Arguments.of(BtleplugNativeLibrary.ERROR_INVALID_UTF8_ID, Btleplug4JavaInvalidUTF8IdException.class),
                Arguments.of(BtleplugNativeLibrary.ERROR_INVALID_UTF8_UUID, Btleplug4JavaInvalidUTF8UUIDException.class),
                Arguments.of(BtleplugNativeLibrary.ERROR_INVALID_UUID_FORMAT, Btleplug4JavaInvalidUUIDFormatException.class),
                Arguments.of(BtleplugNativeLibrary.ERROR_NOT_INITIALIZED, Btleplug4JavaNotInitializedException.class),
                Arguments.of(-99, RuntimeException.class));
    }

    private static Stream<Arguments> writeErrorMappings() {
        return Stream.of(
                Arguments.of(BtleplugNativeLibrary.ERROR_SHUTDOWN, Btleplug4JavaShutDownException.class),
                Arguments.of(BtleplugNativeLibrary.ERROR_NULL_POINTER, Btleplug4JavaNullPointerException.class),
                Arguments.of(BtleplugNativeLibrary.ERROR_INVALID_UTF8_ID, Btleplug4JavaInvalidUTF8IdException.class),
                Arguments.of(BtleplugNativeLibrary.ERROR_INVALID_UTF8_UUID, Btleplug4JavaInvalidUTF8UUIDException.class),
                Arguments.of(BtleplugNativeLibrary.ERROR_INVALID_UUID_FORMAT, Btleplug4JavaInvalidUUIDFormatException.class),
                Arguments.of(BtleplugNativeLibrary.ERROR_INVALID_WRITE_LEN, Btleplug4JavaInvalidWriteLengthException.class),
                Arguments.of(BtleplugNativeLibrary.ERROR_NOT_INITIALIZED, Btleplug4JavaNotInitializedException.class),
                Arguments.of(-99, Exception.class));
    }

    private static BluetoothDevice deviceWithCharacteristic(boolean read,
                                                            boolean write,
                                                            boolean writeWithoutResponse,
                                                            boolean notify,
                                                            boolean indicate) {
        return TestFixtures.deviceWithCharacteristic(
                "device-1",
                "service-1",
                "char-1",
                read,
                write,
                writeWithoutResponse,
                notify,
                indicate);
    }

    // ------------------------------------------------------------
    // connect
    // ------------------------------------------------------------

    @Test
    void connectCallsNativeLibrary() throws Exception {
        BluetoothDevice device = new BluetoothDevice("device-1", "Device 1");

        device.connect();

        verify(nativeLibrary).blue_tooth_connect("device-1");
    }

    @ParameterizedTest
    @MethodSource("commonErrorMappings")
    void connectMapsErrorCodes(int errorCode, Class<? extends Exception> expectedType) {
        BluetoothDevice device = new BluetoothDevice("device-1", "Device 1");
        device.setWriteInProgress();
        when(nativeLibrary.blue_tooth_connect("device-1")).thenReturn(errorCode);

        Exception exception = assertThrows(Exception.class, device::connect);

        assertEquals(expectedType, exception.getClass());
        assertFalse(device.isWriteInProgress());
    }

    // ------------------------------------------------------------
    // disconnect
    // ------------------------------------------------------------

    @Test
    void disconnectSuccessMarksDeviceDisconnected() throws Exception {
        BluetoothDevice device = new BluetoothDevice("device-1", "Device 1");
        device.setConnected();

        device.disconnect();

        verify(nativeLibrary).blue_tooth_disconnect("device-1");
        assertFalse(device.isConnected());
    }

    @ParameterizedTest
    @MethodSource("commonErrorMappings")
    void disconnectMapsErrorCodes(int errorCode, Class<? extends Exception> expectedType) {
        BluetoothDevice device = new BluetoothDevice("device-1", "Device 1");
        device.setConnected();
        device.setWriteInProgress();
        when(nativeLibrary.blue_tooth_disconnect("device-1")).thenReturn(errorCode);

        Exception exception = assertThrows(Exception.class, device::disconnect);

        assertEquals(expectedType, exception.getClass());
        assertFalse(device.isWriteInProgress());
        assertTrue(device.isConnected());
    }

    // ------------------------------------------------------------
    // startDiscovery
    // ------------------------------------------------------------

    @Test
    void startDiscoveryCallsNativeLibrary() throws Exception {
        BluetoothDevice device = new BluetoothDevice("device-1", "Device 1");

        device.startDiscovery();

        verify(nativeLibrary).blue_tooth_discover_characteristics("device-1");
    }

    @ParameterizedTest
    @MethodSource("commonErrorMappings")
    void startDiscoveryMapsErrorCodes(int errorCode, Class<? extends Exception> expectedType) {
        BluetoothDevice device = new BluetoothDevice("device-1", "Device 1");
        device.setWriteInProgress();
        when(nativeLibrary.blue_tooth_discover_characteristics("device-1")).thenReturn(errorCode);

        Exception exception = assertThrows(Exception.class, device::startDiscovery);

        assertEquals(expectedType, exception.getClass());
        assertFalse(device.isWriteInProgress());
    }

    // ------------------------------------------------------------
    // readCharacteristic
    // ------------------------------------------------------------

    @Test
    void readCharacteristicCallsNativeLibrary() throws Exception {
        BluetoothDevice device = deviceWithCharacteristic(true, false, false, false, false);

        device.readCharacteristic("service-1", "char-1");

        verify(nativeLibrary).blue_tooth_read_characteristic("device-1", "char-1");
    }

    @ParameterizedTest
    @MethodSource("characteristicErrorMappings")
    void readCharacteristicMapsErrorCodes(int errorCode, Class<? extends Exception> expectedType) {
        BluetoothDevice device = deviceWithCharacteristic(true, false, false, false, false);
        device.setWriteInProgress();
        when(nativeLibrary.blue_tooth_read_characteristic("device-1", "char-1")).thenReturn(errorCode);

        Exception exception = assertThrows(Exception.class,
                () -> device.readCharacteristic("service-1", "char-1"));

        assertEquals(expectedType, exception.getClass());
        assertFalse(device.isWriteInProgress());
    }

    @Test
    void readCharacteristicWithoutReadSupportDoesNotCallNative() throws Exception {
        BluetoothDevice device = deviceWithCharacteristic(false, false, false, false, false);

        device.readCharacteristic("service-1", "char-1");

        verifyNoInteractions(nativeLibrary);
    }

    @Test
    void readUnknownCharacteristicDoesNotCallNative() throws Exception {
        BluetoothDevice device = new BluetoothDevice("device-1", "Device 1");

        device.readCharacteristic("service-1", "char-1");

        verifyNoInteractions(nativeLibrary);
    }

    // ------------------------------------------------------------
    // writeDataToCharacteristic
    // ------------------------------------------------------------

    @Test
    void writeCharacteristicCallsNativeLibrary() throws Exception {
        BluetoothDevice device = deviceWithCharacteristic(false, true, false, false, false);
        byte[] data = {1, 2, 3};

        device.writeDataToCharacteristic("service-1", "char-1", data, data.length);

        verify(nativeLibrary).blue_tooth_write_characteristic("device-1", "char-1", data, data.length);
        assertTrue(device.isWriteInProgress());
    }

    @Test
    void writeCharacteristicWithWriteWithoutResponseCallsNativeLibrary() throws Exception {
        BluetoothDevice device = deviceWithCharacteristic(false, false, true, false, false);
        byte[] data = {4, 5};

        device.writeDataToCharacteristic("service-1", "char-1", data, data.length);

        verify(nativeLibrary).blue_tooth_write_characteristic("device-1", "char-1", data, data.length);
    }

    @ParameterizedTest
    @MethodSource("writeErrorMappings")
    void writeCharacteristicMapsErrorCodes(int errorCode, Class<? extends Exception> expectedType) {
        BluetoothDevice device = deviceWithCharacteristic(false, true, false, false, false);
        byte[] data = {1, 2, 3};
        when(nativeLibrary.blue_tooth_write_characteristic(
                eq("device-1"), eq("char-1"), any(byte[].class), anyInt())).thenReturn(errorCode);

        Exception exception = assertThrows(Exception.class,
                () -> device.writeDataToCharacteristic("service-1", "char-1", data, data.length));

        assertEquals(expectedType, exception.getClass());
        assertFalse(device.isWriteInProgress());
    }

    @Test
    void writeInvalidDataDoesNotCallNative() throws Exception {
        BluetoothDevice device = deviceWithCharacteristic(false, true, false, false, false);
        byte[] data = {1, 2, 3};

        device.writeDataToCharacteristic("service-1", "char-1", null, 1);
        device.writeDataToCharacteristic("service-1", "char-1", data, -1);
        device.writeDataToCharacteristic("service-1", "char-1", data, data.length + 1);

        verifyNoInteractions(nativeLibrary);
        assertFalse(device.isWriteInProgress());
    }

    @Test
    void writeWhileWriteInProgressDoesNotCallNative() throws Exception {
        BluetoothDevice device = deviceWithCharacteristic(false, true, false, false, false);
        byte[] data = {1};

        device.setWriteInProgress();
        device.writeDataToCharacteristic("service-1", "char-1", data, data.length);

        verifyNoInteractions(nativeLibrary);
        assertTrue(device.isWriteInProgress());
    }

    @Test
    void writeWithoutWriteSupportDoesNotCallNative() throws Exception {
        BluetoothDevice device = deviceWithCharacteristic(false, false, false, false, false);

        device.writeDataToCharacteristic("service-1", "char-1", new byte[]{1}, 1);

        verifyNoInteractions(nativeLibrary);
    }

    @Test
    void writeUnknownCharacteristicDoesNotCallNative() throws Exception {
        BluetoothDevice device = new BluetoothDevice("device-1", "Device 1");

        device.writeDataToCharacteristic("service-1", "char-1", new byte[]{1}, 1);

        verifyNoInteractions(nativeLibrary);
    }

    // ------------------------------------------------------------
    // subscribe
    // ------------------------------------------------------------

    @Test
    void subscribeCallsNativeLibrary() throws Exception {
        BluetoothDevice device = deviceWithCharacteristic(false, false, false, true, false);

        device.subscribe("service-1", "char-1");

        verify(nativeLibrary).blue_tooth_subscribe("device-1", "char-1");
        assertTrue(device.isWriteInProgress());
    }

    @Test
    void subscribeWithIndicateCallsNativeLibrary() throws Exception {
        BluetoothDevice device = deviceWithCharacteristic(false, false, false, false, true);

        device.subscribe("service-1", "char-1");

        verify(nativeLibrary).blue_tooth_subscribe("device-1", "char-1");
    }

    @ParameterizedTest
    @MethodSource("characteristicErrorMappings")
    void subscribeMapsErrorCodes(int errorCode, Class<? extends Exception> expectedType) {
        BluetoothDevice device = deviceWithCharacteristic(false, false, false, true, false);
        device.setWriteInProgress();
        when(nativeLibrary.blue_tooth_subscribe("device-1", "char-1")).thenReturn(errorCode);

        Exception exception = assertThrows(Exception.class,
                () -> device.subscribe("service-1", "char-1"));

        assertEquals(expectedType, exception.getClass());
        assertFalse(device.isWriteInProgress());
    }

    @Test
    void subscribeWithoutNotifyOrIndicateDoesNotCallNative() throws Exception {
        BluetoothDevice device = deviceWithCharacteristic(false, false, false, false, false);

        device.subscribe("service-1", "char-1");

        verifyNoInteractions(nativeLibrary);
    }

    @Test
    void subscribeUnknownCharacteristicDoesNotCallNative() throws Exception {
        BluetoothDevice device = new BluetoothDevice("device-1", "Device 1");

        device.subscribe("service-1", "char-1");

        verifyNoInteractions(nativeLibrary);
    }

    // ------------------------------------------------------------
    // unsubscribe
    // ------------------------------------------------------------

    @Test
    void unsubscribeCallsNativeLibrary() throws Exception {
        BluetoothDevice device = deviceWithCharacteristic(false, false, false, true, false);

        device.unsubscribe("service-1", "char-1");

        verify(nativeLibrary).blue_tooth_unsubscribe("device-1", "char-1");
        assertTrue(device.isWriteInProgress());
    }

    @ParameterizedTest
    @MethodSource("characteristicErrorMappings")
    void unsubscribeMapsErrorCodes(int errorCode, Class<? extends Exception> expectedType) {
        BluetoothDevice device = deviceWithCharacteristic(false, false, false, true, false);
        device.setWriteInProgress();
        when(nativeLibrary.blue_tooth_unsubscribe("device-1", "char-1")).thenReturn(errorCode);

        Exception exception = assertThrows(Exception.class,
                () -> device.unsubscribe("service-1", "char-1"));

        assertEquals(expectedType, exception.getClass());
        assertFalse(device.isWriteInProgress());
    }

    @Test
    void unsubscribeWithoutNotifyOrIndicateDoesNotCallNative() throws Exception {
        BluetoothDevice device = deviceWithCharacteristic(false, false, false, false, false);

        device.unsubscribe("service-1", "char-1");

        verifyNoInteractions(nativeLibrary);
    }

    @Test
    void unsubscribeUnknownCharacteristicDoesNotCallNative() throws Exception {
        BluetoothDevice device = new BluetoothDevice("device-1", "Device 1");

        device.unsubscribe("service-1", "char-1");

        verifyNoInteractions(nativeLibrary);
    }
}
