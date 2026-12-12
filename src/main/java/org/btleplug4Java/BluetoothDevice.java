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

import org.btleplug4Java.events.*;
import org.btleplug4Java.exception.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * Represents a Bluetooth Low Energy device discovered during scanning.
 * <p>
 * Each device is identified by a unique device ID and a human-readable name.
 * The device tracks its connection state, associated GATT services and characteristics, and
 * registered data listeners. All operations are thread-safe.
 * </p>
 */
public class BluetoothDevice implements Flow.Publisher<BluetoothEvent>, Comparable<BluetoothDevice>{

    /** Logger instance for this class. */
    private static final Logger LOGGER = LoggerFactory.getLogger(BluetoothDevice.class);

    /**
     * Returns the logger for this class.
     *
     * @return the {@link Logger} instance
     */
    private static Logger getLogger() {
        return LOGGER;
    }

    /**
     * Factory method that creates a device with a given ID, name, and set of service UUIDs.
     *
     * @param deviceID                 the device identifier
     * @param deviceName               the human-readable device name
     * @param bluetoothServiceUUIDSet  the set of service UUIDs this device advertises
     * @return a new {@link BluetoothDevice} instance
     */
    public static BluetoothDevice buildBluetoothDevice(String deviceID, String deviceName, Set<String> bluetoothServiceUUIDSet){
        BluetoothDevice newBluetoothDevice = BluetoothDevice.buildBluetoothDevice(deviceID, deviceName);
        newBluetoothDevice.addService(bluetoothServiceUUIDSet);
        return newBluetoothDevice;
    }

    /**
     * Factory method that creates a device with a given ID and name, without any services.
     *
     * @param deviceID   the device identifier
     * @param deviceName the human-readable device name
     * @return a new {@link BluetoothDevice} instance
     */
    public static BluetoothDevice buildBluetoothDevice(String deviceID, String deviceName){
         return new BluetoothDevice(deviceID, deviceName);
    }

    /** Map of service UUIDs to their corresponding sets of characteristics. */
    private final ConcurrentSkipListMap<String, Set<BluetoothCharacteristic>> mapOfServiceUUIDToSetOfBluetoothCharacteristic = new ConcurrentSkipListMap<>();
    /** Map of characteristic UUIDs to their registered data listeners. */
    private final ConcurrentSkipListMap<String,BluetoothDataListener> mapOfCharacteristicsUUIDToBluetoothDataListener = new ConcurrentSkipListMap<>();
    /** SubmissionPublisher that exposes {@link BluetoothEvent}s published for this device. */
    private final SubmissionPublisher<BluetoothEvent> submissionPublisher = new SubmissionPublisher<>();
    /** Connection in process state flag. */
    private final AtomicBoolean atomicBooleanIsConnectionInProcess = new AtomicBoolean(false);
    /** Discovery in process state flag. */
    private final AtomicBoolean atomicBooleanIsDiscoveryInProcess = new AtomicBoolean(false);
    /** Connection state flag. */
    private final AtomicBoolean atomicBooleanIsConnected = new AtomicBoolean(false);
    /** Write-in-progress flag used to serialize write and subscribe operations. */
    private final AtomicBoolean atomicBooleanIsWriteInProgress = new AtomicBoolean(false);
    /** The signal strength of the detected device in dBm. */
    private final AtomicReference<Short> atomicReferenceRssi = new AtomicReference<>(null);
    /** The number of failed communication attempts for this device. */
    private final AtomicInteger atomicIntegerNumberOfFailedCommunicationAttempts = new AtomicInteger(0);
    /** The number of failed connection attempts for this device. */
    private final AtomicInteger atomicIntegerNumberOfFailedConnectionAttempts = new AtomicInteger(0);
    /** The device identifier. */
    private final String deviceID;

    /** The human-readable device name. */
    private final String deviceName;

    /** Map of characteristics UUID to a queue of CompletableFuture that are completed when a write-to-characteristic operation finishes. */
    private final ConcurrentSkipListMap<String, ConcurrentLinkedQueue<CompletableFuture<BluetoothDataEventWriteToCharacteristicsCompleted>>> mapOfCharacteristicsUUIDToPendingWritesQueue = new ConcurrentSkipListMap<>();
    /** Map of characteristics UUID to a queue of CompletableFuture that are completed when a read-from-characteristic operation finishes. */
    private final ConcurrentSkipListMap<String, ConcurrentLinkedQueue<CompletableFuture<BluetoothDataEventReadFromCharacteristicsCompleted>>> mapOfCharacteristicsUUIDToPendingReadQueue = new ConcurrentSkipListMap<>();
    /** Map of characteristics UUID to a queue of CompletableFuture that are completed when a subscribe-to-characteristic operation finishes. */
    private final ConcurrentSkipListMap<String, ConcurrentLinkedQueue<CompletableFuture<BluetoothDataEventSubscribeToCharacteristicsCompleted>>> mapOfCharacteristicsUUIDToPendingSubscribeQueue = new ConcurrentSkipListMap<>();
    /** Map of characteristics UUID to a queue of CompletableFuture that are completed when an unsubscribe-from-characteristic operation finishes. */
    private final ConcurrentSkipListMap<String, ConcurrentLinkedQueue<CompletableFuture<BluetoothDataEventUnsubscribeFromCharacteristicsCompleted>>> mapOfCharacteristicsUUIDToPendingUnsubscribeQueue = new ConcurrentSkipListMap<>();

    /**
     * Constructs a BluetoothDevice with the given identifier and name.
     *
     * @param deviceID   the device identifier
     * @param deviceName the human-readable device name
     */
    public BluetoothDevice(String deviceID, String deviceName) {
        this.deviceID = deviceID;
        this.deviceName = deviceName;
    }

    /**
     * Returns the device identifier.
     *
     * @return the device ID
     */
    public String getDeviceID() {
        return deviceID;
    }

    /**
     * Returns the human-readable device name.
     *
     * @return the device name
     */
    public String getDeviceName() {
        return deviceName;
    }

    /**
     * Returns the internal map of service UUIDs to their characteristic sets.
     *
     * @return the service-to-characteristics map
     */
    private Map<String, Set<BluetoothCharacteristic>> getMapOfServiceUUIDToSetOfBluetoothCharacteristic() {
        return mapOfServiceUUIDToSetOfBluetoothCharacteristic;
    }

    /**
     * Returns the internal map of characteristic UUIDs to data listeners.
     *
     * @return the characteristic-to-listener map
     */
    private Map<String, BluetoothDataListener> getMapOfCharacteristicsUUIDToBluetoothDataListener() {
        return mapOfCharacteristicsUUIDToBluetoothDataListener;
    }

    /**
     * Adds all the given service UUIDs to this device's service map.
     *
     * @param setOfServiceUUIds the service UUIDs to add
     */
    public void addService(Set<String> setOfServiceUUIds){
        for(String nextServiceUUID: setOfServiceUUIds){
            addService(nextServiceUUID);
        }
    }

    /**
     * Adds a single service UUID to this device's service map if not already present.
     *
     * @param serviceUUID the service UUID to add
     */
    public void addService(String serviceUUID){
        Map<String, Set<BluetoothCharacteristic>> mapOfServiceUUIDToSetOfCharacteristicsUUID = getMapOfServiceUUIDToSetOfBluetoothCharacteristic();
        mapOfServiceUUIDToSetOfCharacteristicsUUID.computeIfAbsent(serviceUUID, newServiceUUID -> new ConcurrentSkipListSet<>());
    }

    /**
     * Returns the set of service UUIDs known for this device (advertised or discovered).
     *
     * @return the set of service UUIDs
     */
    public Set<String> getServiceUUIDSet(){
        Map<String, Set<BluetoothCharacteristic>> mapOfServiceUUIDToSetOfCharacteristicsUUID = getMapOfServiceUUIDToSetOfBluetoothCharacteristic();
        return mapOfServiceUUIDToSetOfCharacteristicsUUID.keySet();
    }

