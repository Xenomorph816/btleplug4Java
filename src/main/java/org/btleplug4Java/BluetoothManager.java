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

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.reflect.TypeToken;
import com.sun.jna.Pointer;
import org.btleplug4Java.events.*;
import org.btleplug4Java.exception.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Type;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Central manager for Bluetooth Low Energy operations.
 * <p>
 * Provides methods to initialize the native Bluetooth runtime, start/stop device scanning, and
 * manage discovered devices. Native callbacks either dispatch directly (device discovery,
 * GATT discovery, and write/subscribe/unsubscribe completion) or enqueue events onto a
 * queue-based event processor running on a dedicated executor thread (connections, disconnections,
 * read/notification data, and errors).
 * </p>
 */
public class BluetoothManager implements AutoCloseable, Flow.Publisher<BluetoothEvent>{

    /** Logger for this class. */
    private static final Logger LOGGER = LoggerFactory.getLogger(BluetoothManager.class.getName());

    /**
     * Factory method to create and initialize a {@link BluetoothManager}.
     *
     * @return a new initialized BluetoothManager instance
     */
    public static BluetoothManager buildBluetoothManager(){
        Logger logger = BluetoothManager.getLogger();
        BluetoothManager newBluetoothManager = new BluetoothManager();
        try{
            newBluetoothManager.initialize();
        } catch (Exception exception) {
            logger.error("Failed to initialize BluetoothManager", exception);
        }
        return newBluetoothManager;
    }

    /** Queue of Bluetooth events awaiting processing on the dedicated executor thread. */
    private final BlockingQueue<BluetoothEvent> bluetoothEventQueue = new LinkedBlockingQueue<>();
    /** List of registered BluetoothDeviceListeners. */
    private final CopyOnWriteArrayList<BluetoothDeviceListener> bluetoothDeviceListeners = new CopyOnWriteArrayList<>();
    /** Map of service UUIDs to their registered listeners. */
    private final ConcurrentSkipListMap<String,BluetoothServiceListener> serviceUUIDToBluetoothServiceListenerMap = new ConcurrentSkipListMap<>();
    /** Map of detected device IDs to their {@link BluetoothDevice} representations. */
    private final ConcurrentSkipListMap<String,BluetoothDevice> detectedBluetoothDevices = new ConcurrentSkipListMap<>();
    /** SubmissionPublisher for BluetoothEvent from Bluetooth Manager*/
    private final SubmissionPublisher<BluetoothEvent> submissionPublisher = new SubmissionPublisher<>();
    /** Shared Gson instance used for JSON deserialization of characteristic data. */
    private final Gson gson = new Gson();

    /** The single-thread executor that runs the Bluetooth event processor. */
    private final ExecutorService executorService = Executors.newSingleThreadExecutor();
    /** The single-thread executor used to asynchronously complete futures for {@link BluetoothDeviceFoundEvent} and {@link BluetoothDeviceDiscoveryCompleteEvent}. */
    private final ExecutorService executorServiceForNewDevices = Executors.newSingleThreadExecutor();
    /** Holds the constructed callback structure passed to the native library. */
    private final BlueToothCallbacks blueToothCallbacks;


    /** Future that completes when a Bluetooth device is found. */
    private CompletableFuture<BluetoothDeviceFoundEvent> completableFutureOnDeviceFound;
    /** Future that completes when the discovery process for a device is complete. */
    private CompletableFuture<BluetoothDeviceDiscoveryCompleteEvent> completableFutureOnDiscoveryCompleteEvent;
    /** Future that completes when the connection process for a device is complete. */
    private CompletableFuture<BluetoothEventConnectionComplete> completableFutureOnDeviceConnectionCompleteEvent;
    /** Future that completes when the disconnection process for a device is complete. */
    private CompletableFuture<BluetoothEventDisconnectionComplete> completableFutureOnDeviceDisconnectionCompleteEvent;

    /**
     * Constructs a new BluetoothManager and initializes its callback structure.
     */
    public BluetoothManager(){
        BtleplugCallbacks.DeviceFoundCallBack deviceFoundCallBack = getDeviceFoundCallBack();
        BtleplugCallbacks.ConnectionCallBack connectionCallBack = getConnectionCallBack();
        BtleplugCallbacks.DiscoveryCallBack  discoveryCallBack = getDiscoveryCallBack();
        BtleplugCallbacks.DataReceivedCallBack dataReceivedCallBack = getDataReceivedCallBack();
        BtleplugCallbacks.DataWrittenToDeviceCallback dataWrittenToDeviceCallBack = getDataWrittenToDeviceCallBack();
        BtleplugCallbacks.DataReadCallBack dataReadCallBack = getDataReadCallBack();
        BtleplugCallbacks.SubscribeCompleteCallBack subscribeCompleteCallBack = getSubscribeCompleteCallBack();
        BtleplugCallbacks.UnsubscribeCompleteCallBack unsubscribeCompleteCallBack = getUnsubscribeCompleteCallBack();
        BtleplugCallbacks.ErrorCallBack errorCallBack = getErrorCallBack();
        blueToothCallbacks = new BlueToothCallbacks(deviceFoundCallBack,
                connectionCallBack,
                discoveryCallBack,
                dataWrittenToDeviceCallBack,
                dataReadCallBack,
                dataReceivedCallBack,
                subscribeCompleteCallBack,
                unsubscribeCompleteCallBack,
                errorCallBack);
    }

    /**
     * Initializes the native Bluetooth runtime and starts the event processing loop.
     *
     * @throws Btleplug4JavaShutDownException        if the native call returns ERROR_SHUTDOWN
     * @throws Btleplug4JavaAlreadyInitializedException if the native call returns ERROR_ALREADY_INITIALIZED
     * @throws Btleplug4JavaNullPointerException     if the native call returns ERROR_NULL_POINTER
     * @throws Btleplug4JavaTokioRuntimeException    if the native call returns ERROR_TOKIO_RUNTIME
     * @throws Exception                             for any other initialization failure
     */
    public void initialize() throws Exception {
        BlueToothCallbacks blueToothCallbacks = getBlueToothCallbacks();
        ExecutorService executorService = getExecutorService();
        BtleplugNativeLibrary btleplugNativeLibrary = BtleplugNativeLibrary.getInstance();
        int result = btleplugNativeLibrary.blue_tooth_initialize(blueToothCallbacks);
        if(result < BtleplugNativeLibrary.SUCCESS){
            Exception exception;
            switch(result){
                case BtleplugNativeLibrary.ERROR_SHUTDOWN -> exception = Btleplug4JavaShutDownException.buildBtleplug4JavaShutDownException();
                case BtleplugNativeLibrary.ERROR_ALREADY_INITIALIZED -> exception = Btleplug4JavaAlreadyInitializedException.buildBtleplug4JavaAlreadyInitializedException();
                case BtleplugNativeLibrary.ERROR_NULL_POINTER -> exception = Btleplug4JavaNullPointerException.buildBtleplug4JavaNullPointerException("blue_tooth_initialize");
                case BtleplugNativeLibrary.ERROR_TOKIO_RUNTIME -> exception = Btleplug4JavaTokioRuntimeException.buildBtleplug4JavaTokioRuntimeException();
                default -> exception = new RuntimeException();
            }
            throw exception;
        }
        Runnable processBluetoothDataEventRunnable = getProcessBluetoothDataEventRunnable();
        executorService.submit(processBluetoothDataEventRunnable);
    }

    /**
     * Returns a {@link BlueToothCallbacks} that allows the native library to pass information to BluetoothManager via one its internal callbacks
     *
     * @return a BlueToothCallbacks
     */
    private BlueToothCallbacks getBlueToothCallbacks(){
        return blueToothCallbacks;
    }

    /**
     * Returns the executor service used for the Bluetooth event-processing loop.
     *
     * @return the executor service
     */
    private ExecutorService getExecutorService(){
        return executorService;
    }

    /**
     * Returns the executor service used for New Devices.
     *
     * @return the executor service
     */
    private ExecutorService getExecutorServiceForNewDevices(){
        return executorServiceForNewDevices;
    }

    /**
     * Returns the future that will be completed when a device is found.
     *
     * @return the CompletableFuture for device discovery
     */
    private CompletableFuture<BluetoothDeviceFoundEvent> getCompletableFutureOnDeviceFoundEvent(){
        return completableFutureOnDeviceFound;
    }

