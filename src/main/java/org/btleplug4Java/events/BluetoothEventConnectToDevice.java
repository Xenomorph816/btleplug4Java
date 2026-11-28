package org.btleplug4Java.events;

/**
 * Event requesting a connection to a specific Bluetooth device.
 */
public class BluetoothEventConnectToDevice implements BluetoothEvent{

  /**
   * Factory method to create a connect-to-device event.
   *
   * @param deviceId the ID of the device to connect to
   * @return a new {@code BluetoothEventConnectToDevice}
   */
  public static BluetoothEventConnectToDevice buildBluetoothEventConnectToDevice(String deviceId){
    return new BluetoothEventConnectToDevice(deviceId);
  }

  /**
   * The ID of the device to connect to.
   */
  private final String deviceId;

  private BluetoothEventConnectToDevice(String deviceId){
    this.deviceId = deviceId;
  }

  /**
   * Returns the ID of the device to connect to.
   *
   * @return the device ID
   */
  @Override
  public String getDeviceId() {
    return deviceId;
  }
}