    /**
     * Returns the set of characteristics belonging to the specified service.
     *
     * @param serviceUUID the service UUID
     * @return the set of characteristics, or {@code null} if the service is unknown
     */
    public Set<BluetoothCharacteristic> getCharacteristicUUIDSet(String serviceUUID){
        Map<String, Set<BluetoothCharacteristic>> mapOfServiceUUIDToSetOfCharacteristicsUUID = getMapOfServiceUUIDToSetOfBluetoothCharacteristic();
        return mapOfServiceUUIDToSetOfCharacteristicsUUID.get(serviceUUID);
    }

    /**
     * Returns the data listener registered for the specified characteristic UUID.
     *
     * @param characteristicUUID the characteristic UUID
     * @return the registered listener, or {@code null}
     */
    public BluetoothDataListener getBluetoothDataListener(String characteristicUUID){
        Map<String, BluetoothDataListener> mapOfCharacteristicsUUIDToBluetoothDataListener = getMapOfCharacteristicsUUIDToBluetoothDataListener();
        return mapOfCharacteristicsUUIDToBluetoothDataListener.get(characteristicUUID);
    }


    /**
     * Adds a {@link BluetoothDataListener} to this device, registered for the specified characteristic UUID.
     *
     * @param bluetoothDataListener the BluetoothDataListener to add
     */
    public void addBluetoothDataListener(BluetoothDataListener bluetoothDataListener){
        Map<String, BluetoothDataListener> mapOfCharacteristicsUUIDToBluetoothDataListener = getMapOfCharacteristicsUUIDToBluetoothDataListener();
        String characteristicsUUID =  bluetoothDataListener.getCharacteristicsUUID();
        mapOfCharacteristicsUUIDToBluetoothDataListener.put(characteristicsUUID, bluetoothDataListener);
    }

    /**
     * Adds a {@link BluetoothCharacteristic} to this device, grouped under its service UUID.
     *
     * @param bluetoothCharacteristic the characteristic to add
     */
    public void addBluetoothCharacteristic(BluetoothCharacteristic bluetoothCharacteristic){
        String serviceUUID = bluetoothCharacteristic.getServiceUUID();
        Map<String, Set<BluetoothCharacteristic>> mapOfServiceUUIDToSetOfCharacteristicsUUID = getMapOfServiceUUIDToSetOfBluetoothCharacteristic();
        mapOfServiceUUIDToSetOfCharacteristicsUUID
                .computeIfAbsent(serviceUUID, newServiceUUID -> new ConcurrentSkipListSet<>())
                .add(bluetoothCharacteristic);
    }

    /**
     * Returns a SubmissionPublisher for the Bluetooth Device.
     *
     * @return a SubmissionPublisher
     */
    private SubmissionPublisher<BluetoothEvent> getSubmissionPublisher() {
        return submissionPublisher;
    }

    /**
     * Registers a {@link Flow.Subscriber} to receive events published by this device.
     *
     * @param subscriber the subscriber to add
     */
    @Override
    public void subscribe(Flow.Subscriber<? super BluetoothEvent> subscriber) {
        SubmissionPublisher<BluetoothEvent> submissionPublisher = getSubmissionPublisher();
        submissionPublisher.subscribe(subscriber);
    }

    /**
     * Publishes the given event to all registered subscribers.
     *
     * @param bluetoothEvent the event to publish
     */
    private void publishBluetoothEvent(BluetoothEvent bluetoothEvent) {
        SubmissionPublisher<BluetoothEvent> submissionPublisher = getSubmissionPublisher();
        submissionPublisher.submit(bluetoothEvent);
    }


    /**
     * Returns map of Bluetooth characteristic UUID to a ConcurrentLinkedQueue of CompletableFutures that completes when a write operation finishes.
     *
     * @return map of Bluetooth characteristic UUID to a ConcurrentLinkedQueue of CompletableFutures that completes when a write operation finishes.
     */
    private Map<String, ConcurrentLinkedQueue<CompletableFuture<BluetoothDataEventWriteToCharacteristicsCompleted>>> getCompletableFutureBluetoothDataEventWriteToCharacteristicsCompleted() {
        return mapOfCharacteristicsUUIDToPendingWritesQueue;
    }

    /**
     * Adds a future to be completed when a write operation finishes for a Bluetooth Characteristic.
     *
     * @param bluetoothCharacteristicUUID the characteristic UUID
     * @param completableFutureOnWriteToCharacteristicsCompleted the future to complete on write
     */
    public void addCompletableFutureBluetoothDataEventWriteToCharacteristicsCompleted(String bluetoothCharacteristicUUID,CompletableFuture<BluetoothDataEventWriteToCharacteristicsCompleted> completableFutureOnWriteToCharacteristicsCompleted) {
        Map<String, ConcurrentLinkedQueue<CompletableFuture<BluetoothDataEventWriteToCharacteristicsCompleted>>> mapCompletableFutureBluetoothDataEventWriteToCharacteristicsCompleted = getCompletableFutureBluetoothDataEventWriteToCharacteristicsCompleted();
        mapCompletableFutureBluetoothDataEventWriteToCharacteristicsCompleted
            .computeIfAbsent(bluetoothCharacteristicUUID, newServiceUUID -> new ConcurrentLinkedQueue<>())
            .add(completableFutureOnWriteToCharacteristicsCompleted);
    }

    /**
     * Retrieves and removes the next pending CompletableFuture for a write operation on the specified characteristic.
     *
     * @param bluetoothCharacteristicUUID the characteristic UUID
     * @return the next pending {@link CompletableFuture}, or {@code null} if none are pending
     */
    public CompletableFuture<BluetoothDataEventWriteToCharacteristicsCompleted> getNextCompletableFutureBluetoothDataEventWriteToCharacteristicsCompleted(String bluetoothCharacteristicUUID){
        Map<String, ConcurrentLinkedQueue<CompletableFuture<BluetoothDataEventWriteToCharacteristicsCompleted>>> mapCompletableFutureBluetoothDataEventWriteToCharacteristicsCompleted = getCompletableFutureBluetoothDataEventWriteToCharacteristicsCompleted();
        ConcurrentLinkedQueue<CompletableFuture<BluetoothDataEventWriteToCharacteristicsCompleted>>  queue = mapCompletableFutureBluetoothDataEventWriteToCharacteristicsCompleted.get(bluetoothCharacteristicUUID);
        CompletableFuture<BluetoothDataEventWriteToCharacteristicsCompleted> nextFuture = null;
        if(queue != null){
            nextFuture = queue.poll();
        }
        return nextFuture;
    }

    /**
     * Returns map of Bluetooth characteristic UUID to a ConcurrentLinkedQueue of CompletableFutures that completes when a read operation finishes.
     *
     * @return map of Bluetooth characteristic UUID to a ConcurrentLinkedQueue of CompletableFutures that completes when a read operation finishes
     */
    private Map<String, ConcurrentLinkedQueue<CompletableFuture<BluetoothDataEventReadFromCharacteristicsCompleted>>> getCompletableFutureOnReadFromCharacteristicsCompleted() {
        return mapOfCharacteristicsUUIDToPendingReadQueue;
    }

    /**
     * Adds a future to be completed when a read operation finishes for a characteristic UUID.
     *
     * @param bluetoothCharacteristicUUID the characteristic UUID
     * @param completableFutureOnReadFromCharacteristicsCompleted the future to complete on read
     */
    public void addCompletableFutureOnReadFromCharacteristicsCompleted(String bluetoothCharacteristicUUID,CompletableFuture<BluetoothDataEventReadFromCharacteristicsCompleted> completableFutureOnReadFromCharacteristicsCompleted) {
        Map<String,ConcurrentLinkedQueue<CompletableFuture<BluetoothDataEventReadFromCharacteristicsCompleted>>> mapOfCompletableFutureOnReadFromCharacteristicsCompleted = getCompletableFutureOnReadFromCharacteristicsCompleted();
        mapOfCompletableFutureOnReadFromCharacteristicsCompleted
            .computeIfAbsent(bluetoothCharacteristicUUID, newServiceUUID -> new ConcurrentLinkedQueue<>())
            .add(completableFutureOnReadFromCharacteristicsCompleted);
    }