    /**
     * Sets the future to be completed when a device is found.
     *
     * @param completableFutureOnDeviceFoundEvent the future to set
     */
    public void setCompletableFutureOnDeviceFoundEvent(CompletableFuture<BluetoothDeviceFoundEvent> completableFutureOnDeviceFoundEvent){
        this.completableFutureOnDeviceFound = completableFutureOnDeviceFoundEvent;
    }

    /**
     * Returns the future that will be completed when a device connects.
     *
     * @return the CompletableFuture for device connection
     */
    private CompletableFuture<BluetoothEventConnectionComplete> getCompletableFutureOnDeviceConnectionCompleteEvent(){
        return completableFutureOnDeviceConnectionCompleteEvent;
    }

    /**
     * Sets the future to be completed when a device connects.
     *
     * @param completableFutureOnDeviceConnectionCompleteEvent the future to set
     */
    public void setCompletableFutureOnDeviceConnectionCompleteEvent(CompletableFuture<BluetoothEventConnectionComplete> completableFutureOnDeviceConnectionCompleteEvent){
        this.completableFutureOnDeviceConnectionCompleteEvent = completableFutureOnDeviceConnectionCompleteEvent;
    }

    /**
     * Returns the future that will be completed when discovery is complete.
     *
     * @return the CompletableFuture for discovery completion
     */
    private CompletableFuture<BluetoothDeviceDiscoveryCompleteEvent> getCompletableFutureOnDiscoveryCompleteEvent(){
        return completableFutureOnDiscoveryCompleteEvent;
    }

    /**
     * Sets the future to be completed when device discovery is complete.
     *
     * @param futureOnDiscoveryCompleteEvent the future to set
     */
    public void setCompletableFutureOnDiscoveryCompleteEvent(CompletableFuture<BluetoothDeviceDiscoveryCompleteEvent> futureOnDiscoveryCompleteEvent){
        this.completableFutureOnDiscoveryCompleteEvent = futureOnDiscoveryCompleteEvent;
    }

    /**
     * Returns the future that will be completed when a device disconnects.
     *
     * @return the CompletableFuture for when a device disconnects
     */
    public CompletableFuture<BluetoothEventDisconnectionComplete> getCompletableFutureOnDeviceDisconnectionCompleteEvent(){
        return completableFutureOnDeviceDisconnectionCompleteEvent;
    }

    /**
     * Sets the future to be completed when a device disconnects.
     *
     * @param completableFutureOnDeviceDisconnectionCompleteEvent the future to set
     */
    public void setCompletableFutureOnDeviceDisconnectionCompleteEvent(CompletableFuture<BluetoothEventDisconnectionComplete> completableFutureOnDeviceDisconnectionCompleteEvent){
        this.completableFutureOnDeviceDisconnectionCompleteEvent = completableFutureOnDeviceDisconnectionCompleteEvent;
    }

    /** Callback invoked when the native scanner discovers a Bluetooth device.
     *
     * @return BtleplugCallbacks.DeviceFoundCallBack
     */
    private BtleplugCallbacks.DeviceFoundCallBack getDeviceFoundCallBack(){
        return new BtleplugCallbacks.DeviceFoundCallBack(){
            @Override
            public void invoke(String id, String name, short rssi, Pointer servicesPointer, int servicesCount) {
                Logger logger = BluetoothManager.getLogger();
                Map<String, BluetoothDevice> detectedBluetoothDevices = getDetectedBluetoothDevices();
                boolean deviceIsNotInCache = !detectedBluetoothDevices.containsKey(id);
                boolean isNotEmptyDevice = servicesCount > 0 && servicesPointer != null;
                if(deviceIsNotInCache){
                    Set<String> setOfServices;
                    if(isNotEmptyDevice){
                        setOfServices = buildServiceSetFromPointer(servicesPointer,servicesCount);
                    } else {
                        setOfServices = new ConcurrentSkipListSet<>();
                    }
                    BluetoothDeviceFoundEvent newBluetoothDeviceFoundEvent = BluetoothDeviceFoundEvent.buildBluetoothDeviceFoundEvent(id,name,rssi,setOfServices);
                    processBluetoothDeviceFoundEventForAllServiceListener(newBluetoothDeviceFoundEvent);
                    processNewBluetoothDevice(newBluetoothDeviceFoundEvent);
                    processCompletableFutureBluetoothDeviceFound(newBluetoothDeviceFoundEvent);
                    publishBluetoothEvent(newBluetoothDeviceFoundEvent);
                } else {
                    BluetoothDevice bluetoothDevice = detectedBluetoothDevices.get(id);
                    Set<String> setExistingOfServices = bluetoothDevice.getServiceUUIDSet();
                    Set<String> setOfFoundServices;
                    if(isNotEmptyDevice){
                        setOfFoundServices = buildServiceSetFromPointer(servicesPointer,servicesCount);
                    } else {
                        setOfFoundServices = new ConcurrentSkipListSet<>();
                    }
                    for(String nextServiceUUID :setOfFoundServices){
                        boolean isNotInSetExistingOfServices = !setExistingOfServices.contains(nextServiceUUID);
                        if(isNotInSetExistingOfServices){
                            BluetoothDeviceFoundEvent newBluetoothDeviceFoundEvent = BluetoothDeviceFoundEvent.buildBluetoothDeviceFoundEvent(id,name,rssi,nextServiceUUID);
                            processBluetoothDeviceFoundEventForAllServiceListener(newBluetoothDeviceFoundEvent);
                            bluetoothDevice.addService(nextServiceUUID);
                            publishBluetoothEvent(newBluetoothDeviceFoundEvent);
                            logger.debug("{} Now has service {}", name, nextServiceUUID);
                        }
                    }
                }
            }
        };
    }

    /**
     * Returns the ConnectionCallBack that is invoked when the connection state of a device changes.
     *
     * @return BtleplugCallbacks.ConnectionCallBack
     */
    private BtleplugCallbacks.ConnectionCallBack getConnectionCallBack(){
        return new BtleplugCallbacks.ConnectionCallBack(){
            @Override
            public void invoke(String deviceId, byte connected) {
                Map<String,BluetoothDevice> mapOfDetectedDevices = getDetectedBluetoothDevices();
                boolean hasBeenDetected = mapOfDetectedDevices.containsKey(deviceId);
                if(hasBeenDetected){
                    BluetoothDevice detectedDevice = mapOfDetectedDevices.get(deviceId);
                        boolean isConnected = (connected != 0);
                        if(isConnected){
                            BluetoothEventConnectionComplete bluetoothEventConnectionComplete = BluetoothEventConnectionComplete.buildBluetoothEventConnectionComplete(detectedDevice);
                            addBluetoothEvent(bluetoothEventConnectionComplete);
                        } else {
                            BluetoothEventDisconnectionComplete bluetoothEventDisconnectionComplete = BluetoothEventDisconnectionComplete.buildBluetoothEventDisconnectionComplete(deviceId);
                            addBluetoothEvent(bluetoothEventDisconnectionComplete);
                        }
                } else {
                    Logger logger = BluetoothManager.getLogger();
                    logger.error("Device not found: {}", deviceId);
                }
            }
        };
    }

