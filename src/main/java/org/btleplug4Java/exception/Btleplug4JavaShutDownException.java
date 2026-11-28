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
 * Exception thrown when a native operation fails with {@code ERROR_SHUTDOWN} because the native
 * side is shutting down or has already shut down.
 */
public class Btleplug4JavaShutDownException extends Exception {

    /**
     * The default error message for Btleplug4JavaShutDownException.
     */
    public static final String BTLEPLUG4JAVA_SHUTDOWN_EXCEPTION_MESSAGE = "Error: The native Bluetooth system is shut down or shutting down.";

    /**
     * Builds a new Btleplug4JavaShutDownException.
     *
     * @return a new Btleplug4JavaShutDownException
     */
    public static Btleplug4JavaShutDownException buildBtleplug4JavaShutDownException(){
        return new Btleplug4JavaShutDownException();
    }

    /**
     * Constructs a new Btleplug4JavaShutDownException with the default error message.
     */
    public Btleplug4JavaShutDownException() {
        super(BTLEPLUG4JAVA_SHUTDOWN_EXCEPTION_MESSAGE);
    }
}