    /**
     * Retrieves and removes the next pending CompletableFuture for a read operation on the specified characteristic.
     *
     * @param bluetoothCharacteristicUUID the characteristic UUID
     * @return the next pending {@link CompletableFuture}, or {@code null} if none are pending
     */
    public CompletableFuture<BluetoothDataEventReadFromCharacteristicsCompleted> getNextCompletableFutureBluetoothDataEventReadFromCharacteristicsCompleted(String bluetoothCharacteristicUUID){
        Map<String,ConcurrentLinkedQueue<CompletableFuture<BluetoothDataEventReadFromCharacteristicsCompleted>>> mapOfCompletableFutureOnReadFromCharacteristicsCompleted = getCompletableFutureOnReadFromCharacteristicsCompleted();
        ConcurrentLinkedQueue<CompletableFuture<BluetoothDataEventReadFromCharacteristicsCompleted>> queue = mapOfCompletableFutureOnReadFromCharacteristicsCompleted.get(bluetoothCharacteristicUUID);
        CompletableFuture<BluetoothDataEventReadFromCharacteristicsCompleted> nextFuture = null;
        if(queue != null){
            nextFuture = queue.poll();
        }
        return nextFuture;
    }

    /**
     * Returns map of Bluetooth characteristic UUID to a ConcurrentLinkedQueue of CompletableFutures that completes when an unsubscribe operation finishes.
     *
     * @return map of Bluetooth characteristic UUID to a ConcurrentLinkedQueue of CompletableFutures that completes when an unsubscribe operation finishes.
     */
    private Map<String, ConcurrentLinkedQueue<CompletableFuture<BluetoothDataEventUnsubscribeFromCharacteristicsCompleted>>> getCompletableFutureOnUnsubscribeFromCharacteristicsCompleted(){
     return mapOfCharacteristicsUUIDToPendingUnsubscribeQueue;
    }

    /**
     * Adds a future to be completed when an unsubscribe operation finishes for Bluetooth characteristic.
     *
     * @param bluetoothCharacteristicUUID the characteristic UUID
     * @param completableFutureOnUnsubscribeFromCharacteristicsCompleted the future to complete on unsubscribe
     */
    public void addCompletableFutureOnUnsubscribeFromCharacteristicsCompleted(String bluetoothCharacteristicUUID,CompletableFuture<BluetoothDataEventUnsubscribeFromCharacteristicsCompleted> completableFutureOnUnsubscribeFromCharacteristicsCompleted) {
        Map<String, ConcurrentLinkedQueue<CompletableFuture<BluetoothDataEventUnsubscribeFromCharacteristicsCompleted>>> mapBluetoothCharacteristicsToUnsubscribeQueue = getCompletableFutureOnUnsubscribeFromCharacteristicsCompleted();
        mapBluetoothCharacteristicsToUnsubscribeQueue
            .computeIfAbsent(bluetoothCharacteristicUUID, newServiceUUID -> new ConcurrentLinkedQueue<>())
            .add(completableFutureOnUnsubscribeFromCharacteristicsCompleted);
    }

    /**
     * Retrieves and removes the next pending CompletableFuture for an unsubscribe operation on the specified characteristic.
     *
     * @param bluetoothCharacteristicUUID the characteristic UUID
     * @return the next pending {@link CompletableFuture}, or {@code null} if none are pending
     */
    public CompletableFuture<BluetoothDataEventUnsubscribeFromCharacteristicsCompleted> getNextCompletableFutureBluetoothDataEventUnsubscribeFromCharacteristicsCompleted(String bluetoothCharacteristicUUID){
        Map<String, ConcurrentLinkedQueue<CompletableFuture<BluetoothDataEventUnsubscribeFromCharacteristicsCompleted>>> mapBluetoothCharacteristicsToUnsubscribeQueue = getCompletableFutureOnUnsubscribeFromCharacteristicsCompleted();
        ConcurrentLinkedQueue<CompletableFuture<BluetoothDataEventUnsubscribeFromCharacteristicsCompleted>> queue = mapBluetoothCharacteristicsToUnsubscribeQueue.get(bluetoothCharacteristicUUID);
        CompletableFuture<BluetoothDataEventUnsubscribeFromCharacteristicsCompleted> nextFuture = null;
        if(queue != null){
            nextFuture = queue.poll();
        }
        return nextFuture;
    }

    /**
     * Returns map of Bluetooth characteristic UUID to a ConcurrentLinkedQueue of CompletableFutures that completes when a subscribe operation finishes.
     *
     * @return map of Bluetooth characteristic UUID to a ConcurrentLinkedQueue of CompletableFutures that completes when a subscribe operation finishes.
     */
    private Map<String, ConcurrentLinkedQueue<CompletableFuture<BluetoothDataEventSubscribeToCharacteristicsCompleted>>> getCompletableFutureOnSubscribeToCharacteristicsCompleted(){
        return mapOfCharacteristicsUUIDToPendingSubscribeQueue;
    }

    /**
     * Adds a future to be completed when a subscribe operation finishes for a Bluetooth characteristic.
     *
     * @param bluetoothCharacteristicUUID the characteristic UUID
     * @param completableFutureOnSubscribeToCharacteristicsCompleted the future to complete on subscribe
     */
    public void addCompletableFutureOnSubscribeToCharacteristicsCompleted(String bluetoothCharacteristicUUID,CompletableFuture<BluetoothDataEventSubscribeToCharacteristicsCompleted> completableFutureOnSubscribeToCharacteristicsCompleted) {
        Map<String, ConcurrentLinkedQueue<CompletableFuture<BluetoothDataEventSubscribeToCharacteristicsCompleted>>> mapBluetoothCharacteristicsToSubscribeQueue = getCompletableFutureOnSubscribeToCharacteristicsCompleted();
        mapBluetoothCharacteristicsToSubscribeQueue
            .computeIfAbsent(bluetoothCharacteristicUUID, newServiceUUID -> new ConcurrentLinkedQueue<>())
            .add(completableFutureOnSubscribeToCharacteristicsCompleted);
    }

    /**
     * Retrieves and removes the next pending CompletableFuture for a subscribe operation on the specified characteristic.
     *
     * @param bluetoothCharacteristicUUID the characteristic UUID
     * @return the next pending {@link CompletableFuture}, or {@code null} if none are pending
     */
    public CompletableFuture<BluetoothDataEventSubscribeToCharacteristicsCompleted> getNextCompletableFutureBluetoothDataEventSubscribeToCharacteristicsCompleted(String bluetoothCharacteristicUUID){
        Map<String, ConcurrentLinkedQueue<CompletableFuture<BluetoothDataEventSubscribeToCharacteristicsCompleted>>> mapBluetoothCharacteristicsToSubscribeQueue = getCompletableFutureOnSubscribeToCharacteristicsCompleted();
        ConcurrentLinkedQueue<CompletableFuture<BluetoothDataEventSubscribeToCharacteristicsCompleted>> queue = mapBluetoothCharacteristicsToSubscribeQueue.get(bluetoothCharacteristicUUID);
        CompletableFuture<BluetoothDataEventSubscribeToCharacteristicsCompleted> nextFuture = null;
        if(queue != null){
            nextFuture = queue.poll();
        }
        return nextFuture;
    }

    /**
     * Returns the atomic reference for the Received Signal Strength Indicator (in dBm) .
     *
     * @return the RSSI atomic reference
     */
    protected AtomicReference<Short> getAtomicReferenceRssi(){
        return atomicReferenceRssi;
    }

    /**
     * Returns the Connection-in-Process atomic boolean.
     *
     * @return the atomic boolean containing the connection-in-process flag
     */
    public AtomicBoolean getAtomicBooleanIsConnectionInProcess(){
        return atomicBooleanIsConnectionInProcess;
    }

    /**
     * Returns the Discovery-in-Process atomic boolean.
     *
     * @return the atomic boolean containing the discovery-in-process flag
     */
    public AtomicBoolean getAtomicBooleanIsDiscoveryInProcess(){
        return atomicBooleanIsDiscoveryInProcess;
    }
    /**
     * Returns the write-in-progress atomic boolean.
     *
     * @return the write-in-progress flag atomic boolean
     */
    protected AtomicBoolean getAtomicBooleanIsWriteInProgress(){
        return atomicBooleanIsWriteInProgress;
    }