    /**
     * Returns the DiscoveryCallBack that is invoked when GATT characteristic discovery completes for a device.
     *
     * @return BtleplugCallbacks.DiscoveryCallBack
     */
    private BtleplugCallbacks.DiscoveryCallBack getDiscoveryCallBack(){
        return new BtleplugCallbacks.DiscoveryCallBack(){
            @Override
            public void invoke(String deviceId, String characteristicsJson) {
                Logger logger = BluetoothManager.getLogger();
                Map<String,BluetoothDevice> mapOfDetectedDevices = getDetectedBluetoothDevices();
                boolean hasBeenDetected = mapOfDetectedDevices.containsKey(deviceId);
                if(hasBeenDetected){
                    Set<JsonObject> setOfJsonObjects = buildSetOfJsonObjectObjects(characteristicsJson);
                    BluetoothDevice detectedDevice = mapOfDetectedDevices.get(deviceId);
                        for(JsonObject nextJsonObject :setOfJsonObjects){
                            BluetoothCharacteristic nextbluetoothCharacteristic = BluetoothCharacteristic.buildBluetoothCharacteristic(nextJsonObject);
                            detectedDevice.addBluetoothCharacteristic(nextbluetoothCharacteristic);
                        }
                        detectedDevice.setConnected();
                        detectedDevice.clearDiscoveryInProcess();
                        detectedDevice.resetNumberOfFailedConnectionAttempts();
                        detectedDevice.resetNumberOfFailedCommunicationAttempts();
                        processBluetoothDeviceDiscoveryCompleteForAllServiceListener(detectedDevice);
                        processDiscoveryCompleteForBluetoothDevice(detectedDevice);
                        BluetoothDeviceDiscoveryCompleteEvent bluetoothDeviceDiscoveryCompleteEvent = new BluetoothDeviceDiscoveryCompleteEvent(detectedDevice);
                        processCompletableFutureDiscoveryComplete(bluetoothDeviceDiscoveryCompleteEvent);
                        publishBluetoothEvent(bluetoothDeviceDiscoveryCompleteEvent);
                } else {
                    logger.error("Device not found: {}", deviceId);
                }
            }
        };
    }

    /**
     * Returns the DataReadCallBack that is invoked when data is read from a characteristic (e.g. after a read).
     *
     * @return BtleplugCallbacks.DataReadCallBack
     */
    private BtleplugCallbacks.DataReadCallBack getDataReadCallBack(){
        return new BtleplugCallbacks.DataReadCallBack(){
            @Override
            public void invoke(String deviceId, String characteristics_uuid, Pointer data, int len) {
                if (data == null || len <= 0) {
                    return;
                }
                byte[] deviceData = data.getByteArray(0, len);
                boolean iIsExplicitRead = true;
                BluetoothEventProcessData bluetoothEventProcessData = BluetoothEventProcessData.buildBluetoothDataEventProcessData(deviceId,characteristics_uuid,deviceData,iIsExplicitRead);
                addBluetoothEvent(bluetoothEventProcessData);
            }
        };
    }

    /**
     * Returns the DataReceivedCallBack that is invoked when data is received from a characteristic (e.g. from a subscription).
     *
     * @return BtleplugCallbacks.DataReceivedCallBack
     */
    private BtleplugCallbacks.DataReceivedCallBack getDataReceivedCallBack(){
        return new BtleplugCallbacks.DataReceivedCallBack(){
            @Override
            public void invoke(String deviceId, String characteristics_uuid, Pointer data, int len) {
                if (data == null || len <= 0) {
                    return;
                }
                byte[] deviceData = data.getByteArray(0, len);
                boolean iIsExplicitRead = false;
                BluetoothEventProcessData bluetoothEventProcessData = BluetoothEventProcessData.buildBluetoothDataEventProcessData(deviceId,characteristics_uuid,deviceData,iIsExplicitRead);
                addBluetoothEvent(bluetoothEventProcessData);
            }
        };
    }

    /**
     * Returns the DataWrittenToDeviceCallback that is invoked when a write operation to a characteristic completes on the native side.
     *
     * @return BtleplugCallbacks.DataWrittenToDeviceCallback
     */
    private BtleplugCallbacks.DataWrittenToDeviceCallback getDataWrittenToDeviceCallBack(){
        return new BtleplugCallbacks.DataWrittenToDeviceCallback(){
            @Override
            public void invoke(String deviceId, String characteristics_uuid, Pointer data, int len) {
                Logger logger = BluetoothManager.getLogger();
                if (data == null || len <= 0) {
                    return;
                }
                byte[] deviceData = data.getByteArray(0, len);
                Map<String,BluetoothDevice> mapOfDetectedDevices = getDetectedBluetoothDevices();
                boolean hasBeenDetected = mapOfDetectedDevices.containsKey(deviceId);
                if(hasBeenDetected){
                    BluetoothDevice detectedDevice = mapOfDetectedDevices.get(deviceId);
                    boolean isConnected = detectedDevice.isConnected();
                    if(isConnected){
                        detectedDevice.processWriteData(characteristics_uuid,deviceData,len);
                    } else {
                        logger.error("Device not connected: {}", deviceId);
                    }
                } else {
                    logger.error("Device not found: {}", deviceId);
                }
            }
        };
    }

    /**
     * Returns the SubscribeCompleteCallBack that is invoked when a subscribe operation completes.
     *
     * @return BtleplugCallbacks.SubscribeCompleteCallBack
     */
    private BtleplugCallbacks.SubscribeCompleteCallBack getSubscribeCompleteCallBack(){
        return new BtleplugCallbacks.SubscribeCompleteCallBack(){
            @Override
            public void invoke(String deviceId, String characteristics_uuid, byte success) {
                Logger logger = BluetoothManager.getLogger();
                Map<String,BluetoothDevice> mapOfDetectedDevices = getDetectedBluetoothDevices();
                boolean hasBeenDetected = mapOfDetectedDevices.containsKey(deviceId);
                if(hasBeenDetected){
                    BluetoothDevice detectedDevice = mapOfDetectedDevices.get(deviceId);
                    boolean isConnected = detectedDevice.isConnected();
                    if(isConnected){
                        boolean isSuccess = (success != 0);
                        detectedDevice.processSubscribeComplete(characteristics_uuid,isSuccess);
                    } else {
                        logger.error("Device not connected: {}", deviceId);
                    }
                } else {
                    logger.error("Device not found: {}", deviceId);
                }
            }
        };
    }

    /**
     * Returns the UnsubscribeCompleteCallBack that is invoked when an unsubscribe operation completes.
     *
     * @return BtleplugCallbacks.UnsubscribeCompleteCallBack
     */
    private BtleplugCallbacks.UnsubscribeCompleteCallBack getUnsubscribeCompleteCallBack(){
        return new BtleplugCallbacks.UnsubscribeCompleteCallBack(){
            @Override
            public void invoke(String deviceId, String characteristics_uuid, byte success) {
                Map<String,BluetoothDevice> mapOfDetectedDevices = getDetectedBluetoothDevices();
                boolean hasBeenDetected = mapOfDetectedDevices.containsKey(deviceId);
                if(hasBeenDetected){
                    BluetoothDevice detectedDevice = mapOfDetectedDevices.get(deviceId);
                    boolean isConnected = detectedDevice.isConnected();
                    if(isConnected){
                        boolean isSuccess = (success != 0);
                        detectedDevice.processUnsubscribeComplete(characteristics_uuid,isSuccess);
                    }
                } else  {
                    Logger logger = BluetoothManager.getLogger();
                    logger.error("Device not found: {}", deviceId);
                }
            }
        };
    }

    /**
     * Returns the ErrorCallBack that is invoked when an error occurs in the native library.
     *
     * @return BtleplugCallbacks.ErrorCallBack
     */
    private BtleplugCallbacks.ErrorCallBack getErrorCallBack(){
        return new BtleplugCallbacks.ErrorCallBack(){
            @Override
            public void invoke(String deviceId, String characteristicsUuid, int errorCode, String errorMessage) {
                Logger logger = BluetoothManager.getLogger();
                StringBuilder errorLog = new StringBuilder("ERROR ").append(errorCode);
                if(deviceId != null){
                    errorLog.append(" [").append(deviceId);
                    if(characteristicsUuid != null){
                        errorLog.append("/").append(characteristicsUuid);
                    }
                    errorLog.append("]");
                } else if(characteristicsUuid != null){
                    errorLog.append(" [").append(characteristicsUuid).append("]");
                }
                errorLog.append(": ").append(errorMessage);
                logger.error(errorLog.toString());
                BluetoothEventError bluetoothEventError = BluetoothEventError.buildBluetoothEventError(
                        deviceId,
                        characteristicsUuid,
                        errorCode,
                        errorMessage);
                addBluetoothEvent(bluetoothEventError);
            }
        };
    }

