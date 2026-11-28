package org.btleplug4Java.events;

import org.btleplug4Java.BluetoothDevice;

/**
 * Event requesting a disconnection from a specific Bluetooth device.
 */
public class BluetoothEventDisconnectFromDevice implements BluetoothEvent{

  /**
   * Factory method to create a disconnect-from-device event.
   *
   * @param bluetoothDevice the Bluetooth device to disconnect from
   * @return a new {@code BluetoothEventDisconnectFromDevice}
   */
  public static BluetoothEventDisconnectFromDevice buildBluetoothEventDisconnectFromDevice(BluetoothDevice bluetoothDevice){
    return new BluetoothEventDisconnectFromDevice(bluetoothDevice);
  }

  /**
   * The Bluetooth device to disconnect from.
   */
  private final BluetoothDevice bluetoothDevice;

  private BluetoothEventDisconnectFromDevice(BluetoothDevice bluetoothDevice){
    this.bluetoothDevice = bluetoothDevice;
  }

  /**
   * Returns the Bluetooth device to disconnect from.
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