    /**
     * Returns the connection-state atomic boolean.
     *
     * @return the connected flag atomic boolean
     */
    protected AtomicBoolean getAtomicBooleanIsConnected(){
        return atomicBooleanIsConnected;
    }

    /**
     * Returns the AtomicInteger holding the number of failed communication attempts for this device.
     *
     * @return the AtomicInteger holding the number of failed communication attempts for this device
     */
    public AtomicInteger getAtomicIntegerNumberOfFailedCommunicationAttempts(){
        return atomicIntegerNumberOfFailedCommunicationAttempts;
    }

    /**
     * Returns the AtomicInteger holding the number of failed connection attempts for this device.
     *
     * @return the AtomicInteger holding the number of failed connection attempts for this device
     */
    public AtomicInteger getAtomicIntegerNumberOfFailedConnectionAttempts(){
        return atomicIntegerNumberOfFailedConnectionAttempts;
    }

    /**
     * Returns whether this device is currently connected.
     *
     * @return {@code true} if connected, {@code false} otherwise
     */
    public boolean isConnected(){
        AtomicBoolean atomicBooleanIsConnected = getAtomicBooleanIsConnected();
        return atomicBooleanIsConnected.get();
    }

    /**
     * Marks this device as connected.
     */
    public void setConnected() {
        AtomicBoolean atomicBooleanIsConnected = getAtomicBooleanIsConnected();
        atomicBooleanIsConnected.set(true);
    }

    /**
     * Marks this device as disconnected.
     */
    public void setDisconnected() {
        AtomicBoolean atomicBooleanIsConnected = getAtomicBooleanIsConnected();
        atomicBooleanIsConnected.set(false);
    }

    /**
     * Returns whether a write operation (or subscribe/unsubscribe) is currently in progress.
     *
     * @return {@code true} if a write operation is in progress
     */
    public boolean isWriteInProgress(){
        AtomicBoolean atomicBooleanIsWriteInProgress = getAtomicBooleanIsWriteInProgress();
        return atomicBooleanIsWriteInProgress.get();
    }

    /**
     * Sets the write-in-progress flag.
     */
    public void setWriteInProgress(){
        AtomicBoolean atomicBooleanIsWriteInProgress = getAtomicBooleanIsWriteInProgress();
        atomicBooleanIsWriteInProgress.set(true);
    }

    /**
     * Clears the write-in-progress flag.
     */
    public void clearWriteInProgress(){
        AtomicBoolean atomicBooleanIsWriteInProgress = getAtomicBooleanIsWriteInProgress();
        atomicBooleanIsWriteInProgress.set(false);
    }

    /**
     * Marks this device as attempting to connect.
     */
    public void setConnectionInProcess(){
        AtomicBoolean atomicBooleanIsConnectionInProcess = getAtomicBooleanIsConnectionInProcess();
        atomicBooleanIsConnectionInProcess.set(true);
    }

    /**
     * Marks this device as not attempting to connect.
     */
    public void clearConnectionInProcess(){
        AtomicBoolean atomicBooleanIsConnectionInProcess = getAtomicBooleanIsConnectionInProcess();
        atomicBooleanIsConnectionInProcess.set(false);
    }

    /**
     * Returns whether this device is currently attempting to connect.
     *
     * @return {@code true} if the device is attempting to connect, {@code false} otherwise
     */
    public boolean isConnectionInProcess(){
        AtomicBoolean atomicBooleanIsConnectionInProcess = getAtomicBooleanIsConnectionInProcess();
        return atomicBooleanIsConnectionInProcess.get();
    }

    /**
     * Marks this device as in the process of discovering services and characteristics.
     */
    public void setDiscoveryInProcess(){
        AtomicBoolean atomicBooleanIsDiscoveryInProcess = getAtomicBooleanIsDiscoveryInProcess();
        atomicBooleanIsDiscoveryInProcess.set(true);
    }

    /**
     * Marks this device as not in the process of discovering services and characteristics.
     */
    public void clearDiscoveryInProcess(){
        AtomicBoolean atomicBooleanIsDiscoveryInProcess = getAtomicBooleanIsDiscoveryInProcess();
        atomicBooleanIsDiscoveryInProcess.set(false);
    }

    /**
     * Returns whether this device is currently in the process of discovering services and characteristics.
     *
     * @return {@code true} if the device is in the process of discovering services and characteristics, {@code false} otherwise
     */
    public boolean isDiscoveryInProcess(){
        AtomicBoolean atomicBooleanIsDiscoveryInProcess = getAtomicBooleanIsDiscoveryInProcess();
        return atomicBooleanIsDiscoveryInProcess.get();
    }

    /**
     * Sets rssi for the device.
     *
     * @param rssi the devices Received Signal Strength Indicator (in dBm)
     */
    public void setRssi(short rssi){
        AtomicReference<Short> atomicReferenceRssi = getAtomicReferenceRssi();
        atomicReferenceRssi.set(rssi);
    }

    /**
     * Returns the devices Received Signal Strength Indicator (in dBm).
     *
     * @return devices Received Signal Strength Indicator (in dBm)
     */
    public short getRssi(){
        AtomicReference<Short> atomicReferenceRssi = getAtomicReferenceRssi();
        Short rssi = atomicReferenceRssi.get();
        return rssi != null ? rssi : 0;
    }

    /**
     * increments the number of failed communication attempts for this device.
     */
    public void incrementNumberOfFailedCommunicationAttempts(){
        Logger logger = BluetoothDevice.getLogger();
        String deviceID = getDeviceID();
        String deviceName = getDeviceName();
        AtomicInteger atomicIntegerNumberOfFailedCommunicationAttempts = getAtomicIntegerNumberOfFailedCommunicationAttempts();
        int failedCommunicationAttempts = atomicIntegerNumberOfFailedCommunicationAttempts.incrementAndGet();
        String message = "Number of failed communication attempts for "+ deviceID + "(" +deviceName + "): " + failedCommunicationAttempts;
        logger.error(message);
    }

    /**
     * Returns the number of failed communication attempts for this device.
     *
     * @return number of failed communication attempts for this device
     */
    public int getNumberOfFailedCommunicationAttempts(){
        AtomicInteger atomicIntegerNumberOfFailedCommunicationAttempts = getAtomicIntegerNumberOfFailedCommunicationAttempts();
        return atomicIntegerNumberOfFailedCommunicationAttempts.get();
    }

    /**
     * resets the number of failed communication attempts for this device to 0.
     */
    public void resetNumberOfFailedCommunicationAttempts(){
        AtomicInteger atomicIntegerNumberOfFailedCommunicationAttempts = getAtomicIntegerNumberOfFailedCommunicationAttempts();
        atomicIntegerNumberOfFailedCommunicationAttempts.set(0);
    }

    /**
     * increments the number of failed connection attempts for this device.
     */
    public void incrementNumberOfFailedConnectionAttempts(){
        Logger logger = BluetoothDevice.getLogger();
        String deviceID = getDeviceID();
        String deviceName = getDeviceName();
        AtomicInteger atomicIntegerNumberOfFailedConnectionAttempts = getAtomicIntegerNumberOfFailedConnectionAttempts();
        int failedConnectionAttempts = atomicIntegerNumberOfFailedConnectionAttempts.incrementAndGet();
        String message = "Number of failed connection attempts for "+ deviceID + "(" +deviceName + "): " + failedConnectionAttempts;
        logger.error(message);
    }

    /**
     * Returns the number of failed connection attempts for this device.
     *
     * @return number of failed connection attempts for this device
     */
    public int getNumberOfFailedConnectionAttempts(){
        AtomicInteger atomicIntegerNumberOfFailedConnectionAttempts = getAtomicIntegerNumberOfFailedConnectionAttempts();
        return atomicIntegerNumberOfFailedConnectionAttempts.get();
    }

    /**
     * resets the number of failed connection attempts for this device to 0.
     */
    public void resetNumberOfFailedConnectionAttempts(){
        AtomicInteger atomicIntegerNumberOfFailedConnectionAttempts = getAtomicIntegerNumberOfFailedConnectionAttempts();
        atomicIntegerNumberOfFailedConnectionAttempts.set(0);
    }