    /**
     * Returns a {@link Runnable} that continuously polls the event queue and dispatches each event
     * to the appropriate handler. Designed to be submitted to an {@link java.util.concurrent.ExecutorService}.
     *
     * @return a runnable event-loop
     */
    private Runnable getProcessBluetoothDataEventRunnable(){
        return new Runnable() {
            @Override
            public void run() {
                try{
                    while(!Thread.currentThread().isInterrupted()){
                        BluetoothEvent currentBluetoothDataEvent = getNextBluetoothEvent();
                        if(currentBluetoothDataEvent != null){
                            processBluetoothDataEvent(currentBluetoothDataEvent);
                        }
                    }
                } catch (Exception exception) {
                    Thread thread = Thread.currentThread();
                    thread.interrupt();
                    Logger logger = BluetoothManager.getLogger();
                    logger.debug("Bluetooth event processor interrupted.");
                }
            }
        };
    }

    /**
     * Returns the shared event queue.
     *
     * @return the blocking queue of pending Bluetooth events
     */
    public BlockingQueue<BluetoothEvent> getBluetoothEventQueue() {
        return bluetoothEventQueue;
    }

    /**
     * Adds a Bluetooth data event to the processing queue.
     *
     * @param bluetoothDataEvent the event to enqueue
     */
    public void addBluetoothEvent(BluetoothEvent bluetoothDataEvent) {
        BlockingQueue<BluetoothEvent> queue = getBluetoothEventQueue();
        queue.add(bluetoothDataEvent);
    }

    /**
     * Takes and returns the next pending Bluetooth event. Blocks if the queue is empty.
     *
     * @return the next event
     * @throws InterruptedException if interrupted while waiting
     */
    public BluetoothEvent getNextBluetoothEvent() throws InterruptedException {
        BlockingQueue<BluetoothEvent> queue = getBluetoothEventQueue();
        return queue.take();
    }

    /**
     * Returns a list of registered BluetoothDeviceListener.
     *
     * @return the copy on write array list of registered BluetoothDeviceListener
     */
    private List<BluetoothDeviceListener> getBluetoothDeviceListeners() {
        return bluetoothDeviceListeners;
    }

    /**
     * Adds a {@link BluetoothDeviceListener} to the list of registered device listeners.
     *
     * @param bluetoothDeviceListener the listener to register
     */
    public void addBluetoothDeviceListener(BluetoothDeviceListener bluetoothDeviceListener) {
        List<BluetoothDeviceListener> listOfBluetoothDeviceListeners = getBluetoothDeviceListeners();
        listOfBluetoothDeviceListeners.add(bluetoothDeviceListener);
    }

    /**
     * Returns the map of all detected Bluetooth devices, keyed by device ID.
     *
     * @return the detected-devices map
     */
    public Map<String, BluetoothDevice> getDetectedBluetoothDevices() {
        return detectedBluetoothDevices;
    }

    /**
     * Returns the detected device for the given ID, or {@code null} if not found.
     * A {@code null} device ID (used by global/adapter errors) always yields {@code null},
     * since the detected-devices map does not permit a {@code null} key.
     *
     * @param deviceId the device identifier, may be {@code null}
     * @return the matching {@link BluetoothDevice}, or {@code null}
     */
    public BluetoothDevice getDetectedBluetoothDevice(String deviceId) {
        if(deviceId == null){
            return null;
        }
        Map<String, BluetoothDevice> detectedDevices = getDetectedBluetoothDevices();
        return detectedDevices.get(deviceId);
    }

    /**
     * Returns the service-UUID-to-listener map.
     *
     * @return the service listener map
     */
    public Map<String,BluetoothServiceListener> getServiceUUIDToBluetoothServiceListenersMap() {
        return serviceUUIDToBluetoothServiceListenerMap;
    }

    /**
     * Returns the class logger.
     *
     * @return the {@link Logger} instance
     */
    static Logger getLogger() {
        return LOGGER;
    }

    /**
     * Returns the shared Gson instance.
     *
     * @return the Gson deserializer
     */
    public Gson getGson() {
        return gson;
    }

    /**
     * Deserializes a JSON string representing an array of characteristic objects into a set of {@link JsonObject}s.
     *
     * @param jsonString the JSON array string
     * @return a set of {@link JsonObject} elements
     */
    private Set<JsonObject> buildSetOfJsonObjectObjects(String jsonString){
        Type setType = new TypeToken<HashSet<JsonObject>>(){}.getType();
        Gson gson = getGson();
        return gson.fromJson(jsonString,setType);
    }

    /**
     * Dispatches a {@link BluetoothEvent} to its type-specific handler.
     *
     * @param currentBluetoothEvent the event to process
     */
    private void processBluetoothDataEvent(BluetoothEvent currentBluetoothEvent) {
        Logger logger = BluetoothManager.getLogger();
        switch(currentBluetoothEvent){
            case BluetoothEventConnectToDevice bluetoothEventConnectToDevice -> processBluetoothEventConnectToDevice(bluetoothEventConnectToDevice);
            case BluetoothEventConnectionComplete bluetoothEventConnectionComplete -> processBluetoothEventConnectionComplete(bluetoothEventConnectionComplete);
            case BluetoothEventDisconnectFromDevice bluetoothEventDisconnectFromDevice -> processBluetoothEventDisconnectFromDevice(bluetoothEventDisconnectFromDevice);
            case BluetoothEventDisconnectionComplete bluetoothEventDisconnectionComplete -> processBluetoothEventDisconnectionComplete(bluetoothEventDisconnectionComplete);
            case BluetoothDataEventReadFromCharacteristics bluetoothDataEventReadFromCharacteristics -> processBluetoothDataEventReadFromCharacteristics(bluetoothDataEventReadFromCharacteristics);
            case BluetoothDataEventWriteToCharacteristics bluetoothDataEventWriteToCharacteristics -> processBluetoothDataEventWriteToCharacteristics(bluetoothDataEventWriteToCharacteristics);
            case BluetoothDataEventSubscribeToCharacteristics bluetoothDataEventSubscribeToCharacteristics -> processBluetoothDataEventSubscribeToCharacteristics(bluetoothDataEventSubscribeToCharacteristics);
            case BluetoothDataEventUnsubscribeFromCharacteristics bluetoothDataEventUnsubscribeFromCharacteristics -> processBluetoothDataEventUnsubscribe(bluetoothDataEventUnsubscribeFromCharacteristics);
            case BluetoothEventProcessData bluetoothEventProcessData -> processBluetoothEventProcessData(bluetoothEventProcessData);
            case BluetoothEventForgetBluetoothDevice bluetoothEventForgetBluetoothDevice -> processBluetoothEventForgetBluetoothDevice(bluetoothEventForgetBluetoothDevice);
            case BluetoothEventError bluetoothEventError -> processBluetoothEventError(bluetoothEventError);
            default -> logger.error("Unknown BluetoothDataEvent: {}", currentBluetoothEvent.getClass().descriptorString());
        }
    }

    /**
     * Processes a Bluetooth event that contains the BluetoothDevice to be forgotten.
     *
     * @param bluetoothEventForgetBluetoothDevice the event containing the BluetoothDevice to be forgotten
     */
    private void processBluetoothEventForgetBluetoothDevice(BluetoothEventForgetBluetoothDevice bluetoothEventForgetBluetoothDevice) {
        String bluetoothDeviceId = bluetoothEventForgetBluetoothDevice.getDeviceId();
        Map<String, BluetoothDevice> detectedDevices = getDetectedBluetoothDevices();
        boolean containsDeviceId = detectedDevices.containsKey(bluetoothDeviceId);
        if(containsDeviceId){
            detectedDevices.remove(bluetoothDeviceId);
        }
    }


    /**
     * Processes a Bluetooth event that contains error information.
     *
     * @param bluetoothEventError the event containing the data to process
     */
    private void processBluetoothEventError(BluetoothEventError bluetoothEventError) {
        String deviceId = bluetoothEventError.getDeviceId();
        int errorCode = bluetoothEventError.getErrorCode();
        BluetoothDevice bluetoothDevice = getDetectedBluetoothDevice(deviceId);
        if(bluetoothDevice != null){
            switch(errorCode){
                case BtleplugNativeLibrary.ERROR_WRITE_FAILED,
                     BtleplugNativeLibrary.ERROR_READ_FAILED,
                     BtleplugNativeLibrary.ERROR_SUBSCRIBE_FAILED,
                     BtleplugNativeLibrary.ERROR_UNSUBSCRIBE_FAILED -> bluetoothDevice.incrementNumberOfFailedCommunicationAttempts();
                case BtleplugNativeLibrary.ERROR_CONNECT_TIMEOUT,
                     BtleplugNativeLibrary.ERROR_CONNECT_FAILED -> bluetoothDevice.incrementNumberOfFailedConnectionAttempts();
                case BtleplugNativeLibrary.ERROR_DISCOVERY_FAILED -> bluetoothDevice.clearDiscoveryInProcess();
            }
        }
        processBluetoothEventErrorForAllServiceListener(bluetoothEventError);
        processBluetoothErrorForAllDeviceListener(bluetoothEventError);
        publishBluetoothEvent(bluetoothEventError);
    }

