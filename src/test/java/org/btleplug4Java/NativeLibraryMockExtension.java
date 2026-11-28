package org.btleplug4Java;

import org.junit.jupiter.api.extension.AfterEachCallback;
import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;

/**
 * Restores the global {@link BtleplugNativeLibrary} instance after each test.
 * <p>
 * Tests inject a mock into the static {@code INSTANCE} holder. Without restoring
 * the previous value, the mock leaks into later tests and can make the suite
 * order-dependent. This extension captures the previous instance before the
 * test and puts it back after the test's {@code @AfterEach} methods have run.
 * </p>
 */
public class NativeLibraryMockExtension implements BeforeEachCallback, AfterEachCallback {

    private static final ExtensionContext.Namespace NAMESPACE =
            ExtensionContext.Namespace.create(NativeLibraryMockExtension.class);
    private static final String PREVIOUS_INSTANCE = "previousInstance";

    @Override
    public void beforeEach(ExtensionContext context) {
        context.getStore(NAMESPACE).put(PREVIOUS_INSTANCE,
                new PreviousInstance(BtleplugNativeLibrary.INSTANCE.get()));
    }

    @Override
    public void afterEach(ExtensionContext context) {
        PreviousInstance previous = context.getStore(NAMESPACE)
                .remove(PREVIOUS_INSTANCE, PreviousInstance.class);
        BtleplugNativeLibrary.setMock(previous == null ? null : previous.instance());
    }

    private record PreviousInstance(BtleplugNativeLibrary instance) {
    }
}