    /**
     * Initiates a connection to this device via the native library.
     * <p>
     * The actual connection result is delivered asynchronously through the
     * {@link BtleplugCallbacks.ConnectionCallBack}.
     * </p>
     *
     * @throws Btleplug4JavaShutDownException          if the native call returns ERROR_SHUTDOWN
     * @throws Btleplug4JavaNullPointerException       if the native call returns ERROR_NULL_POINTER
     * @throws Btleplug4JavaInvalidUTF8IdException     if the native call returns ERROR_INVALID_UTF8_ID
     * @throws Btleplug4JavaNotInitializedException    if the native call returns ERROR_NOT_INITIALIZED
     * @throws Exception                               for any other native failure
     */
    public void connect() throws Exception {
        BtleplugNativeLibrary btleplugNativeLibrary =  BtleplugNativeLibrary.getInstance();
        String deviceID = getDeviceID();
        int result = btleplugNativeLibrary.blue_tooth_connect(deviceID);
        if(result < BtleplugNativeLibrary.SUCCESS){
            Exception exception;
            clearWriteInProgress();
            switch(result){
                case BtleplugNativeLibrary.ERROR_SHUTDOWN -> exception = Btleplug4JavaShutDownException.buildBtleplug4JavaShutDownException();
                case BtleplugNativeLibrary.ERROR_NULL_POINTER -> exception = Btleplug4JavaNullPointerException.buildBtleplug4JavaNullPointerException("blue_tooth_connect");
                case BtleplugNativeLibrary.ERROR_INVALID_UTF8_ID -> exception = Btleplug4JavaInvalidUTF8IdException.buildBtleplug4JavaInvalidUTF8IdException();
                case BtleplugNativeLibrary.ERROR_NOT_INITIALIZED -> exception = Btleplug4JavaNotInitializedException.buildBtleplug4JavaNotInitializedException();
                default -> exception = new RuntimeException();
            }
            throw exception;
        }
    }

    /**
     * Disconnects from this device via the native library.
     * <p>
     * On success the internal connection state is immediately set to disconnected.
     * If the native call fails, the write-in-progress flag is cleared before the
     * exception is thrown.
     * </p>
     *
     * @throws Btleplug4JavaShutDownException          if the native call returns ERROR_SHUTDOWN
     * @throws Btleplug4JavaNullPointerException       if the native call returns ERROR_NULL_POINTER
     * @throws Btleplug4JavaInvalidUTF8IdException     if the native call returns ERROR_INVALID_UTF8_ID
     * @throws Btleplug4JavaNotInitializedException    if the native call returns ERROR_NOT_INITIALIZED
     * @throws Exception                               for any other native failure
     */
    public void disconnect() throws Exception {
        BtleplugNativeLibrary btleplugNativeLibrary =  BtleplugNativeLibrary.getInstance();
        String deviceID = getDeviceID();
        int result = btleplugNativeLibrary.blue_tooth_disconnect(deviceID);
        if(result < BtleplugNativeLibrary.SUCCESS){
            clearWriteInProgress();
            Exception exception;
            switch(result){
                case BtleplugNativeLibrary.ERROR_SHUTDOWN -> exception = Btleplug4JavaShutDownException.buildBtleplug4JavaShutDownException();
                case BtleplugNativeLibrary.ERROR_NULL_POINTER -> exception = Btleplug4JavaNullPointerException.buildBtleplug4JavaNullPointerException("blue_tooth_disconnect");
                case BtleplugNativeLibrary.ERROR_INVALID_UTF8_ID -> exception = Btleplug4JavaInvalidUTF8IdException.buildBtleplug4JavaInvalidUTF8IdException();
                case BtleplugNativeLibrary.ERROR_NOT_INITIALIZED -> exception = Btleplug4JavaNotInitializedException.buildBtleplug4JavaNotInitializedException();
                default -> exception = new RuntimeException();
            }
            throw exception;
        } else {
            setDisconnected();
        }
    }

    /**
     * Starts GATT service and characteristic discovery for this device.
     * <p>
     * Results are delivered asynchronously through the
     * {@link BtleplugCallbacks.DiscoveryCallBack}.
     * </p>
     *
     * @throws Btleplug4JavaShutDownException          if the native call returns ERROR_SHUTDOWN
     * @throws Btleplug4JavaNullPointerException       if the native call returns ERROR_NULL_POINTER
     * @throws Btleplug4JavaInvalidUTF8IdException     if the native call returns ERROR_INVALID_UTF8_ID
     * @throws Btleplug4JavaNotInitializedException    if the native call returns ERROR_NOT_INITIALIZED
     * @throws Exception                               for any other native failure
     */
    public void startDiscovery() throws Exception {
        BtleplugNativeLibrary btleplugNativeLibrary = BtleplugNativeLibrary.getInstance();
        String deviceID = getDeviceID();
        int result = btleplugNativeLibrary.blue_tooth_discover_characteristics(deviceID);
        if(result < BtleplugNativeLibrary.SUCCESS){
            clearWriteInProgress();
            Exception exception;
            switch(result){
                case BtleplugNativeLibrary.ERROR_SHUTDOWN -> exception = Btleplug4JavaShutDownException.buildBtleplug4JavaShutDownException();
                case BtleplugNativeLibrary.ERROR_NULL_POINTER -> exception = Btleplug4JavaNullPointerException.buildBtleplug4JavaNullPointerException("blue_tooth_discover_characteristics");
                case BtleplugNativeLibrary.ERROR_INVALID_UTF8_ID -> exception = Btleplug4JavaInvalidUTF8IdException.buildBtleplug4JavaInvalidUTF8IdException();
                case BtleplugNativeLibrary.ERROR_NOT_INITIALIZED -> exception = Btleplug4JavaNotInitializedException.buildBtleplug4JavaNotInitializedException();
                default -> exception = new RuntimeException();
            }
            throw exception;
        }
    }

    /**
     * Reads the value of the specified characteristic.
     * <p>
     * The characteristic must support the read property. Results are delivered
     * asynchronously to the registered {@link BluetoothDataListener}.
     * If the characteristic is unknown or does not support read, the call is
     * logged and ignored.
     * </p>
     *
     * @param serviceUUID        the GATT service UUID
     * @param characteristicUUID the characteristic UUID to read
     * @throws Btleplug4JavaShutDownException          if the native call returns ERROR_SHUTDOWN
     * @throws Btleplug4JavaNullPointerException       if the native call returns ERROR_NULL_POINTER
     * @throws Btleplug4JavaInvalidUTF8IdException     if the native call returns ERROR_INVALID_UTF8_ID
     * @throws Btleplug4JavaInvalidUTF8UUIDException   if the native call returns ERROR_INVALID_UTF8_UUID
     * @throws Btleplug4JavaInvalidUUIDFormatException if the native call returns ERROR_INVALID_UUID_FORMAT
     * @throws Btleplug4JavaNotInitializedException    if the native call returns ERROR_NOT_INITIALIZED
     * @throws Exception                               for any other native failure
     */
    public void readCharacteristic(String serviceUUID, String characteristicUUID) throws Exception {
        String deviceID = getDeviceID();
        Logger logger = BluetoothDevice.getLogger();
        BluetoothCharacteristic bluetoothCharacteristic = getBluetoothCharacteristic(serviceUUID, characteristicUUID);
        if(bluetoothCharacteristic != null){
            boolean supportsRead = bluetoothCharacteristic.supportsRead();
            if(supportsRead){
                BtleplugNativeLibrary btleplugNativeLibrary = BtleplugNativeLibrary.getInstance();
                int result = btleplugNativeLibrary.blue_tooth_read_characteristic(deviceID, characteristicUUID);
                if(result < BtleplugNativeLibrary.SUCCESS){
                    clearWriteInProgress();
                    Exception exception;
                    switch(result){
                        case BtleplugNativeLibrary.ERROR_SHUTDOWN -> exception = Btleplug4JavaShutDownException.buildBtleplug4JavaShutDownException();
                        case BtleplugNativeLibrary.ERROR_NULL_POINTER -> exception = Btleplug4JavaNullPointerException.buildBtleplug4JavaNullPointerException("blue_tooth_read_characteristic");
                        case BtleplugNativeLibrary.ERROR_INVALID_UTF8_ID -> exception = Btleplug4JavaInvalidUTF8IdException.buildBtleplug4JavaInvalidUTF8IdException();
                        case BtleplugNativeLibrary.ERROR_INVALID_UTF8_UUID -> exception = Btleplug4JavaInvalidUTF8UUIDException.buildBtleplug4JavaInvalidUTF8UUIDException(characteristicUUID);
                        case BtleplugNativeLibrary.ERROR_INVALID_UUID_FORMAT -> exception = Btleplug4JavaInvalidUUIDFormatException.buildBtleplug4JavaInvalidUUIDFormatException(characteristicUUID);
                        case BtleplugNativeLibrary.ERROR_NOT_INITIALIZED -> exception = Btleplug4JavaNotInitializedException.buildBtleplug4JavaNotInitializedException();
                        default -> exception = new RuntimeException();
                    }
                    throw exception;
                }
            } else {
                logger.error("{} does not support read", characteristicUUID);
            }
        } else {
            logger.error("{} not found", characteristicUUID);
        }
    }