    /**
     * Processes a Bluetooth event that contains processed data.
     *
     * @param bluetoothEventProcessData the event containing the data to process
     */
    private void processBluetoothEventProcessData(BluetoothEventProcessData bluetoothEventProcessData) {
        String deviceId = bluetoothEventProcessData.getDeviceId();
        String characteristics_uuid = bluetoothEventProcessData.getCharacteristicsUUID();
        byte[] deviceData = bluetoothEventProcessData.getData();
        int length = deviceData.length;
        Map<String,BluetoothDevice> mapOfDetectedDevices = getDetectedBluetoothDevices();
        boolean hasBeenDetected = mapOfDetectedDevices.containsKey(deviceId);
        if(hasBeenDetected){
            BluetoothDevice detectedDevice = mapOfDetectedDevices.get(deviceId);
            boolean isConnected = detectedDevice.isConnected();
            if(isConnected){
                boolean isExplicitRead = bluetoothEventProcessData.isExplicitRead();
                if(isExplicitRead){
                    detectedDevice.processReadData(characteristics_uuid,deviceData,length);
                } else {
                    detectedDevice.processNotification(characteristics_uuid,deviceData,length);
                }
            }
        } else {
            Logger logger = BluetoothManager.getLogger();
            logger.error("Device not found: {}", deviceId);
        }
    }

    /**
     * Processes a Bluetooth device disconnection complete event.
     *
     * @param bluetoothEventDisconnectionComplete the disconnection event
     */
    private void processBluetoothEventDisconnectionComplete(BluetoothEventDisconnectionComplete bluetoothEventDisconnectionComplete) {
        String deviceId = bluetoothEventDisconnectionComplete.getDeviceId();
        BluetoothDevice bluetoothDevice = getDetectedBluetoothDevice(deviceId);
        CompletableFuture<BluetoothEventDisconnectionComplete> completableFutureBluetoothEventDisconnectionComplete = getCompletableFutureOnDeviceDisconnectionCompleteEvent();
        if(bluetoothDevice != null){
            bluetoothDevice.clearConnectionInProcess();
            bluetoothDevice.clearDiscoveryInProcess();
            bluetoothDevice.setDisconnected();
            publishBluetoothEvent(bluetoothEventDisconnectionComplete);
            if(completableFutureBluetoothEventDisconnectionComplete != null){
                completableFutureBluetoothEventDisconnectionComplete.complete(bluetoothEventDisconnectionComplete);
            }
        }
    }

    /**
     * Processes a Bluetooth device disconnection event.
     *
     * @param bluetoothEventDisconnectFromDevice the disconnection event
     */
    private void processBluetoothEventDisconnectFromDevice(BluetoothEventDisconnectFromDevice bluetoothEventDisconnectFromDevice) {
        BluetoothDevice bluetoothDevice = bluetoothEventDisconnectFromDevice.getBluetoothDevice();
        CompletableFuture<BluetoothEventDisconnectionComplete> completableFutureBluetoothEventDisconnectionComplete = getCompletableFutureOnDeviceDisconnectionCompleteEvent();
        try{
            bluetoothDevice.disconnect();
        } catch (Exception exception) {
            bluetoothDevice.clearConnectionInProcess();
            bluetoothDevice.clearDiscoveryInProcess();
            Logger logger = BluetoothManager.getLogger();
            logger.error(exception.getMessage(),exception);
            if(completableFutureBluetoothEventDisconnectionComplete != null){
                completableFutureBluetoothEventDisconnectionComplete.completeExceptionally(exception);
            }
        }
    }

    /**
     * Processes a Bluetooth device connection complete event.
     *
     * @param bluetoothEventConnectionComplete the connection event
     */
    private void processBluetoothEventConnectionComplete(BluetoothEventConnectionComplete bluetoothEventConnectionComplete) {
        Logger logger = BluetoothManager.getLogger();
        BluetoothDevice bluetoothDevice = bluetoothEventConnectionComplete.getBluetoothDevice();
        CompletableFuture<BluetoothEventConnectionComplete> completableFutureBluetoothEventConnectionComplete = getCompletableFutureOnDeviceConnectionCompleteEvent();
        bluetoothDevice.clearConnectionInProcess();
        try{
            boolean discoveryIsNotInProcess = !bluetoothDevice.isDiscoveryInProcess();
            if(discoveryIsNotInProcess){
                publishBluetoothEvent(bluetoothEventConnectionComplete);
                if(completableFutureBluetoothEventConnectionComplete != null){
                    completableFutureBluetoothEventConnectionComplete.complete(bluetoothEventConnectionComplete);
                } else {
                    bluetoothDevice.setDiscoveryInProcess();
                    bluetoothDevice.startDiscovery();
                }
            } else{
                String deviceId = bluetoothDevice.getDeviceID();
                logger.error("{} is already in the process of discovering services and characteristics", deviceId);
            }
        } catch (Exception exception) {
            bluetoothDevice.clearDiscoveryInProcess();
            logger.error(exception.getMessage(),exception);
            if(completableFutureBluetoothEventConnectionComplete != null){
                completableFutureBluetoothEventConnectionComplete.completeExceptionally(exception);
            }
        }
    }

    /**
     * Processes a Bluetooth device connection request event.
     *
     * @param bluetoothEventConnectToDevice the connection request event
     */
    private void processBluetoothEventConnectToDevice(BluetoothEventConnectToDevice bluetoothEventConnectToDevice) {
        Logger logger = BluetoothManager.getLogger();
        String deviceId = bluetoothEventConnectToDevice.getDeviceId();
        BluetoothDevice device = getDetectedBluetoothDevice(deviceId);
        CompletableFuture<BluetoothEventConnectionComplete> completableFutureOnDeviceConnectionCompleteEvent = getCompletableFutureOnDeviceConnectionCompleteEvent();
        if(device != null){
            boolean connectionIsNotInProgress = !device.isConnectionInProcess();
            if(connectionIsNotInProgress){
                try{
                    device.setConnectionInProcess();
                    device.connect();
                } catch (Exception exception) {
                    device.clearConnectionInProcess();
                    device.incrementNumberOfFailedConnectionAttempts();
                    logger.error(exception.getMessage(),exception);
                    if(completableFutureOnDeviceConnectionCompleteEvent != null){
                        completableFutureOnDeviceConnectionCompleteEvent.completeExceptionally(exception);
                    }
                }
            } else {
                logger.error("{} is already attempting to connect", deviceId);
            }
        } else {
            logger.error("Device not found: {}", deviceId);
        }
    }

    /**
     * Handles an unsubscribe event by calling {@link BluetoothDevice#unsubscribe} on the target device.
     *
     * @param bluetoothDataEventUnsubscribeFromCharacteristics the unsubscribe event
     */
    private void processBluetoothDataEventUnsubscribe(BluetoothDataEventUnsubscribeFromCharacteristics bluetoothDataEventUnsubscribeFromCharacteristics) {
        String deviceId = bluetoothDataEventUnsubscribeFromCharacteristics.getDeviceId();
        String serviceUUID = bluetoothDataEventUnsubscribeFromCharacteristics.getServiceUUID();
        String characteristicsUUID = bluetoothDataEventUnsubscribeFromCharacteristics.getCharacteristicUUID();
        BluetoothDevice bluetoothDevice = getDetectedBluetoothDevice(deviceId);
        if(bluetoothDevice != null){
            try{
                bluetoothDevice.unsubscribe(serviceUUID, characteristicsUUID);
            } catch (Exception exception) {
                bluetoothDevice.incrementNumberOfFailedCommunicationAttempts();
                Logger logger = BluetoothManager.getLogger();
                logger.error(exception.getMessage(),exception);
                CompletableFuture<BluetoothDataEventUnsubscribeFromCharacteristicsCompleted> nextCompletableFuture = bluetoothDevice.getNextCompletableFutureBluetoothDataEventUnsubscribeFromCharacteristicsCompleted(characteristicsUUID);
                if(nextCompletableFuture != null){
                    nextCompletableFuture.completeExceptionally(exception);
                }
            }
        }
    }

