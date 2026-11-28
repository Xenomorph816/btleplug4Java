package org.btleplug4Java.events;

import org.btleplug4Java.BluetoothDevice;

/**
 * Event fired when a connection to a Bluetooth device has completed.
 */
public class BluetoothEventConnectionComplete implements BluetoothEvent{

  /**
   * Factory method to create a connection complete event.
   *
   * @param bluetoothDevice the Bluetooth device that was connected
   * @return a new {@code BluetoothEventConnectionComplete}
   */
  public static BluetoothEventConnectionComplete buildBluetoothEventConnectionComplete(BluetoothDevice bluetoothDevice){
    return new BluetoothEventConnectionComplete(bluetoothDevice);
  }

  /**
   * The connected Bluetooth device.
   */
  private final BluetoothDevice bluetoothDevice;

  private BluetoothEventConnectionComplete(BluetoothDevice bluetoothDevice){
    this.bluetoothDevice = bluetoothDevice;
  }

  /**
   * Returns the connected Bluetooth device.
   *
   * @return the Bluetooth device
   */
  public BluetoothDevice getBluetoothDevice(){
    return bluetoothDevice;
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public String getDeviceId() {
    BluetoothDevice bluetoothDevice = getBluetoothDevice();
    return bluetoothDevice.getDeviceID();
  }
}