    /**
     * Processes data that has been explicitly read from a characteristic, received from the native callback,
     * forwards it to the registered {@link BluetoothDataListener} for the given characteristic UUID,
     * publishes a {@link BluetoothDataEventReadFromCharacteristicsCompleted} event, and completes the next
     * pending read future.
     *
     * @param characteristicsUUID the characteristic that produced the data
     * @param data                the raw byte buffer
     * @param len                 number of valid bytes in the buffer
     */
    public void processReadData(String characteristicsUUID, byte [] data, int len){
        String deviceID = getDeviceID();
        BluetoothDataListener bluetoothDataListener = getBluetoothDataListener(characteristicsUUID);
        if(bluetoothDataListener != null){
            bluetoothDataListener.processData(data, len);
        }
        BluetoothDataEventReadFromCharacteristicsCompleted bluetoothDataEventReadFromCharacteristicsCompleted = BluetoothDataEventReadFromCharacteristicsCompleted.bluetoothDataEventReadFromCharacteristicsCompleted(deviceID,characteristicsUUID,data,len);
        publishBluetoothEvent(bluetoothDataEventReadFromCharacteristicsCompleted);
        CompletableFuture<BluetoothDataEventReadFromCharacteristicsCompleted> completableFutureBluetoothDataEventReadFromCharacteristicsCompleted = getNextCompletableFutureBluetoothDataEventReadFromCharacteristicsCompleted(characteristicsUUID);
        if(completableFutureBluetoothDataEventReadFromCharacteristicsCompleted != null){
            completableFutureBluetoothDataEventReadFromCharacteristicsCompleted.complete(bluetoothDataEventReadFromCharacteristicsCompleted);
        }
    }


    /**
     * Processes data received from an active subscription/notification for a characteristic from the native callback
     * and forwards it to the registered {@link BluetoothDataListener} for the given characteristic UUID.
     *
     * @param characteristicsUUID the characteristic that produced the data
     * @param data                the raw byte buffer
     * @param len                 number of valid bytes in the buffer
     */
    public void processNotification(String characteristicsUUID, byte [] data, int len){
        BluetoothDataListener bluetoothDataListener = getBluetoothDataListener(characteristicsUUID);
        if(bluetoothDataListener != null){
            bluetoothDataListener.processData(data, len);
        }
    }

    /**
     * Writes data to the specified characteristic.
     * <p>
     * The characteristic must support the write or write-without-response property.
     * Sets the write-in-progress flag for the duration of the operation.
     * The method returns without writing, or logs with an error, if the data
     * arguments are invalid, the characteristic is unknown, the characteristic
     * does not support writes, or another write operation is already in progress.
     * </p>
     *
     * @param serviceUUID        the GATT service UUID
     * @param characteristicsUUID the characteristic UUID to write to
     * @param data               the byte array to write
     * @param len                the number of bytes to write
     * @throws Btleplug4JavaShutDownException            if the native call returns ERROR_SHUTDOWN
     * @throws Btleplug4JavaNullPointerException         if the native call returns ERROR_NULL_POINTER
     * @throws Btleplug4JavaInvalidUTF8IdException       if the native call returns ERROR_INVALID_UTF8_ID
     * @throws Btleplug4JavaInvalidUTF8UUIDException     if the native call returns ERROR_INVALID_UTF8_UUID
     * @throws Btleplug4JavaInvalidUUIDFormatException   if the native call returns ERROR_INVALID_UUID_FORMAT
     * @throws Btleplug4JavaInvalidWriteLengthException  if the native call returns ERROR_INVALID_WRITE_LEN
     * @throws Btleplug4JavaNotInitializedException      if the native call returns ERROR_NOT_INITIALIZED
     * @throws Exception                                 for any other native failure
     */
    public void writeDataToCharacteristic(String serviceUUID, String characteristicsUUID,byte[] data, int len) throws Exception {
        Logger logger = BluetoothDevice.getLogger();
        if(data == null || len < 0 || len > data.length){
            logger.error("Error: Invalid data length passed to blue_tooth_write_characteristic.");
            return;
        }
        BluetoothCharacteristic bluetoothCharacteristic = getBluetoothCharacteristic(serviceUUID, characteristicsUUID);
        if(bluetoothCharacteristic != null){
            boolean supportsWriteOrWriteWithoutReply = bluetoothCharacteristic.supportsWrite() || bluetoothCharacteristic.supportsWriteWithoutResponse();
            if(supportsWriteOrWriteWithoutReply){
                boolean writeIsNotInProgress = !isWriteInProgress();
                if(writeIsNotInProgress){
                    setWriteInProgress();
                    String deviceID = getDeviceID();
                    BtleplugNativeLibrary btleplugNativeLibrary = BtleplugNativeLibrary.getInstance();
                    int result = btleplugNativeLibrary.blue_tooth_write_characteristic(deviceID,characteristicsUUID,data,len);
                    if(result < BtleplugNativeLibrary.SUCCESS){
                        Exception exception;
                        clearWriteInProgress();
                        switch(result){
                            case BtleplugNativeLibrary.ERROR_SHUTDOWN -> exception = Btleplug4JavaShutDownException.buildBtleplug4JavaShutDownException();
                            case BtleplugNativeLibrary.ERROR_NULL_POINTER -> exception = Btleplug4JavaNullPointerException.buildBtleplug4JavaNullPointerException("blue_tooth_write_characteristic");
                            case BtleplugNativeLibrary.ERROR_INVALID_UTF8_ID -> exception = Btleplug4JavaInvalidUTF8IdException.buildBtleplug4JavaInvalidUTF8IdException();
                            case BtleplugNativeLibrary.ERROR_INVALID_UTF8_UUID -> exception = Btleplug4JavaInvalidUTF8UUIDException.buildBtleplug4JavaInvalidUTF8UUIDException(characteristicsUUID);
                            case BtleplugNativeLibrary.ERROR_INVALID_UUID_FORMAT -> exception = Btleplug4JavaInvalidUUIDFormatException.buildBtleplug4JavaInvalidUUIDFormatException(characteristicsUUID);
                            case BtleplugNativeLibrary.ERROR_INVALID_WRITE_LEN -> exception = Btleplug4JavaInvalidWriteLengthException.buildBtleplug4JavaInvalidWriteLengthException();
                            case BtleplugNativeLibrary.ERROR_NOT_INITIALIZED -> exception = Btleplug4JavaNotInitializedException.buildBtleplug4JavaNotInitializedException();
                            default -> exception = new Exception();
                        }
                        throw exception;
                    }
                }
            } else {
                logger.error("{} dose not support write or Write without reply", characteristicsUUID);
            }
        } else {
            logger.error("{} not found", characteristicsUUID);
        }
    }