    /**
     * Handles a subscribe event by calling {@link BluetoothDevice#subscribe} on the target device.
     *
     * @param bluetoothDataEventSubscribeToCharacteristics the subscribe event
     */
    private void processBluetoothDataEventSubscribeToCharacteristics(BluetoothDataEventSubscribeToCharacteristics bluetoothDataEventSubscribeToCharacteristics) {
        String deviceId = bluetoothDataEventSubscribeToCharacteristics.getDeviceId();
        String serviceUUID = bluetoothDataEventSubscribeToCharacteristics.getServiceUUID();
        String characteristicsUUID = bluetoothDataEventSubscribeToCharacteristics.getCharacteristicUUID();
        BluetoothDevice bluetoothDevice = getDetectedBluetoothDevice(deviceId);
        if(bluetoothDevice != null){
            try{
                bluetoothDevice.subscribe(serviceUUID, characteristicsUUID);
            } catch (Exception exception) {
                bluetoothDevice.incrementNumberOfFailedCommunicationAttempts();
                Logger logger = BluetoothManager.getLogger();
                logger.error(exception.getMessage(),exception);
                CompletableFuture<BluetoothDataEventSubscribeToCharacteristicsCompleted> nextCompletableFutureBluetoothDataEventSubscribeToCharacteristicsCompleted = bluetoothDevice.getNextCompletableFutureBluetoothDataEventSubscribeToCharacteristicsCompleted(characteristicsUUID);
                if(nextCompletableFutureBluetoothDataEventSubscribeToCharacteristicsCompleted != null){
                    nextCompletableFutureBluetoothDataEventSubscribeToCharacteristicsCompleted.completeExceptionally(exception);
                }
            }
        }
    }

    /**
     * Handles a write event by calling {@link BluetoothDevice#writeDataToCharacteristic} on the target device.
     *
     * @param bluetoothDataEventWriteToCharacteristics the write event
     */
    private void processBluetoothDataEventWriteToCharacteristics(BluetoothDataEventWriteToCharacteristics bluetoothDataEventWriteToCharacteristics) {
        String deviceId = bluetoothDataEventWriteToCharacteristics.getDeviceId();
        String serviceUUID = bluetoothDataEventWriteToCharacteristics.getServiceUUID();
        String characteristicsUUID = bluetoothDataEventWriteToCharacteristics.getCharacteristicUUID();
        BluetoothDevice bluetoothDevice = getDetectedBluetoothDevice(deviceId);
        if(bluetoothDevice != null){
            try{
                byte[] dataToWrite = bluetoothDataEventWriteToCharacteristics.getData();
                int dataLength = bluetoothDataEventWriteToCharacteristics.getDataLength();
                bluetoothDevice.writeDataToCharacteristic(serviceUUID, characteristicsUUID, dataToWrite, dataLength);
            } catch (Exception exception) {
                bluetoothDevice.incrementNumberOfFailedCommunicationAttempts();
                Logger logger = BluetoothManager.getLogger();
                logger.error(exception.getMessage(),exception);
                CompletableFuture<BluetoothDataEventWriteToCharacteristicsCompleted> nextCompletableFutureBluetoothDataEventWriteToCharacteristicsCompleted = bluetoothDevice.getNextCompletableFutureBluetoothDataEventWriteToCharacteristicsCompleted(characteristicsUUID);
                if(nextCompletableFutureBluetoothDataEventWriteToCharacteristicsCompleted != null){
                    nextCompletableFutureBluetoothDataEventWriteToCharacteristicsCompleted.completeExceptionally(exception);
                }
            }
        }
    }

    /**
     * Handles a read event by calling {@link BluetoothDevice#readCharacteristic} on the target device.
     *
     * @param bluetoothDataEventReadFromCharacteristics the read event
     */
    private void processBluetoothDataEventReadFromCharacteristics(BluetoothDataEventReadFromCharacteristics bluetoothDataEventReadFromCharacteristics) {
        String deviceId = bluetoothDataEventReadFromCharacteristics.getDeviceId();
        String serviceUUID = bluetoothDataEventReadFromCharacteristics.getServiceUUID();
        String characteristicsUUID = bluetoothDataEventReadFromCharacteristics.getCharacteristicUUID();
        BluetoothDevice bluetoothDevice = getDetectedBluetoothDevice(deviceId);
        if(bluetoothDevice != null){
            try{
                bluetoothDevice.readCharacteristic(serviceUUID, characteristicsUUID);
            } catch (Exception exception) {
                bluetoothDevice.incrementNumberOfFailedCommunicationAttempts();
                Logger logger = BluetoothManager.getLogger();
                logger.error(exception.getMessage(),exception);
                CompletableFuture<BluetoothDataEventReadFromCharacteristicsCompleted> nextCompletableFutureBluetoothDataEventReadFromCharacteristicsCompleted = bluetoothDevice.getNextCompletableFutureBluetoothDataEventReadFromCharacteristicsCompleted(characteristicsUUID);
                if(nextCompletableFutureBluetoothDataEventReadFromCharacteristicsCompleted != null){
                    nextCompletableFutureBluetoothDataEventReadFromCharacteristicsCompleted.completeExceptionally(exception);
                }
            }
        }
    }

    /**
     * Sends a BluetoothDeviceFoundEvent to the appropriate registered bluetoothServiceListener based on the found devices service UUID's.
     *
     * @param newBluetoothDeviceFoundEvent the BluetoothDeviceFoundEvent to be sent to the BluetoothServiceListener
     */
    private void processBluetoothDeviceFoundEventForAllServiceListener(BluetoothDeviceFoundEvent newBluetoothDeviceFoundEvent) {
        Set<String> setOfServiceUUIDs = newBluetoothDeviceFoundEvent.getSetOfServices();
        for(String nextServiceUUID :setOfServiceUUIDs){
            BluetoothServiceListener bluetoothServiceListener = getBluetoothServiceListener(nextServiceUUID);
            if(bluetoothServiceListener != null){
                bluetoothServiceListener.processBluetoothDeviceFoundEvent(newBluetoothDeviceFoundEvent);
            }
        }
    }


    /**
     * Sends a BluetoothEventError to all registered BluetoothServiceListener.
     *
     * @param bluetoothEventError the BluetoothEventError to be sent to all registered BluetoothServiceListener
     */
    private void processBluetoothEventErrorForAllServiceListener(BluetoothEventError bluetoothEventError) {
        Map<String,BluetoothServiceListener> serviceUUIDToBluetoothServiceListenersMap = getServiceUUIDToBluetoothServiceListenersMap();
        Collection<BluetoothServiceListener> serviceListeners = serviceUUIDToBluetoothServiceListenersMap.values();
        for(BluetoothServiceListener bluetoothServiceListener : serviceListeners){
            if(bluetoothServiceListener != null){
                bluetoothServiceListener.processOnError(bluetoothEventError);
            }
        }
    }

    /**
     * Sends a BluetoothDevice to the appropriate registered bluetoothServiceListener when the devices discovery process has finished based on the devices service UUID's.
     *
     * @param bluetoothDevice the BluetoothDevice to be sent to the BluetoothServiceListener when discovery is complete
     */
    private void processBluetoothDeviceDiscoveryCompleteForAllServiceListener(BluetoothDevice bluetoothDevice) {
        Set<String> setOfServiceUUIDs = bluetoothDevice.getServiceUUIDSet();
        for(String nextServiceUUID :setOfServiceUUIDs){
            BluetoothServiceListener bluetoothServiceListener = getBluetoothServiceListener(nextServiceUUID);
            if(bluetoothServiceListener != null){
                bluetoothServiceListener.processOnDiscoveryComplete(bluetoothDevice);
            }
        }
    }

