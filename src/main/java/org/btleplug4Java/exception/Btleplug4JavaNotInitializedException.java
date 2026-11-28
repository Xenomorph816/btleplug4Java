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

package org.btleplug4Java.exception;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Exception thrown when a native operation fails with {@code ERROR_NOT_INITIALIZED} because the
 * native Bluetooth state was not initialized.
 */
public class Btleplug4JavaNotInitializedException extends Exception {

    /**
     * The default error message for Btleplug4JavaNotInitializedException.
     */
    private static final String BTLEPLUG4JAVA_NOT_INITIALIZED_MESSAGE = "Error: BluetoothState was not initialized.";

    /**
     * Builds a new Btleplug4JavaNotInitializedException.
     *
     * @return a new Btleplug4JavaNotInitializedException
     */
    public static Btleplug4JavaNotInitializedException buildBtleplug4JavaNotInitializedException(){
        return new Btleplug4JavaNotInitializedException();
    }

    /**
     * Constructs a new Btleplug4JavaNotInitializedException with the default error message.
     */
    public Btleplug4JavaNotInitializedException() {
        super(BTLEPLUG4JAVA_NOT_INITIALIZED_MESSAGE);
    }
}
