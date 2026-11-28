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
 * Exception thrown when a native operation fails with {@code ERROR_INVALID_UTF8_UUID} because a
 * characteristic UUID contains an invalid UTF-8 sequence.
 */
public class Btleplug4JavaInvalidUTF8UUIDException extends Exception {

    /**
     * The prefix for the invalid UTF-8 UUID exception message.
     */
    public static final String BTLEPLUG4JAVA_INVALID_UTF8_UUID_MESSAGE = "Error: Invalid UTF-8 sequence in characteristic UUID. ";

    /**
     * Builds a new Btleplug4JavaInvalidUTF8UUIDException with the specified UUID.
     *
     * @param uuid the UUID
     * @return a new Btleplug4JavaInvalidUTF8UUIDException
     */
    public static Btleplug4JavaInvalidUTF8UUIDException buildBtleplug4JavaInvalidUTF8UUIDException(String uuid){
        String message = BTLEPLUG4JAVA_INVALID_UTF8_UUID_MESSAGE + uuid;
        return new Btleplug4JavaInvalidUTF8UUIDException(message);
    }

    /**
     * Constructs a new Btleplug4JavaInvalidUTF8UUIDException with the specified message.
     *
     * @param message the message to include in the exception
     */
    public Btleplug4JavaInvalidUTF8UUIDException(String message) {
        super(message);
    }
}