    /**
     * Sends a BluetoothEventError to all BluetoothDeviceListeners.
     *
     * @param bluetoothEventError the BluetoothEventError to be sent to all BluetoothDeviceListeners
     */
    private void processBluetoothErrorForAllDeviceListener(BluetoothEventError bluetoothEventError) {
        List<BluetoothDeviceListener> listOfRegisteredBluetoothDeviceListener = getBluetoothDeviceListeners();
        for(BluetoothDeviceListener nextBluetoothDeviceListener :listOfRegisteredBluetoothDeviceListener){
            if(nextBluetoothDeviceListener != null){
                nextBluetoothDeviceListener.processOnError(bluetoothEventError);
            }
        }
    }

    /**
     * Completes the discovery complete future when a discovery event occurs.
     *
     * @param bluetoothDeviceDiscoveryCompleteEvent the event that triggered completion
     */
    private void processCompletableFutureDiscoveryComplete(BluetoothDeviceDiscoveryCompleteEvent bluetoothDeviceDiscoveryCompleteEvent) {
        ExecutorService executorServiceForNewDevices = getExecutorServiceForNewDevices();
        CompletableFuture<BluetoothDeviceDiscoveryCompleteEvent> futureDeviceDiscoveryCompleteEvent = getCompletableFutureOnDiscoveryCompleteEvent();
        if(futureDeviceDiscoveryCompleteEvent != null){
            Supplier<BluetoothDeviceDiscoveryCompleteEvent> supplierForBluetoothDeviceDiscoveryCompleteEvent = buildBluetoothDeviceDiscoveryCompleteEventSupplier(bluetoothDeviceDiscoveryCompleteEvent);
            futureDeviceDiscoveryCompleteEvent.completeAsync(supplierForBluetoothDeviceDiscoveryCompleteEvent,executorServiceForNewDevices);
        }
    }

    /**
     * Creates a supplier for a discovery complete event.
     *
     * @param bluetoothDeviceDiscoveryCompleteEvent the event to be provided by the supplier
     * @return a supplier that returns the discovery complete event
     */
    private Supplier<BluetoothDeviceDiscoveryCompleteEvent> buildBluetoothDeviceDiscoveryCompleteEventSupplier(BluetoothDeviceDiscoveryCompleteEvent bluetoothDeviceDiscoveryCompleteEvent){
        return new Supplier<BluetoothDeviceDiscoveryCompleteEvent>() {
            @Override
            public BluetoothDeviceDiscoveryCompleteEvent get() {
                return bluetoothDeviceDiscoveryCompleteEvent;
            }
        };
    }

    /**
     * Builds a new BluetoothDevice and adds it to detectedBluetoothDevices map before sending a BluetoothDeviceFoundEvent to all registered BluetoothDeviceListener.
     *
     * @param newBluetoothDeviceFoundEvent the BluetoothDeviceFoundEvent to be sent to the BluetoothDeviceListener
     */
    private void processNewBluetoothDevice(BluetoothDeviceFoundEvent newBluetoothDeviceFoundEvent) {
        Logger logger = BluetoothManager.getLogger();
        String id = newBluetoothDeviceFoundEvent.getDeviceId();
        short rssi =  newBluetoothDeviceFoundEvent.getRssi();
        String name = newBluetoothDeviceFoundEvent.getName();
        Set<String> setOfServices = newBluetoothDeviceFoundEvent.getSetOfServices();
        BluetoothDevice newBluetoothDevice = BluetoothDevice.buildBluetoothDevice(id,name,setOfServices);
        newBluetoothDevice.setRssi(rssi);
        Map<String, BluetoothDevice> detectedBluetoothDevices = getDetectedBluetoothDevices();
        detectedBluetoothDevices.put(id,newBluetoothDevice);
        logger.debug("{} has been added to the cache", name);
        List<BluetoothDeviceListener> listOfBluetoothDeviceListener = getBluetoothDeviceListeners();
        for(BluetoothDeviceListener bluetoothDeviceListener : listOfBluetoothDeviceListener){
            if(bluetoothDeviceListener != null){
                bluetoothDeviceListener.processBluetoothDeviceFoundEvent(newBluetoothDeviceFoundEvent);
            }
        }
    }

    /**
     * Completes the device found future when a device is discovered.
     *
     * @param bluetoothDeviceFoundEvent the event that triggered completion
     */
    private void processCompletableFutureBluetoothDeviceFound(BluetoothDeviceFoundEvent bluetoothDeviceFoundEvent) {
        ExecutorService executorServiceForNewDevices = getExecutorServiceForNewDevices();
        CompletableFuture<BluetoothDeviceFoundEvent> completableFutureDeviceFoundEvent = getCompletableFutureOnDeviceFoundEvent();
        if(completableFutureDeviceFoundEvent != null){
            Supplier<BluetoothDeviceFoundEvent> newSupplierFunctionForBluetoothDeviceFoundEvent = buildBluetoothDeviceFoundEventSupplier(bluetoothDeviceFoundEvent);
            completableFutureDeviceFoundEvent.completeAsync(newSupplierFunctionForBluetoothDeviceFoundEvent,executorServiceForNewDevices);
        }
    }

    /**
     * Creates a supplier for a device found event.
     *
     * @param bluetoothDeviceFoundEvent the event to be provided by the supplier
     * @return a supplier that returns the device found event
     */
    private Supplier<BluetoothDeviceFoundEvent> buildBluetoothDeviceFoundEventSupplier(BluetoothDeviceFoundEvent bluetoothDeviceFoundEvent) {
        return new  Supplier<BluetoothDeviceFoundEvent>() {
            @Override
            public BluetoothDeviceFoundEvent get() {
                return bluetoothDeviceFoundEvent;
            }
        };
    }

    /**
     * Publishes a Bluetooth event to all registered subscribers.
     *
     * @param bluetoothEvent the event to publish
     */
    private void publishBluetoothEvent(BluetoothEvent bluetoothEvent) {
        SubmissionPublisher<BluetoothEvent> submissionPublisher = getSubmissionPublisher();
        submissionPublisher.submit(bluetoothEvent);
    }

    /**
     * Sends a BluetoothDevice to all registered BluetoothDeviceListener when the device's discovery process has finished.
     *
     * @param bluetoothDevice the BluetoothDevice to be sent to each registered {@link BluetoothDeviceListener} when discovery is complete
     */
    private void processDiscoveryCompleteForBluetoothDevice(BluetoothDevice bluetoothDevice){
        List<BluetoothDeviceListener> listOfBluetoothDeviceListener = getBluetoothDeviceListeners();
        for(BluetoothDeviceListener bluetoothDeviceListener : listOfBluetoothDeviceListener){
            if(bluetoothDeviceListener != null){
                bluetoothDeviceListener.processDiscoveryComplete(bluetoothDevice);
            }
        }
    }

    /**
     * Registers a service listener, keyed by its service UUID. If a listener is already registered for that
     * UUID it is not replaced.
     *
     * @param bluetoothServiceListener the listener to register
     */
    public void addBluetoothServiceListener(BluetoothServiceListener bluetoothServiceListener) {
        Map<String,BluetoothServiceListener> serviceUUIDToBluetoothServiceListenersMap = getServiceUUIDToBluetoothServiceListenersMap();
        String serviceUUID = bluetoothServiceListener.getServiceUUID();
        boolean isNotInMap = !serviceUUIDToBluetoothServiceListenersMap.containsKey(serviceUUID);
        if(isNotInMap){
            serviceUUIDToBluetoothServiceListenersMap.put(serviceUUID, bluetoothServiceListener);
        }
    }

    /**
     * Returns the service listener registered for the given UUID, or {@code null} if none.
     *
     * @param serviceUUID the service UUID to look up
     * @return the registered listener, or {@code null}
     */
    public BluetoothServiceListener getBluetoothServiceListener(String serviceUUID) {
        Map<String,BluetoothServiceListener> serviceUUIDToBluetoothServiceListenersMap = getServiceUUIDToBluetoothServiceListenersMap();
        return serviceUUIDToBluetoothServiceListenersMap.get(serviceUUID);
    }

    /**
     * Returns a set of all detected Bluetooth devices (connected and disconnected).
     *
     * @return a new set containing every detected device
     */
    public Set<BluetoothDevice> getAllDetectedBluetoothDevices() {
        Map<String,BluetoothDevice> detectedDevices = getDetectedBluetoothDevices();
        Collection<BluetoothDevice> detectedDevicesCollection = detectedDevices.values();
        return new ConcurrentSkipListSet<>(detectedDevicesCollection);
    }