    /**
     * Processes a write-complete notification from the native library and clears the
     * write-in-progress flag.
     *
     * @param characteristicsUUID the characteristic that was written to
     * @param data                the byte buffer that was written
     * @param len                 the number of bytes written
     */
    public void processWriteData(String characteristicsUUID, byte [] data, int len){
        String deviceID = getDeviceID();
        String dataWritten = new String(data, StandardCharsets.UTF_8);
        String stringBuilder = "Data written to " +
                deviceID +
                "-" +
                characteristicsUUID +
                ":" + dataWritten
                + " of length "
                + len;
        Logger logger = BluetoothDevice.getLogger();
        logger.debug(stringBuilder);
        // The native write-complete callback does not carry the service UUID.
        BluetoothDataEventWriteToCharacteristicsCompleted bluetoothDataEventWriteToCharacteristicsCompleted = BluetoothDataEventWriteToCharacteristicsCompleted.buildBluetoothDataEventWriteToCharacteristicsCompleted(deviceID, null, characteristicsUUID);
        publishBluetoothEvent(bluetoothDataEventWriteToCharacteristicsCompleted);
        CompletableFuture<BluetoothDataEventWriteToCharacteristicsCompleted> completableFutureBluetoothDataEventWriteToCharacteristicsCompleted = getNextCompletableFutureBluetoothDataEventWriteToCharacteristicsCompleted(characteristicsUUID);
        if(completableFutureBluetoothDataEventWriteToCharacteristicsCompleted != null){
            completableFutureBluetoothDataEventWriteToCharacteristicsCompleted.complete(bluetoothDataEventWriteToCharacteristicsCompleted);
        }
        clearWriteInProgress();
    }

    /**
     * Subscribes to notifications or indications for the specified characteristic.
     * <p>
     * The characteristic must support the notify or indicate property. The subscription
     * result is delivered asynchronously via
     * {@link BtleplugCallbacks.SubscribeCompleteCallBack}.
     * If the characteristic is unknown or does not support notify or indicate,
     * the call is logged and ignored. On native failure the write-in-progress
     * flag is cleared before the exception is thrown.
     * </p>
     *
     * @param serviceUUID        the GATT service UUID
     * @param characteristicsUUID the characteristic UUID to subscribe to
     * @throws Btleplug4JavaShutDownException          if the native call returns ERROR_SHUTDOWN
     * @throws Btleplug4JavaNullPointerException       if the native call returns ERROR_NULL_POINTER
     * @throws Btleplug4JavaInvalidUTF8IdException     if the native call returns ERROR_INVALID_UTF8_ID
     * @throws Btleplug4JavaInvalidUTF8UUIDException   if the native call returns ERROR_INVALID_UTF8_UUID
     * @throws Btleplug4JavaInvalidUUIDFormatException if the native call returns ERROR_INVALID_UUID_FORMAT
     * @throws Btleplug4JavaNotInitializedException    if the native call returns ERROR_NOT_INITIALIZED
     * @throws Exception                               for any other native failure
     */
    public void subscribe(String serviceUUID, String characteristicsUUID) throws Exception{
        String deviceID = getDeviceID();
        Logger logger = BluetoothDevice.getLogger();
        BluetoothCharacteristic bluetoothCharacteristic = getBluetoothCharacteristic(serviceUUID, characteristicsUUID);
        if(bluetoothCharacteristic != null){
            boolean supportsNotifyOrIndicate = bluetoothCharacteristic.supportsNotify() || bluetoothCharacteristic.supportsIndicate();
            if(supportsNotifyOrIndicate){
                setWriteInProgress();
                BtleplugNativeLibrary btleplugNativeLibrary = BtleplugNativeLibrary.getInstance();
                int result = btleplugNativeLibrary.blue_tooth_subscribe(deviceID, characteristicsUUID);
                if(result < BtleplugNativeLibrary.SUCCESS){
                    Exception exception;
                    clearWriteInProgress();
                    switch(result){
                        case BtleplugNativeLibrary.ERROR_SHUTDOWN -> exception = Btleplug4JavaShutDownException.buildBtleplug4JavaShutDownException();
                        case BtleplugNativeLibrary.ERROR_NULL_POINTER -> exception = Btleplug4JavaNullPointerException.buildBtleplug4JavaNullPointerException("blue_tooth_subscribe");
                        case BtleplugNativeLibrary.ERROR_INVALID_UTF8_ID -> exception = Btleplug4JavaInvalidUTF8IdException.buildBtleplug4JavaInvalidUTF8IdException();
                        case BtleplugNativeLibrary.ERROR_INVALID_UTF8_UUID -> exception = Btleplug4JavaInvalidUTF8UUIDException.buildBtleplug4JavaInvalidUTF8UUIDException(characteristicsUUID);
                        case BtleplugNativeLibrary.ERROR_INVALID_UUID_FORMAT -> exception = Btleplug4JavaInvalidUUIDFormatException.buildBtleplug4JavaInvalidUUIDFormatException(characteristicsUUID);
                        case BtleplugNativeLibrary.ERROR_NOT_INITIALIZED -> exception = Btleplug4JavaNotInitializedException.buildBtleplug4JavaNotInitializedException();
                        default -> exception = new RuntimeException();
                    }
                    throw exception;
                }
            } else {
                logger.error("{} dose not support subscribe.", characteristicsUUID);
            }
        } else {
            logger.error("{} not found", characteristicsUUID);
        }
    }

    /**
     * Unsubscribes from notifications or indications for the specified characteristic.
     * <p>
     * The characteristic must support the notify or indicate property. If the
     * characteristic is unknown or does not support notify or indicate, the call
     * is logged and ignored. On native failure the write-in-progress flag is
     * cleared before the exception is thrown.
     * </p>
     *
     * @param serviceUUID        the GATT service UUID
     * @param characteristicsUUID the characteristic UUID to unsubscribe from
     * @throws Btleplug4JavaShutDownException          if the native call returns ERROR_SHUTDOWN
     * @throws Btleplug4JavaNullPointerException       if the native call returns ERROR_NULL_POINTER
     * @throws Btleplug4JavaInvalidUTF8IdException     if the native call returns ERROR_INVALID_UTF8_ID
     * @throws Btleplug4JavaInvalidUTF8UUIDException   if the native call returns ERROR_INVALID_UTF8_UUID
     * @throws Btleplug4JavaInvalidUUIDFormatException if the native call returns ERROR_INVALID_UUID_FORMAT
     * @throws Btleplug4JavaNotInitializedException    if the native call returns ERROR_NOT_INITIALIZED
     * @throws Exception                               for any other native failure
     */
    public void unsubscribe(String serviceUUID, String characteristicsUUID) throws Exception{
        String deviceID = getDeviceID();
        Logger logger = BluetoothDevice.getLogger();
        BluetoothCharacteristic bluetoothCharacteristic = getBluetoothCharacteristic(serviceUUID, characteristicsUUID);
        if(bluetoothCharacteristic != null){
            boolean supportsNotifyOrIndicate = bluetoothCharacteristic.supportsNotify() || bluetoothCharacteristic.supportsIndicate();
            if(supportsNotifyOrIndicate){
                setWriteInProgress();
                BtleplugNativeLibrary btleplugNativeLibrary = BtleplugNativeLibrary.getInstance();
                int result = btleplugNativeLibrary.blue_tooth_unsubscribe(deviceID, characteristicsUUID);
                if(result < BtleplugNativeLibrary.SUCCESS){
                    clearWriteInProgress();
                    Exception exception;
                    switch(result){
                        case BtleplugNativeLibrary.ERROR_SHUTDOWN -> exception = Btleplug4JavaShutDownException.buildBtleplug4JavaShutDownException();
                        case BtleplugNativeLibrary.ERROR_NULL_POINTER -> exception = Btleplug4JavaNullPointerException.buildBtleplug4JavaNullPointerException("blue_tooth_unsubscribe");
                        case BtleplugNativeLibrary.ERROR_INVALID_UTF8_ID -> exception = Btleplug4JavaInvalidUTF8IdException.buildBtleplug4JavaInvalidUTF8IdException();
                        case BtleplugNativeLibrary.ERROR_INVALID_UTF8_UUID -> exception = Btleplug4JavaInvalidUTF8UUIDException.buildBtleplug4JavaInvalidUTF8UUIDException(characteristicsUUID);
                        case BtleplugNativeLibrary.ERROR_INVALID_UUID_FORMAT -> exception = Btleplug4JavaInvalidUUIDFormatException.buildBtleplug4JavaInvalidUUIDFormatException(characteristicsUUID);
                        case BtleplugNativeLibrary.ERROR_NOT_INITIALIZED -> exception = Btleplug4JavaNotInitializedException.buildBtleplug4JavaNotInitializedException();
                        default -> exception = new RuntimeException();
                    }
                    throw exception;
                }
            } else {
                logger.error("{} dose not support unsubscribe.", characteristicsUUID);
            }
        } else {
            logger.error("{} not found", characteristicsUUID);
        }
    }

