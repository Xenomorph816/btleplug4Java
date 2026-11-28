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

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.Objects;

/**
 * Represents a GATT characteristic discovered on a Bluetooth device.
 * <p>
 * Each characteristic is identified by its UUID and belongs to a GATT service.
 * The characteristic's supported properties (broadcast, read, write, notify, indicate, etc.)
 * are parsed from the JSON returned by the native discovery callback.
 * </p>
 * <p>
 * Instances are created via {@link #buildBluetoothCharacteristic(JsonObject)} and are
 * immutable after construction.
 * </p>
 */
public class BluetoothCharacteristic implements Comparable<BluetoothCharacteristic> {

    /** JSON key for the characteristic UUID. */
    public final static String CHARACTERISTICS_UUID_JSON_KEY = "uuid";
    /** JSON key for the service UUID. */
    public final static String SERVICE_UUID_JSON_KEY = "service_uuid";
    /** JSON key for the properties object. */
    public final static String CHARACTERISTICS_PROPERTIES_JSON_KEY = "properties";
    /** JSON key for the broadcast property flag. */
    public final static String PROPERTIES_BROADCAST_JSON_KEY = "broadcast";
    /** JSON key for the read property flag. */
    public final static String PROPERTIES_READ_JSON_KEY = "read";
    /** JSON key for the write-without-response property flag. */
    public final static String PROPERTIES_WRITE_WITHOUT_RESPONSE_JSON_KEY = "write_without_response";
    /** JSON key for the write property flag. */
    public final static String PROPERTIES_WRITE_JSON_KEY = "write";
    /** JSON key for the notify property flag. */
    public final static String PROPERTIES_NOTIFY_JSON_KEY = "notify";
    /** JSON key for the indicate property flag. */
    public final static String PROPERTIES_INDICATE_JSON_KEY = "indicate";

    /**
     * Factory method that builds a {@code BluetoothCharacteristic} from a {@link JsonObject}.
     *
     * @param jsonObject the JSON object containing UUID, service UUID, and properties
     * @return a new {@code BluetoothCharacteristic}
     */
    public static BluetoothCharacteristic buildBluetoothCharacteristic(JsonObject jsonObject) {
        if (jsonObject == null) {
            throw new IllegalArgumentException("Characteristic JSON must not be null.");
        }
        String serviceUuid = requireString(jsonObject, SERVICE_UUID_JSON_KEY);
        String characteristicsUUID = requireString(jsonObject, CHARACTERISTICS_UUID_JSON_KEY);
        JsonElement propertiesElement = jsonObject.get(CHARACTERISTICS_PROPERTIES_JSON_KEY);
        if (propertiesElement == null || !propertiesElement.isJsonObject()) {
            throw new IllegalArgumentException(
                    "Missing or invalid '" + CHARACTERISTICS_PROPERTIES_JSON_KEY + "' object.");
        }
        JsonObject properties = propertiesElement.getAsJsonObject();
        boolean broadcast = requireBoolean(properties, PROPERTIES_BROADCAST_JSON_KEY);
        boolean read = requireBoolean(properties, PROPERTIES_READ_JSON_KEY);
        boolean writeWithoutResponse = requireBoolean(properties, PROPERTIES_WRITE_WITHOUT_RESPONSE_JSON_KEY);
        boolean write = requireBoolean(properties, PROPERTIES_WRITE_JSON_KEY);
        boolean notify = requireBoolean(properties, PROPERTIES_NOTIFY_JSON_KEY);
        boolean indicate = requireBoolean(properties, PROPERTIES_INDICATE_JSON_KEY);
        return new BluetoothCharacteristic(serviceUuid,characteristicsUUID,broadcast,read,writeWithoutResponse,write,notify,indicate);
    }

