package org.btleplug4Java;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests the validation performed by
 * {@link BluetoothCharacteristic#buildBluetoothCharacteristic(JsonObject)} for
 * malformed or incomplete native discovery JSON.
 */
class BluetoothCharacteristicValidationTest {

    private static final String SERVICE_UUID = "service-1";
    private static final String CHAR_UUID = "char-1";

    private static JsonObject validJson() {
        JsonObject jsonObject = new JsonObject();
        jsonObject.addProperty(BluetoothCharacteristic.SERVICE_UUID_JSON_KEY, SERVICE_UUID);
        jsonObject.addProperty(BluetoothCharacteristic.CHARACTERISTICS_UUID_JSON_KEY, CHAR_UUID);
        JsonObject properties = new JsonObject();
        properties.addProperty(BluetoothCharacteristic.PROPERTIES_BROADCAST_JSON_KEY, false);
        properties.addProperty(BluetoothCharacteristic.PROPERTIES_READ_JSON_KEY, true);
        properties.addProperty(BluetoothCharacteristic.PROPERTIES_WRITE_WITHOUT_RESPONSE_JSON_KEY, false);
        properties.addProperty(BluetoothCharacteristic.PROPERTIES_WRITE_JSON_KEY, true);
        properties.addProperty(BluetoothCharacteristic.PROPERTIES_NOTIFY_JSON_KEY, true);
        properties.addProperty(BluetoothCharacteristic.PROPERTIES_INDICATE_JSON_KEY, false);
        jsonObject.add(BluetoothCharacteristic.CHARACTERISTICS_PROPERTIES_JSON_KEY, properties);
        return jsonObject;
    }

    @Test
    void nullJsonIsRejected() {
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> BluetoothCharacteristic.buildBluetoothCharacteristic(null));

        assertTrue(exception.getMessage().contains("must not be null"));
    }

    @Test
    void missingServiceUuidIsRejected() {
        JsonObject jsonObject = validJson();
        jsonObject.remove(BluetoothCharacteristic.SERVICE_UUID_JSON_KEY);

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> BluetoothCharacteristic.buildBluetoothCharacteristic(jsonObject));

        assertTrue(exception.getMessage().contains(BluetoothCharacteristic.SERVICE_UUID_JSON_KEY));
    }

    @Test
    void missingCharacteristicUuidIsRejected() {
        JsonObject jsonObject = validJson();
        jsonObject.remove(BluetoothCharacteristic.CHARACTERISTICS_UUID_JSON_KEY);

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> BluetoothCharacteristic.buildBluetoothCharacteristic(jsonObject));

        assertTrue(exception.getMessage().contains(BluetoothCharacteristic.CHARACTERISTICS_UUID_JSON_KEY));
    }

    @Test
    void nonStringUuidIsRejected() {
        JsonObject jsonObject = validJson();
        jsonObject.addProperty(BluetoothCharacteristic.SERVICE_UUID_JSON_KEY, 42);

        assertThrows(IllegalArgumentException.class,
                () -> BluetoothCharacteristic.buildBluetoothCharacteristic(jsonObject));
    }

    @Test
    void missingPropertiesObjectIsRejected() {
        JsonObject jsonObject = validJson();
        jsonObject.remove(BluetoothCharacteristic.CHARACTERISTICS_PROPERTIES_JSON_KEY);

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> BluetoothCharacteristic.buildBluetoothCharacteristic(jsonObject));

        assertTrue(exception.getMessage().contains(BluetoothCharacteristic.CHARACTERISTICS_PROPERTIES_JSON_KEY));
    }

    @Test
    void nonObjectPropertiesIsRejected() {
        JsonObject jsonObject = validJson();
        jsonObject.addProperty(BluetoothCharacteristic.CHARACTERISTICS_PROPERTIES_JSON_KEY, "not-an-object");

        assertThrows(IllegalArgumentException.class,
                () -> BluetoothCharacteristic.buildBluetoothCharacteristic(jsonObject));
    }

    @Test
    void missingPropertyFlagIsRejected() {
        JsonObject jsonObject = validJson();
        jsonObject.getAsJsonObject(BluetoothCharacteristic.CHARACTERISTICS_PROPERTIES_JSON_KEY)
                .remove(BluetoothCharacteristic.PROPERTIES_READ_JSON_KEY);

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> BluetoothCharacteristic.buildBluetoothCharacteristic(jsonObject));

        assertTrue(exception.getMessage().contains(BluetoothCharacteristic.PROPERTIES_READ_JSON_KEY));
    }

    @Test
    void nonBooleanPropertyFlagIsRejected() {
        JsonObject jsonObject = validJson();
        jsonObject.getAsJsonObject(BluetoothCharacteristic.CHARACTERISTICS_PROPERTIES_JSON_KEY)
                .addProperty(BluetoothCharacteristic.PROPERTIES_READ_JSON_KEY, "yes");

        assertThrows(IllegalArgumentException.class,
                () -> BluetoothCharacteristic.buildBluetoothCharacteristic(jsonObject));
    }

    @Test
    void equalsNullReturnsFalse() {
        BluetoothCharacteristic characteristic =
                BluetoothCharacteristic.buildBluetoothCharacteristic(validJson());

        assertFalse(characteristic.equals(null));
    }
}