    /**
     * Processes a subscribe-complete notification from the native library and clears the
     * write-in-progress flag.
     *
     * @param characteristicsUUID the characteristic that was subscribed to
     * @param success             {@code true} if the subscription succeeded
     */
    public void processSubscribeComplete(String characteristicsUUID, boolean success){
        String deviceID = getDeviceID();
        String stringBuilder = "Subscribe to " +
                deviceID +
                "-" +
                characteristicsUUID +
                ":" + success;
        Logger logger = BluetoothDevice.getLogger();
        logger.debug(stringBuilder);
        BluetoothDataEventSubscribeToCharacteristicsCompleted bluetoothDataEventSubscribeToCharacteristicsCompleted = BluetoothDataEventSubscribeToCharacteristicsCompleted.buildBluetoothDataEventSubscribeToCharacteristicsCompleted(deviceID,characteristicsUUID,success);
        publishBluetoothEvent(bluetoothDataEventSubscribeToCharacteristicsCompleted);
        CompletableFuture<BluetoothDataEventSubscribeToCharacteristicsCompleted> completableFutureBluetoothDataEventSubscribeToCharacteristicsCompleted = getNextCompletableFutureBluetoothDataEventSubscribeToCharacteristicsCompleted(characteristicsUUID);
        if(completableFutureBluetoothDataEventSubscribeToCharacteristicsCompleted != null){
            completableFutureBluetoothDataEventSubscribeToCharacteristicsCompleted.complete(bluetoothDataEventSubscribeToCharacteristicsCompleted);
        }
        clearWriteInProgress();
    }

    /**
     * Processes an unsubscribe-complete notification from the native library.
     * <p>
     * If the operation was successful, the registered data listener for the characteristic
     * is removed from the internal map.
     * </p>
     *
     * @param characteristicsUUID the characteristic that was unsubscribed from
     * @param success             {@code true} if the unsubscription succeeded
     */
    public void processUnsubscribeComplete(String characteristicsUUID, boolean success){
        Map<String, BluetoothDataListener> mapOfCharacteristicsUUIDToBluetoothDataListener = getMapOfCharacteristicsUUIDToBluetoothDataListener();
        BluetoothDataListener bluetoothDataListener = mapOfCharacteristicsUUIDToBluetoothDataListener.get(characteristicsUUID);
        if(bluetoothDataListener != null && success){
            mapOfCharacteristicsUUIDToBluetoothDataListener.remove(characteristicsUUID);
        }
        String deviceID = getDeviceID();
        String stringBuilder = "Unsubscribed from " +
                deviceID +
                "-" +
                characteristicsUUID +
                ":" + success;
        Logger logger = BluetoothDevice.getLogger();
        logger.debug(stringBuilder);
        BluetoothDataEventUnsubscribeFromCharacteristicsCompleted bluetoothDataEventUnsubscribeFromCharacteristicsCompleted = BluetoothDataEventUnsubscribeFromCharacteristicsCompleted.buildBluetoothDataEventUnsubscribeFromCharacteristicsCompleted(deviceID,characteristicsUUID,success);
        publishBluetoothEvent(bluetoothDataEventUnsubscribeFromCharacteristicsCompleted);
        CompletableFuture<BluetoothDataEventUnsubscribeFromCharacteristicsCompleted> completableFutureBluetoothDataEventUnsubscribeFromCharacteristicsCompleted = getNextCompletableFutureBluetoothDataEventUnsubscribeFromCharacteristicsCompleted(characteristicsUUID);
        if(completableFutureBluetoothDataEventUnsubscribeFromCharacteristicsCompleted != null){
            completableFutureBluetoothDataEventUnsubscribeFromCharacteristicsCompleted.complete(bluetoothDataEventUnsubscribeFromCharacteristicsCompleted);
        }
        clearWriteInProgress();
    }

    /**
     * Looks up a {@link BluetoothCharacteristic} by its service and characteristic UUIDs.
     *
     * @param serviceUUID        the GATT service UUID
     * @param characteristicsUUID the characteristic UUID
     * @return the matching characteristic, or {@code null} if not found
     */
    public BluetoothCharacteristic getBluetoothCharacteristic(String serviceUUID, String characteristicsUUID){
      Map<String,Set<BluetoothCharacteristic>> mapOfServiceUUIDToSetOfBluetoothCharacteristic = getMapOfServiceUUIDToSetOfBluetoothCharacteristic();
      Set<BluetoothCharacteristic> setOfBluetoothCharacteristic = mapOfServiceUUIDToSetOfBluetoothCharacteristic.get(serviceUUID);
      BluetoothCharacteristic bluetoothCharacteristic = null;
      if(setOfBluetoothCharacteristic != null){
          Stream<BluetoothCharacteristic> stream = setOfBluetoothCharacteristic.stream();
          Predicate<BluetoothCharacteristic> predicateBluetoothCharacteristicForCharacteristicsUUID = getPredicateBluetoothCharacteristicForCharacteristicsUUID(characteristicsUUID);
          bluetoothCharacteristic = stream.filter(predicateBluetoothCharacteristicForCharacteristicsUUID).findAny().orElse(null);
      }
      return bluetoothCharacteristic;
    }

    /**
     * Returns a {@link Predicate} that matches a {@link BluetoothCharacteristic} by its UUID.
     *
     * @param characteristicsUUID the characteristic UUID to match
     * @return a predicate for filtering characteristics
     */
    protected Predicate<BluetoothCharacteristic> getPredicateBluetoothCharacteristicForCharacteristicsUUID(String characteristicsUUID){
        return new Predicate<BluetoothCharacteristic>(){
            @Override
            public boolean test(BluetoothCharacteristic bluetoothCharacteristic) {
             boolean isAMatch = false;
             if(bluetoothCharacteristic != null){
                 String bluetoothCharacteristicUUID = bluetoothCharacteristic.getCharacteristicUUID();
                 isAMatch = characteristicsUUID.equals(bluetoothCharacteristicUUID);
             }
             return isAMatch;
            }
        };
    }

    /**
     * Returns a hash code computed from this device's ID and name.
     *
     * @return the hash code
     */
    @Override
    public int hashCode() {
        String deviceID = getDeviceID();
        String deviceName = getDeviceName();
        return Objects.hash(deviceID, deviceName);
    }

    /**
     * Compares this device to the specified object for equality.
     *
     * @param object the object to compare with
     * @return {@code true} if the object is a {@link BluetoothDevice} with the same ID and name
     */
    @Override
    public boolean equals(Object object) {
       boolean isEqual = false;
       if (object instanceof BluetoothDevice blueToothDevice) {
         int compareResult = compareTo(blueToothDevice);
         isEqual = compareResult == 0;
       }
       return isEqual;
    }

    /**
     * Compares this device to another by device ID, then by device name.
     *
     * @param blueToothDevice the device to compare against
     * @return {@code 0} if equal, negative if this device is less, positive if greater
     */
    @Override
    public int compareTo(BluetoothDevice blueToothDevice) {
        int compareResult = 1;
        if(blueToothDevice != null){
            String testDeviceID = blueToothDevice.getDeviceID();
            String referenceDeviceID = getDeviceID();
            compareResult = referenceDeviceID.compareTo(testDeviceID);
            if(compareResult == 0){
                String testDeviceName = blueToothDevice.getDeviceName();
                String referenceDeviceName = getDeviceName();
                compareResult = referenceDeviceName.compareTo(testDeviceName);
            }
        }
        return compareResult;
    }

}