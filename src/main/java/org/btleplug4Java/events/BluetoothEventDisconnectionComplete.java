package org.btleplug4Java.events;

/**
 * Event fired when a disconnection from a Bluetooth device has completed.
 */
public class BluetoothEventDisconnectionComplete implements BluetoothEvent{

  /**
   * Factory method to create a disconnection complete event.
   *
   * @param deviceId the ID of the device that was disconnected
   * @return a new {@code BluetoothEventDisconnectionComplete}
   */
  public static BluetoothEventDisconnectionComplete buildBluetoothEventDisconnectionComplete(String deviceId){
    return new BluetoothEventDisconnectionComplete(deviceId);
  }

  /**
   * The ID of the disconnected device.
   */
  private final String deviceId;

  private BluetoothEventDisconnectionComplete(String deviceId){
    this.deviceId = deviceId;
  }


  /**
   * {@inheritDoc}
   */
  @Override
  public String getDeviceId() {
    return deviceId;
  }
}