    /**
     * Reads a required string property from a JSON object.
     *
     * @param jsonObject the JSON object to read from
     * @param key        the property name
     * @return the string value
     * @throws IllegalArgumentException if the property is missing or is not a string
     */
    private static String requireString(JsonObject jsonObject, String key) {
        JsonElement element = jsonObject.get(key);
        if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) {
            throw new IllegalArgumentException("Missing or invalid string property '" + key + "'.");
        }
        return element.getAsString();
    }

    /**
     * Reads a required boolean property from a JSON object.
     *
     * @param jsonObject the JSON object to read from
     * @param key        the property name
     * @return the boolean value
     * @throws IllegalArgumentException if the property is missing or is not a boolean
     */
    private static boolean requireBoolean(JsonObject jsonObject, String key) {
        JsonElement element = jsonObject.get(key);
        if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isBoolean()) {
            throw new IllegalArgumentException("Missing or invalid boolean property '" + key + "'.");
        }
        return element.getAsBoolean();
    }

    /** The UUID of the parent GATT service. */
    public final String serviceUUID;
    /** The UUID of this characteristic. */
    public final String characteristicUUID;
    /** Whether this characteristic supports the broadcast property. */
    public final boolean supportsBroadcast;
    /** Whether this characteristic supports the read property. */
    public final boolean supportsRead;
    /** Whether this characteristic supports write without response. */
    public final boolean supportsWriteWithoutResponse;
    /** Whether this characteristic supports the write property. */
    public final boolean supportsWrite;
    /** Whether this characteristic supports the notify property. */
    public final boolean supportsNotify;
    /** Whether this characteristic supports the indicate property. */
    public final boolean supportsIndicate;

    /**
     * Constructs an immutable characteristic with the given properties.
     *
     * @param serviceUUID                  the parent GATT service UUID
     * @param characteristicUUID           this characteristic's UUID
     * @param supportsBroadcast            broadcast property flag
     * @param supportsRead                 read property flag
     * @param supportsWriteWithoutResponse write-without-response property flag
     * @param supportsWrite                write property flag
     * @param supportsNotify               notify property flag
     * @param supportsIndicate             indicate property flag
     */
    private BluetoothCharacteristic(String serviceUUID,
                                    String characteristicUUID,
                                    boolean supportsBroadcast,
                                    boolean supportsRead,
                                    boolean supportsWriteWithoutResponse,
                                    boolean supportsWrite,
                                    boolean supportsNotify,
                                    boolean supportsIndicate
                                    ) {
        this.serviceUUID = serviceUUID;
        this.characteristicUUID = characteristicUUID;
        this.supportsBroadcast = supportsBroadcast;
        this.supportsRead = supportsRead;
        this.supportsWriteWithoutResponse = supportsWriteWithoutResponse;
        this.supportsWrite = supportsWrite;
        this.supportsNotify = supportsNotify;
        this.supportsIndicate = supportsIndicate;
    }

    /**
     * Returns the UUID of the parent GATT service.
     *
     * @return the service UUID
     */
    public String getServiceUUID() {
        return serviceUUID;
    }

    /**
     * Returns the UUID of this characteristic.
     *
     * @return the characteristic UUID
     */
    public String getCharacteristicUUID() {
        return characteristicUUID;
    }

    /**
     * Returns whether this characteristic supports the broadcast property.
     *
     * @return {@code true} if broadcast is supported
     */
    public boolean supportsBroadcast() {
        return supportsBroadcast;
    }

    /**
     * Returns whether this characteristic supports the read property.
     *
     * @return {@code true} if read is supported
     */
    public boolean supportsRead() {
        return supportsRead;
    }

    /**
     * Returns whether this characteristic supports write without response.
     *
     * @return {@code true} if write-without-response is supported
     */
    public boolean supportsWriteWithoutResponse() {
        return supportsWriteWithoutResponse;
    }

    /**
     * Returns whether this characteristic supports the write property.
     *
     * @return {@code true} if write is supported
     */
    public boolean supportsWrite() {
        return supportsWrite;
    }

    /**
     * Returns whether this characteristic supports the notify property.
     *
     * @return {@code true} if notify is supported
     */
    public boolean supportsNotify() {
        return supportsNotify;
    }

    /**
     * Returns whether this characteristic supports the indicate property.
     *
     * @return {@code true} if indicate is supported
     */
    public boolean supportsIndicate() {
        return supportsIndicate;
    }

    @Override
    public int hashCode() {
        String serviceUUID = getServiceUUID();
        String characteristicUUID = getCharacteristicUUID();
        return Objects.hash(serviceUUID, characteristicUUID);
    }

    @Override
    public int compareTo(BluetoothCharacteristic testBluetoothCharacteristic) {
        int compareResult = 1;
        if(testBluetoothCharacteristic != null) {
            String referenceServiceUUID = getServiceUUID();
            String testServiceUUID = testBluetoothCharacteristic.getServiceUUID();
            compareResult = referenceServiceUUID.compareTo(testServiceUUID);
            if(compareResult == 0) {
                String referenceCharacteristicUUID = getCharacteristicUUID();
                String testCharacteristicUUID = testBluetoothCharacteristic.getCharacteristicUUID();
                compareResult = referenceCharacteristicUUID.compareTo(testCharacteristicUUID);
            }
        }
        return compareResult;
    }

    @Override
    public boolean equals(Object object) {
        boolean isEqual = false;
        if(object instanceof BluetoothCharacteristic bluetoothCharacteristic) {
          int compareResult = compareTo(bluetoothCharacteristic);
          isEqual = compareResult == 0;
        }
        return isEqual;
    }
}
