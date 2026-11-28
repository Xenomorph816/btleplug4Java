package org.btleplug4Java.exception;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Tests the exception factories and their user-facing messages.
 */
class Btleplug4JavaExceptionTest {

    @Test
    void alreadyInitializedFactoryBuildsMessage() {
        Btleplug4JavaAlreadyInitializedException exception =
                Btleplug4JavaAlreadyInitializedException.buildBtleplug4JavaAlreadyInitializedException();

        assertEquals("Error: Bluetooth system is already initialized.", exception.getMessage());
    }

    @Test
    void invalidUtf8IdFactoryBuildsMessage() {
        Btleplug4JavaInvalidUTF8IdException exception =
                Btleplug4JavaInvalidUTF8IdException.buildBtleplug4JavaInvalidUTF8IdException();

        assertEquals("Error: Invalid UTF-8 sequence in device ID.", exception.getMessage());
    }

    @Test
    void invalidUtf8UuidFactoryAppendsUuid() {
        Btleplug4JavaInvalidUTF8UUIDException exception =
                Btleplug4JavaInvalidUTF8UUIDException.buildBtleplug4JavaInvalidUTF8UUIDException("char-1");

        assertEquals(Btleplug4JavaInvalidUTF8UUIDException.BTLEPLUG4JAVA_INVALID_UTF8_UUID_MESSAGE + "char-1",
                exception.getMessage());
    }

    @Test
    void invalidUuidFormatFactoryAppendsUuid() {
        Btleplug4JavaInvalidUUIDFormatException exception =
                Btleplug4JavaInvalidUUIDFormatException.buildBtleplug4JavaInvalidUUIDFormatException("char-1");

        assertEquals(Btleplug4JavaInvalidUUIDFormatException.BTLEPLUG4JAVA_INVALID_UUID_FORMAT_EXCEPTION_MESSAGE
                + "char-1", exception.getMessage());
    }

    @Test
    void invalidWriteLengthFactoryBuildsMessage() {
        Btleplug4JavaInvalidWriteLengthException exception =
                Btleplug4JavaInvalidWriteLengthException.buildBtleplug4JavaInvalidWriteLengthException();

        assertEquals("Error: Invalid data length passed to blue_tooth_write_characteristic.",
                exception.getMessage());
    }

    @Test
    void notInitializedFactoryBuildsMessage() {
        Btleplug4JavaNotInitializedException exception =
                Btleplug4JavaNotInitializedException.buildBtleplug4JavaNotInitializedException();

        assertEquals("Error: BluetoothState was not initialized.", exception.getMessage());
    }

    @Test
    void nullPointerFactoryAppendsNativeFunctionName() {
        Btleplug4JavaNullPointerException exception =
                Btleplug4JavaNullPointerException.buildBtleplug4JavaNullPointerException("blue_tooth_connect");

        assertEquals("Error: Null pointer passed to blue_tooth_connect", exception.getMessage());
    }

    @Test
    void shutDownFactoryBuildsMessage() {
        Btleplug4JavaShutDownException exception =
                Btleplug4JavaShutDownException.buildBtleplug4JavaShutDownException();

        assertEquals("Error: The native Bluetooth system is shut down or shutting down.",
                exception.getMessage());
    }

    @Test
    void tokioRuntimeFactoryBuildsMessage() {
        Btleplug4JavaTokioRuntimeException exception =
                Btleplug4JavaTokioRuntimeException.buildBtleplug4JavaTokioRuntimeException();

        assertEquals("Error: Failed to build Tokio runtime.", exception.getMessage());
    }

    @Test
    void messageConstructorsRetainSuppliedMessage() {
        assertEquals("uuid message",
                new Btleplug4JavaInvalidUTF8UUIDException("uuid message").getMessage());
        assertEquals("format message",
                new Btleplug4JavaInvalidUUIDFormatException("format message").getMessage());
        assertEquals("null message",
                new Btleplug4JavaNullPointerException("null message").getMessage());
    }
}
