package org.btleplug4Java;

import org.btleplug4Java.exception.Btleplug4JavaTokioRuntimeException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mockito;

import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(NativeLibraryMockExtension.class)
@Timeout(value = 10, unit = TimeUnit.SECONDS)
class BluetoothManagerInitializationTest {

    private BtleplugNativeLibrary mockNativeLibrary;

    @BeforeEach
    void setUp() {
        // Create a mock of the native library interface
        mockNativeLibrary = Mockito.mock(BtleplugNativeLibrary.class);

        // Inject it so that getInstance() returns the mock instead of trying to use JNA to load the real DLL
        BtleplugNativeLibrary.setMock(mockNativeLibrary);
    }

    @Test
    void testInitializeSuccess() throws Exception {
        // Configure the mock to return SUCCESS (0) when blue_tooth_initialize is called
        when(mockNativeLibrary.blue_tooth_initialize(any(BlueToothCallbacks.class)))
                .thenReturn(BtleplugNativeLibrary.SUCCESS);

        try (BluetoothManager manager = new BluetoothManager()) {
            assertDoesNotThrow(manager::initialize);
        }

        // Verify that the mock was actually called
        verify(mockNativeLibrary, times(1)).blue_tooth_initialize(any(BlueToothCallbacks.class));
    }

    @Test
    void testInitializeFailure() {
        // Configure the mock to return an error code when blue_tooth_initialize is called
        when(mockNativeLibrary.blue_tooth_initialize(any(BlueToothCallbacks.class)))
                .thenReturn(BtleplugNativeLibrary.ERROR_TOKIO_RUNTIME);

        try (BluetoothManager manager = new BluetoothManager()) {
            assertThrows(Btleplug4JavaTokioRuntimeException.class, manager::initialize);
        } catch (Exception e) {
            Logger.getGlobal().log(Level.WARNING, e.getMessage());
        }

        verify(mockNativeLibrary, times(1)).blue_tooth_initialize(any(BlueToothCallbacks.class));
    }
}