    /**
     * Returns a set of all detected Bluetooth devices that are currently connected.
     *
     * @return a new set containing only connected devices
     */
    public Set<BluetoothDevice> getAllConnectedBluetoothDevices() {
        Map<String,BluetoothDevice> detectedDevices = getDetectedBluetoothDevices();
        Collection<BluetoothDevice> detectedDevicesCollection = detectedDevices.values();
        Stream<BluetoothDevice> stream = detectedDevicesCollection.stream();
        return stream.filter(BluetoothDevice::isConnected).collect(Collectors.toCollection(ConcurrentSkipListSet::new));
    }

    /**
     * Returns a set of service UUID from a Pointer based on the number of detected services.
     *
     * @param servicesPointer the pointer to the services array
     * @param servicesCount the number of services
     * @return a new set of service UUID
     */
    public Set<String> buildServiceSetFromPointer(Pointer servicesPointer, int servicesCount){
        Pointer[] pointerArray = servicesPointer.getPointerArray(0, servicesCount);
        Set<String> setOfServiceUUIDs = new ConcurrentSkipListSet<>();
        for(Pointer nextPointer: pointerArray){
            String nextServiceUUID = nextPointer.getString(0);
            setOfServiceUUIDs.add(nextServiceUUID);
        }
        return setOfServiceUUIDs;
    }

    /**
     * Starts scanning for Bluetooth Low Energy devices.
     * <p>
     * Results are delivered asynchronously through registered {@link BluetoothDeviceListener}s,
     * {@link BluetoothServiceListener}s, {@link #setCompletableFutureOnDeviceFoundEvent}, and
     * {@link Flow.Subscriber}s.
     * Call {@link #initialize()} before invoking this method.
     * </p>
     *
     * @throws Btleplug4JavaShutDownException        if the native call returns ERROR_SHUTDOWN
     * @throws Btleplug4JavaNotInitializedException  if the native call returns ERROR_NOT_INITIALIZED
     * @throws Exception                             for any other native failure
     */
    public void startScanningForBluetoothDevices() throws Exception{
        BtleplugNativeLibrary btleplugNativeLibrary = BtleplugNativeLibrary.getInstance();
        int result = btleplugNativeLibrary.blue_tooth_start_scan();
        if(result < BtleplugNativeLibrary.SUCCESS){
            Exception exception;
            switch(result){
                case BtleplugNativeLibrary.ERROR_SHUTDOWN -> exception = Btleplug4JavaShutDownException.buildBtleplug4JavaShutDownException();
                case BtleplugNativeLibrary.ERROR_NOT_INITIALIZED -> exception = Btleplug4JavaNotInitializedException.buildBtleplug4JavaNotInitializedException();
                default -> exception = new RuntimeException();
            }
            throw exception;
        }
    }

    /**
     * Stops an active Bluetooth device scan.
     *
     * @throws Btleplug4JavaShutDownException        if the native call returns ERROR_SHUTDOWN
     * @throws Btleplug4JavaNotInitializedException  if the native call returns ERROR_NOT_INITIALIZED
     * @throws Exception                             for any other native failure
     */
    public void stopScanningForBluetoothDevices() throws Exception{
        BtleplugNativeLibrary btleplugNativeLibrary = BtleplugNativeLibrary.getInstance();
        int result = btleplugNativeLibrary.blue_tooth_stop_scan();
        if(result < BtleplugNativeLibrary.SUCCESS){
            Exception exception;
            switch(result){
                case BtleplugNativeLibrary.ERROR_SHUTDOWN -> exception = Btleplug4JavaShutDownException.buildBtleplug4JavaShutDownException();
                case BtleplugNativeLibrary.ERROR_NOT_INITIALIZED -> exception = Btleplug4JavaNotInitializedException.buildBtleplug4JavaNotInitializedException();
                default ->  exception = new RuntimeException();
            }
            throw exception;
        }
    }

    /**
     * Shuts down the Bluetooth manager.
     * <p>
     * Stops any active scanning, shuts down the native runtime (waiting for it to
     * finish), and terminates the event-processing executor. Native shutdown is
     * terminal: once it completes the native library cannot be re-initialized, so
     * a new manager cannot become usable in this process after this call.
     * </p>
     * <p>
     * A native failure (for example {@code ERROR_NOT_INITIALIZED}) is logged rather
     * than thrown. This method does not currently throw; the {@code Exception} in
     * its signature is retained for API compatibility.
     * </p>
     *
     * @throws Exception retained for API compatibility; no exception is currently thrown
     */
    public void shutdown() throws Exception {
        ExecutorService executorService = getExecutorService();
        try {
            stopScanningForBluetoothDevices();
        } catch (Exception exception) {
            Logger logger = BluetoothManager.getLogger();
            logger.error(exception.getMessage(), exception);
        }
        BtleplugNativeLibrary btleplugNativeLibrary = BtleplugNativeLibrary.getInstance();

        // blue_tooth_shutdown must run on a plain FFI thread. When invoked from a
        // JNA callback (which executes on a Tokio worker thread) the native side
        // can only schedule a best-effort cleanup that may still be running while
        // the JVM tears down, which can crash the process (0xC0000005). Running it
        // on a separate daemon thread always takes the blocking path, so once this
        // method returns the native runtime is fully stopped and no worker thread
        // can fire a callback into the JVM anymore.
        AtomicInteger shutdownResult = new AtomicInteger(-100);
        Thread shutdownThread = new Thread(() -> {
            int result = btleplugNativeLibrary.blue_tooth_shutdown();
            shutdownResult.set(result);
        }, "btleplug-native-shutdown");
        shutdownThread.setDaemon(true);
        shutdownThread.start();
        try {
            shutdownThread.join(12000);
        } catch (InterruptedException interruptedException) {
            Thread.currentThread().interrupt();
        }
        int result = shutdownResult.get();
        if(result == -100){
            Logger logger = BluetoothManager.getLogger();
            logger.error("Native Bluetooth shutdown did not complete within 12 seconds; continuing with best effort.");
        } else if(result < 0){
            Logger logger = BluetoothManager.getLogger();
            logger.error("Error: BluetoothState was not initialized.");
        }

        ExecutorService executorServiceForNewDevices = getExecutorServiceForNewDevices();
        executorService.shutdownNow();
        executorServiceForNewDevices.shutdownNow();
        try {
            boolean isTerminated = executorService.awaitTermination(5, TimeUnit.SECONDS);
            boolean isNewDevicesTerminated = executorServiceForNewDevices.awaitTermination(5, TimeUnit.SECONDS);
            if(!isTerminated){
                Logger logger = BluetoothManager.getLogger();
                logger.error("Bluetooth event processor did not terminate within 5 seconds.");
            }
            if(!isNewDevicesTerminated){
                Logger logger = BluetoothManager.getLogger();
                logger.error("Bluetooth new-device processor did not terminate within 5 seconds.");
            }
        } catch (InterruptedException interruptedException) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Returns SubmissionPublisher for BluetoothEvent for the BluetoothManager.
     *
     * @return a SubmissionPublisher for the BluetoothManager
     */
    public SubmissionPublisher<BluetoothEvent> getSubmissionPublisher() {
       return submissionPublisher;
    }

    /**
     * Closes the Bluetooth manager, triggering a shutdown.
     * <p>
     * Shutdown is best effort and logs native failures instead of throwing; the
     * {@code Exception} in the signature is retained to satisfy
     * {@link AutoCloseable}.
     * </p>
     *
     * @throws Exception retained for API compatibility; no exception is currently thrown
     */
    @Override
    public void close() throws Exception {
        SubmissionPublisher<BluetoothEvent> submissionPublisher = getSubmissionPublisher();
        shutdown();
        submissionPublisher.close();
    }

    /**
     * Registers a subscriber to receive Bluetooth events.
     *
     * @param subscriber the subscriber to add
     */
    @Override
    public void subscribe(Flow.Subscriber<? super BluetoothEvent> subscriber) {
        SubmissionPublisher<BluetoothEvent> submissionPublisher = getSubmissionPublisher();
        submissionPublisher.subscribe(subscriber);
    }

}
