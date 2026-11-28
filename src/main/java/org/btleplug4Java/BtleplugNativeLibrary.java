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

import com.sun.jna.Library;
import com.sun.jna.Native;

import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * JNA interface for the native btleplug_4_java shared library.
 * <p>
 * Maps each C function exported by the native library to a corresponding Java method.
 * The library is lazily loaded on the first call to {@link #getInstance()} (unless a test mock
 * has been installed via {@link #setMock(BtleplugNativeLibrary)}).
 * Negative return values are the native error codes defined below; each maps to an exception in
 * {@code org.btleplug4Java.exception} as documented on the constant.
 * </p>
 */
public interface BtleplugNativeLibrary extends Library {

    /**
     * The error code returned by the native library when an operation succeeds.
     */
    int SUCCESS = 0;
    /**
     * The error code returned by the native library when an operation fails because the native
     * side has not been initialized. Maps to
     * {@link org.btleplug4Java.exception.Btleplug4JavaNotInitializedException}.
     */
    int ERROR_NOT_INITIALIZED = -1;
    /**
     * The error code returned by the native library when initialization fails because the native
     * side is already initialized. Maps to
     * {@link org.btleplug4Java.exception.Btleplug4JavaAlreadyInitializedException}.
     */
    int ERROR_ALREADY_INITIALIZED = -2;
    /**
     * The error code returned by the native library when an operation fails because a required
     * argument was null. Maps to
     * {@link org.btleplug4Java.exception.Btleplug4JavaNullPointerException}.
     */
    int ERROR_NULL_POINTER = -3;
    /**
     * The error code returned by the native library when an operation fails because the device ID
     * is not valid UTF-8. Maps to
     * {@link org.btleplug4Java.exception.Btleplug4JavaInvalidUTF8IdException}.
     */
    int ERROR_INVALID_UTF8_ID = -4;
    /**
     * The error code returned by the native library when an operation fails because the
     * characteristic UUID is not valid UTF-8. Maps to
     * {@link org.btleplug4Java.exception.Btleplug4JavaInvalidUTF8UUIDException}.
     */
    int ERROR_INVALID_UTF8_UUID = -5;
    /**
     * The error code returned by the native library when an operation fails because the
     * characteristic UUID string cannot be parsed as a UUID. Maps to
     * {@link org.btleplug4Java.exception.Btleplug4JavaInvalidUUIDFormatException}.
     */
    int ERROR_INVALID_UUID_FORMAT = -6;
    /**
     * The error code returned by the native library when an operation fails because the native
     * side has been shut down or is shutting down. Maps to
     * {@link org.btleplug4Java.exception.Btleplug4JavaShutDownException}.
     */
    int ERROR_SHUTDOWN = -7;
    /**
     * The error code returned by the native library when a write fails because the data length is
     * zero or exceeds the native maximum. Maps to
     * {@link org.btleplug4Java.exception.Btleplug4JavaInvalidWriteLengthException}.
     */
    int ERROR_INVALID_WRITE_LEN = -8;
    /**
     * The error code returned by the native library when initialization fails because the Tokio
     * runtime could not be built. Maps to
     * {@link org.btleplug4Java.exception.Btleplug4JavaTokioRuntimeException}.
     */
    int ERROR_TOKIO_RUNTIME = -9;

    /**
     * AtomicReference for holding an instance of BtleplugNativeLibrary.
     */
    AtomicReference<BtleplugNativeLibrary> INSTANCE = new AtomicReference<>();

    /**
     * Returns the singleton instance of the native library.
     *
     * @return the loaded {@code BtleplugNativeLibrary} instance
     */
    static BtleplugNativeLibrary getInstance() {
        BtleplugNativeLibrary btleplugNativeLibrary = INSTANCE.get();
        if (btleplugNativeLibrary == null) {
            btleplugNativeLibrary = Native.load("btleplug_4_java", BtleplugNativeLibrary.class);
            INSTANCE.set(btleplugNativeLibrary);
        }
        return btleplugNativeLibrary;
    }

    /**
     * Injects a mock instance of the native library for unit testing.
     *
     * @param mock the mock instance to use
     */
    static void setMock(BtleplugNativeLibrary mock) {
        INSTANCE.set(mock);
    }

    /**
     * Initializes the Bluetooth runtime (Tokio) and registers all native callbacks.
     *
     * @param blueToothCallbacks a {@link BlueToothCallbacks} JNA structure containing callback function pointers
     * @return {@link #SUCCESS} on success, or one of {@link #ERROR_SHUTDOWN},
     *         {@link #ERROR_ALREADY_INITIALIZED}, {@link #ERROR_NULL_POINTER}, or
     *         {@link #ERROR_TOKIO_RUNTIME} on failure
     */
    int blue_tooth_initialize(BlueToothCallbacks blueToothCallbacks);

    /**
     * Starts scanning for Bluetooth Low Energy devices.
     *
     * @return {@link #SUCCESS} on success, or one of {@link #ERROR_SHUTDOWN} or
     *         {@link #ERROR_NOT_INITIALIZED} on failure
     */
    int blue_tooth_start_scan();

    /**
     * Stops an active Bluetooth device scan.
     *
     * @return {@link #SUCCESS} on success, or one of {@link #ERROR_SHUTDOWN} or
     *         {@link #ERROR_NOT_INITIALIZED} on failure
     */
    int blue_tooth_stop_scan();

    /**
     * Connects to the specified Bluetooth device.
     *
     * @param id the device identifier
     * @return {@link #SUCCESS} on success (the connection attempt is started asynchronously), or
     *         one of {@link #ERROR_SHUTDOWN}, {@link #ERROR_NULL_POINTER},
     *         {@link #ERROR_INVALID_UTF8_ID}, or {@link #ERROR_NOT_INITIALIZED} on failure
     */
    int blue_tooth_connect(String id);

    /**
     * Disconnects from the specified Bluetooth device.
     *
     * @param id the device identifier
     * @return {@link #SUCCESS} on success (the disconnection attempt is started asynchronously), or
     *         one of {@link #ERROR_SHUTDOWN}, {@link #ERROR_NULL_POINTER},
     *         {@link #ERROR_INVALID_UTF8_ID}, or {@link #ERROR_NOT_INITIALIZED} on failure
     */
    int blue_tooth_disconnect(String id);

    /**
     * Discovers the GATT services and characteristics of the specified device.
     *
     * @param id the device identifier
     * @return {@link #SUCCESS} on success (discovery is started asynchronously), or one of
     *         {@link #ERROR_SHUTDOWN}, {@link #ERROR_NULL_POINTER},
     *         {@link #ERROR_INVALID_UTF8_ID}, or {@link #ERROR_NOT_INITIALIZED} on failure
     */
    int blue_tooth_discover_characteristics(String id);

    /**
     * Reads the value of the specified characteristic from the given device.
     *
     * @param id                 the device identifier
     * @param characteristics_uuid the characteristic UUID
     * @return {@link #SUCCESS} on success (the read is started asynchronously), or one of
     *         {@link #ERROR_SHUTDOWN}, {@link #ERROR_NULL_POINTER},
     *         {@link #ERROR_INVALID_UTF8_ID}, {@link #ERROR_INVALID_UTF8_UUID},
     *         {@link #ERROR_INVALID_UUID_FORMAT}, or {@link #ERROR_NOT_INITIALIZED} on failure
     */
    int blue_tooth_read_characteristic(String id, String characteristics_uuid);

    /**
     * Writes data to the specified characteristic on the given device.
     *
     * @param id                 the device identifier
     * @param characteristics_uuid the characteristic UUID
     * @param data               the byte array to write
     * @param len                the number of bytes to write
     * @return {@link #SUCCESS} on success (the write is started asynchronously), or one of
     *         {@link #ERROR_SHUTDOWN}, {@link #ERROR_NULL_POINTER},
     *         {@link #ERROR_INVALID_UTF8_ID}, {@link #ERROR_INVALID_UTF8_UUID},
     *         {@link #ERROR_INVALID_UUID_FORMAT}, {@link #ERROR_INVALID_WRITE_LEN}, or
     *         {@link #ERROR_NOT_INITIALIZED} on failure
     */
    int blue_tooth_write_characteristic(String id, String characteristics_uuid, byte[] data, int len);

    /**
     * Subscribes to notifications / indications for the specified characteristic.
     *
     * @param id                 the device identifier
     * @param characteristics_uuid the characteristic UUID
     * @return {@link #SUCCESS} on success (the subscription is started asynchronously), or one of
     *         {@link #ERROR_SHUTDOWN}, {@link #ERROR_NULL_POINTER},
     *         {@link #ERROR_INVALID_UTF8_ID}, {@link #ERROR_INVALID_UTF8_UUID},
     *         {@link #ERROR_INVALID_UUID_FORMAT}, or {@link #ERROR_NOT_INITIALIZED} on failure
     */
    int blue_tooth_subscribe(String id, String characteristics_uuid);

    /**
     * Unsubscribes from notifications / indications for the specified characteristic.
     *
     * @param id                 the device identifier
     * @param characteristics_uuid the characteristic UUID
     * @return {@link #SUCCESS} on success (the unsubscription is started asynchronously), or one of
     *         {@link #ERROR_SHUTDOWN}, {@link #ERROR_NULL_POINTER},
     *         {@link #ERROR_INVALID_UTF8_ID}, {@link #ERROR_INVALID_UTF8_UUID},
     *         {@link #ERROR_INVALID_UUID_FORMAT}, or {@link #ERROR_NOT_INITIALIZED} on failure
     */
    int blue_tooth_unsubscribe(String id, String characteristics_uuid);

    /**
     * Shuts down the native Bluetooth runtime (Tokio), cancelling all pending
     * operations and notification listeners. Terminal: the native side cannot be
     * re-initialized afterward. Repeated calls after shutdown return {@link #SUCCESS}.
     *
     * @return {@link #SUCCESS} on success, or {@link #ERROR_NOT_INITIALIZED} if the native side
     *         was never initialized
     */
    int blue_tooth_shutdown();

}
