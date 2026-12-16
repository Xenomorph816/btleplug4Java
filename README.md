# btleplug4Java
![JDK 21+](https://img.shields.io/badge/JDK-21%2B-blue.svg)
![Rust 1.85+](https://img.shields.io/badge/Rust-1.85%2B-orange.svg)
![License](https://img.shields.io/badge/License-BSD_3--Clause-green.svg)

A Java library for Bluetooth Low Energy (BLE) communication that wraps the robust Rust [btleplug](https://github.com/btleplug/btleplug) library via JNA (Java Native Access).

## Table of Contents

* [Features](#features)
* [Architecture](#architecture)
* [Installation](#installation)
   * [Gradle](#gradle)
   * [Maven](#maven)
* [Building from Source](#building-from-source)
   * [Prerequisites](#prerequisites)
   * [Precompiled native libraries](#precompiled-native-libraries)
   * [1. Rebuild the native library (optional)](#1-rebuild-the-native-library-optional)
   * [2. Build and test the Java library](#2-build-and-test-the-java-library)
* [Quick Start Example](#quick-start-example)
* [Advanced Usage](#advanced-usage)
* [Project Structure](#project-structure)
* [Key Classes](#key-classes)
* [Troubleshooting](#troubleshooting)
   * [Unsatisfied Link Error](#unsatisfied-link-error)
   * [Platform-Specific Permissions](#platform-specific-permissions)
* [Contributing](#contributing)
   * [Development Workflow](#development-workflow)
* [Logging and Debugging](#logging-and-debugging)
* [Issues and Bug Reports](#issues-and-bug-reports)
* [License](#license)

## Features
- **Cross-Platform:** Precompiled native libraries for Windows x86-64, Linux x86-64, Linux aarch64, and macOS Apple Silicon, with other targets supported by compiling the Rust crate.
- **Asynchronous & Reactive API:** Leverages Rust's Tokio async runtime under the hood while exposing modern Java concurrency paradigms via `CompletableFuture` and Java 9 Reactive Streams (`Flow.Publisher<BluetoothEvent>`).
- **Full GATT Operations:** Device discovery, connect/disconnect, service and characteristic discovery, reads, writes (with and without response), and subscribe/unsubscribe.
- **Thread-Safe Runtime:** Device state, listeners, and pending operations are held in concurrent collections; queued events are processed on a dedicated single-thread executor, and device-found/discovery futures complete on a second executor.
- **Cache Control and Failure Tracking:** Forget a cached device by enqueuing a `BluetoothEventForgetBluetoothDevice`, and inspect per-device connection/communication failure counters (`getNumberOfFailedConnectionAttempts()`, `getNumberOfFailedCommunicationAttempts()`) when building retry logic.
- **Clean Shutdown:** `BluetoothManager` implements `AutoCloseable` and exposes `shutdown()`/`close()` to stop scanning, terminate the native runtime, and stop the event-processing executors.
- **Modular JAR:** Includes a `module-info.java` module descriptor (`btleplug4Java`) and exports the API, event, and exception packages.

## Architecture

```
┌──────────────────┐    JNA / C ABI   ┌───────────────┐    btleplug    ┌──────────┐
│   Java (JVM)     │ ◄──────────────► │  Rust FFI     │ ◄────────────► │ BLE Host │
│                  │                  │ (btleplug_4_  │                │          │
│  BluetoothMgr    │                  │  java cdylib) │                │          │
│  BluetoothDevice │                  │               │                │          │
│  Callbacks/Events│                  │  Tokio async  │                │          │
└──────────────────┘                  └───────────────┘                └──────────┘
```

- **Java layer** (`org.btleplug4Java`): High-level BLE API using JNA to call native functions
- **Rust FFI layer** (`rust-ffi/`): A `cdylib` that bridges btleplug's async Rust API to C-compatible function calls
- Communication is callback-driven: the Rust side invokes C function pointers passed by Java via a `BlueToothCallbacks` struct
- Native functions return `0` on success or a negative error code (`-1` through `-9`), which `BluetoothManager` and `BluetoothDevice` translate into the checked exceptions in `org.btleplug4Java.exception`. Failures after an operation starts are reported asynchronously via `ErrorCallBack` with a positive error code (the `ERROR_*` constants starting at `ERROR_UNKNOWN = 1` in `BtleplugNativeLibrary`, covering `1..3`, `100..106`, `200..205`, and `300..311`), an optional device ID (`null` for global/adapter errors), an optional characteristic UUID, and a message.
- The native library is loaded once by `BtleplugNativeLibrary` via JNA from the platform-specific directory on the classpath (or from `jna.library.path` / `java.library.path`)

## Installation

> **Not yet published to Maven Central.** Until the first Central release, install the current build into your local Maven repository:
>
> ```bash
> ./gradlew publishToMavenLocal
> ```

### Gradle
```Gradle
repositories {
    mavenLocal()
    mavenCentral()
}

dependencies {
    implementation 'io.github.xenomorph816:btleplug4java:0.5.3'
}
```
### Maven
`publishToMavenLocal` writes to `~/.m2/repository`, which Maven resolves automatically.

```Maven
  <!-- btleplug4Java for cross-platform bluetooth -->
  <dependency>
    <groupId>io.github.xenomorph816</groupId>
    <artifactId>btleplug4java</artifactId>
    <version>0.5.3</version>
  </dependency>
```

The artifact is a JPMS module named `btleplug4Java`; on the module path, `requires btleplug4Java;` brings in its exported API, event, and exception packages.

When the artifact is published to Maven Central, replace `mavenLocal()` with `mavenCentral()` in the Gradle snippet (Maven needs no repository change beyond its default Central configuration).

## Building from Source

### Prerequisites
- **JDK 21+**
- **Rust 1.85+** (the crate uses the Rust 2024 edition; required to compile the native library)
- **Gradle 9.6.1** (the wrapper is included, so `./gradlew` is enough)
- **Linux build dependencies:** `libdbus-1-dev`, `pkg-config`, and `libudev-dev` are required when compiling the Rust crate.

### Precompiled native libraries

btleplug4Java ships native libraries in `src/main/resources`, laid out by JNA platform name:

| Platform | Resource directory | Library file |
|----------|--------------------|--------------|
| Windows x86-64 | `win32-x86-64/` | `btleplug_4_java.dll` |
| Linux x86-64 | `linux-x86-64/` | `libbtleplug_4_java.so` |
| Linux aarch64 | `linux-aarch64/` | `libbtleplug_4_java.so` |
| macOS Apple Silicon | `darwin-aarch64/` | `libbtleplug_4_java.dylib` |

For another OS/architecture, compile the crate yourself and place the output in the matching `<os>-<arch>` directory (for example, `darwin-x86-64` or `win32-aarch64`).

### 1. Rebuild the native library (optional)

The standard Gradle build already compiles the Rust crate and copies the resulting library into the correct resources directory. You only need this step if you changed the Rust code and want to refresh the binary on its own:

```bash
./gradlew copyNativeLib
```

`copyNativeLib` depends on the `cargoBuild` task, which runs `cargo build --release` in `rust-ffi/`. If you prefer to build manually:

```bash
cd rust-ffi
cargo build --release
```

Then copy the generated library from `rust-ffi/target/release/` into the corresponding resources directory:

    Windows x86-64:      src/main/resources/win32-x86-64/btleplug_4_java.dll

    Linux x86-64:        src/main/resources/linux-x86-64/libbtleplug_4_java.so

    Linux aarch64:       src/main/resources/linux-aarch64/libbtleplug_4_java.so

    macOS Apple Silicon: src/main/resources/darwin-aarch64/libbtleplug_4_java.dylib

### 2. Build and test the Java library

```bash
./gradlew build
```

Because `processResources` depends on `copyNativeLib`, this single command compiles the Rust FFI library, copies it into the resources tree, compiles the Java sources, and runs the JUnit 6 tests. `build` also runs `jacocoTestCoverageVerification`, which enforces 90% line and 80% branch coverage.

To run only the tests after an initial build:

```bash
./gradlew test
```

## Quick Start Example
> **⚠️ Important:** If you are running this on **macOS** or **Linux**, the JVM requires explicit Bluetooth permissions. If these are not granted, the application may fail silently or crash. Please see the [Platform-Specific Permissions](#platform-specific-permissions) section before running this example.
> For packaged macOS apps, also add `NSBluetoothAlwaysUsageDescription` to `Info.plist` (and the Bluetooth sandbox entitlement when sandboxed); on Linux, make sure BlueZ is running.
```java
import org.btleplug4Java.*;
import org.btleplug4Java.events.*;

public class BleExample {
   public static void main(String[] args) throws Exception {
      // 1. Build and initialize the Bluetooth manager
      BluetoothManager bluetoothManager = BluetoothManager.buildBluetoothManager();

      // 2. Register a device listener. It is notified after the device is cached,
      //    so getDetectedBluetoothDevice() can be used inside the callback.
      BluetoothDeviceListener listener = new BluetoothDeviceListener() {
         @Override
         public void processBluetoothDeviceFoundEvent(BluetoothDeviceFoundEvent event) {
            System.out.println("Found Device: " + event.getName());
            String deviceId = event.getDeviceId();

            // Get the device instance
            BluetoothDevice device = bluetoothManager.getDetectedBluetoothDevice(deviceId);

            // Start the connection process by adding a BluetoothEventConnectToDevice to the bluetoothManagers event queue. Connection completion triggers
            // GATT discovery automatically when no connection future is set.
            if (device != null) {
                BluetoothEventConnectToDevice bluetoothEventConnectToDevice = BluetoothEventConnectToDevice.buildBluetoothEventConnectToDevice(deviceId);
                bluetoothManager.addBluetoothEvent(bluetoothEventConnectToDevice);
            }

         }

         @Override
         public void processDiscoveryComplete(BluetoothDevice bluetoothDevice) {
            System.out.println("Discovery complete for: " + bluetoothDevice.getDeviceName());
             String deviceId = bluetoothDevice.getDeviceID();
             byte[] payload = {1};
             // Write data to the device
             BluetoothDataEventWriteToCharacteristics bluetoothDataEventWriteToCharacteristics = BluetoothDataEventWriteToCharacteristics.buildBluetoothDataEventWriteToCharacteristics(deviceId,
                     "your-service-uuid-here",
                     "your-characteristic-uuid-here",
                     payload);
             bluetoothManager.addBluetoothEvent(bluetoothDataEventWriteToCharacteristics);

             // Or read data from the device
             BluetoothDataEventReadFromCharacteristics bluetoothDataEventReadFromCharacteristics = BluetoothDataEventReadFromCharacteristics.buildBluetoothDataEventReadFromCharacteristics(
                     deviceId,
                     "your-service-uuid-here",
                     "your-characteristic-uuid-here");
             bluetoothManager.addBluetoothEvent(bluetoothDataEventReadFromCharacteristics);
         }

          @Override
          public void processOnError(BluetoothEventError bluetoothEventError) {
            System.out.println("Error " + bluetoothEventError.getErrorCode()
                    + " on " + bluetoothEventError.getDeviceId() + ": "
                    + bluetoothEventError.getErrorMessage());
         }
      };

      bluetoothManager.addBluetoothDeviceListener(listener);

      // 3. Start scanning
      System.out.println("Starting scan...");
      bluetoothManager.startScanningForBluetoothDevices();

      // 4. Keep the application alive while scanning (production apps should use a robust event loop)
      Thread.sleep(10000);

      // 5. Stop scanning
      System.out.println("Stopping scan...");
      bluetoothManager.stopScanningForBluetoothDevices();

      // 6. Shut down cleanly. close() stops scanning, shuts down the native runtime,
      //    and terminates the event-processing executors. This is terminal.
      System.out.println("Shutting down Bluetooth manager...");
      bluetoothManager.close();
   }
}
```

A few behaviors the example intentionally keeps simple:

- `buildBluetoothManager()` catches and logs initialization failures. If you need to handle them, use `new BluetoothManager()` followed by `initialize()`, which throws on native or permission failures.
- Only one `BluetoothManager` can be initialized per JVM. `close()`/`shutdown()` is terminal: the native runtime cannot be re-initialized afterward, so create one manager for the process lifetime.
- `connect()`, `readCharacteristic()`, `writeDataToCharacteristic()`, and `subscribe()` start asynchronous work and return immediately. Wait for `processDiscoveryComplete` before issuing GATT operations; otherwise the characteristic map is still empty.
- The example connects to every discovered device. In practice, filter `event.getSetOfServices()` for your target service UUID (full 128-bit form) before connecting.
- Listener callbacks may run on native/JNA callback threads or the event-processing executor, so keep them short, thread-safe, and non-blocking.
- `Thread.sleep()` is only illustrative; use a latch, `CompletableFuture`, or your application's lifecycle to decide when to stop scanning.

## Advanced Usage

The Quick Start drives BLE operations by enqueuing events on `BluetoothManager`; the snippets below assume its imports and the `bluetoothManager` and discovered `BluetoothDevice` from that example. The operation examples use the same manager-level event API, while listener and characteristic-inspection examples use `BluetoothDevice` directly. `BluetoothDevice` also exposes the underlying `connect()`, `disconnect()`, `startDiscovery()`, `readCharacteristic()`, `writeDataToCharacteristic()`, `subscribe()`, and `unsubscribe()` methods directly; the manager's event loop calls those methods for you.

### Callback-Driven Data Listeners
To handle incoming data from a characteristic you are subscribed to or reading from, register a data listener:
```java
BluetoothDataListener dataListener = new BluetoothDataListener() {
    @Override
    public void processData(byte[] data, int len) {
        System.out.println("Received " + len + " bytes of data.");
    }

    @Override
    public String getCharacteristicsUUID() {
        return "your-characteristic-uuid-here";
    }
};

// `device` is the BluetoothDevice delivered to the discovery-complete callback
device.addBluetoothDataListener(dataListener);
```

`addBluetoothDataListener()` is keyed by the value returned from `getCharacteristicsUUID()`. Registering another listener for the same UUID replaces the existing one, so keep one listener per characteristic (or fan out inside it).

### Discovery and Characteristic Validation
Use the full 128-bit UUID strings reported during discovery (for example `0000180f-0000-1000-8000-00805f9b34fb`). The native layer parses complete UUIDs, so 16-bit shorthand such as `180f` is not resolved.

`readCharacteristic()`, `writeDataToCharacteristic()`, `subscribe()`, and `unsubscribe()` only act on characteristics already present in the device's discovered map. If the characteristic is missing or lacks the required property, the call logs an error and returns without throwing. Inspect the discovered characteristics after discovery completes (`processDiscoveryComplete` for `BluetoothDeviceListener`, `processOnDiscoveryComplete` for `BluetoothServiceListener`):

```java
String serviceUuid = "your-service-uuid-here";
Set<BluetoothCharacteristic> characteristics =
        device.getCharacteristicUUIDSet(serviceUuid);

if (characteristics != null) {
    for (BluetoothCharacteristic characteristic : characteristics) {
        if (characteristic.supportsRead()) {
            // device.readCharacteristic(serviceUuid, characteristic.getCharacteristicUUID());
        }
        if (characteristic.supportsWrite() || characteristic.supportsWriteWithoutResponse()) {
            // device.writeDataToCharacteristic(...);
        }
        if (characteristic.supportsNotify() || characteristic.supportsIndicate()) {
            // device.subscribe(serviceUuid, characteristic.getCharacteristicUUID());
        }
    }
}
```

Failures that occur after an operation starts (for example, the device disconnects mid-read or services have not been discovered yet) are reported asynchronously as `BluetoothEventError` (carrying a positive `BtleplugNativeLibrary.ERROR_*` error code, optional device ID, optional characteristic UUID, and message) through the manager's listeners and `Flow.Publisher`; they are not thrown from the starting method.

Device-found events are emitted when a device is first seen (to `BluetoothServiceListener`, `BluetoothDeviceListener`, the manager future, and `Flow.Publisher`) and again when a new advertised service UUID is observed on an already-cached device (to `BluetoothServiceListener` and `Flow.Publisher`); they are not re-emitted for every advertisement. The cached value returned by `BluetoothDevice.getRssi()` likewise comes from the initial discovery.

### Filtering by Service UUID
`BluetoothServiceListener` receives only devices that advertise a service UUID you care about. Register it with `addBluetoothServiceListener()`; the listener is keyed by the value returned from `getServiceUUID()` (registering a second listener for the same UUID does not replace the first). Note that this listener names its discovery callback `processOnDiscoveryComplete()`, while `BluetoothDeviceListener` uses `processDiscoveryComplete()`.

```java
BluetoothServiceListener serviceListener = new BluetoothServiceListener() {
    @Override
    public void processBluetoothDeviceFoundEvent(BluetoothDeviceFoundEvent event) {
        System.out.println("Device advertises the service: " + event.getName());
    }

    @Override
    public void processOnDiscoveryComplete(BluetoothDevice bluetoothDevice) {
        System.out.println("GATT discovery complete for: " + bluetoothDevice.getDeviceName());
    }

    @Override
    public void processOnError(BluetoothEventError bluetoothEventError) {
        System.err.println(bluetoothEventError.getErrorMessage());
    }

    @Override
    public String getServiceUUID() {
        return "your-service-uuid-here";
    }
};

bluetoothManager.addBluetoothServiceListener(serviceListener);
bluetoothManager.startScanningForBluetoothDevices();
```

### Connecting and Disconnecting
Connection requests are asynchronous. Enqueue a `BluetoothEventConnectToDevice` as in the Quick Start (or call `device.connect()` directly); both routes reach the same native connection call. If no connection future is set, a successful connection automatically starts GATT discovery, which ends in `processDiscoveryComplete` (or `processOnDiscoveryComplete` for a `BluetoothServiceListener`). If you set `setCompletableFutureOnDeviceConnectionCompleteEvent`, the manager completes that future instead of starting discovery, so call `device.startDiscovery()` yourself and wait for the discovery-complete callback before GATT operations.

```java
CompletableFuture<BluetoothEventConnectionComplete> connected = new CompletableFuture<>();
bluetoothManager.setCompletableFutureOnDeviceConnectionCompleteEvent(connected);

BluetoothEventConnectToDevice connectEvent =
        BluetoothEventConnectToDevice.buildBluetoothEventConnectToDevice(device.getDeviceID());
bluetoothManager.addBluetoothEvent(connectEvent);

connected.thenRun(() -> {
    try {
        device.startDiscovery();
    } catch (Exception exception) {
        exception.printStackTrace();
    }
});
```

Disconnection is also asynchronous. Register a disconnection future before enqueuing the disconnect event (or calling `device.disconnect()`) if you need to wait for the native confirmation:

```java
CompletableFuture<BluetoothEventDisconnectionComplete> disconnected = new CompletableFuture<>();
bluetoothManager.setCompletableFutureOnDeviceDisconnectionCompleteEvent(disconnected);

BluetoothEventDisconnectFromDevice disconnectEvent =
        BluetoothEventDisconnectFromDevice.buildBluetoothEventDisconnectFromDevice(device);
bluetoothManager.addBluetoothEvent(disconnectEvent);

disconnected.thenRun(() -> System.out.println("Disconnected"));
```

### Forgetting a Cached Device
`BluetoothManager` caches every discovered device by ID. To remove one from that cache, enqueue a `BluetoothEventForgetBluetoothDevice` (the event loop performs the removal in order with other queued work):

```java
BluetoothDevice device = bluetoothManager.getDetectedBluetoothDevice(deviceId);
if (device != null) {
    bluetoothManager.addBluetoothEvent(
            BluetoothEventForgetBluetoothDevice.buildBluetoothEventForgetBluetoothDevice(device));
}
```

Forgetting is **cache-only**: it does not disconnect the device, unsubscribe characteristics, or clear any native state. Connection, discovery, data, write, subscribe, and unsubscribe callbacks that arrive for a forgotten ID are logged as `Device not found` and dropped (error events are still fanned out to listeners). If the device is seen again by the scanner, the manager creates a new `BluetoothDevice` instance for it.

### Connection and Communication Failure Counters
Each `BluetoothDevice` tracks two counters that you can use in application-level retry policy:

```java
int connectionFailures = device.getNumberOfFailedConnectionAttempts();
int communicationFailures = device.getNumberOfFailedCommunicationAttempts();
```

The manager increments the connection counter when processing `ERROR_CONNECT_TIMEOUT`/`ERROR_CONNECT_FAILED` events (and when a queued connect command throws), and the communication counter for `ERROR_READ_FAILED`, `ERROR_WRITE_FAILED`, `ERROR_SUBSCRIBE_FAILED`, and `ERROR_UNSUBSCRIBE_FAILED` events (and when a queued read/write/subscribe/unsubscribe command throws). A successful GATT discovery resets both counters. Direct `BluetoothDevice` calls that throw synchronously are not counted by the manager. Counter updates are observability only: they do not trigger retries or alter native behavior.

### Subscribing to Notifications
Register a `BluetoothDataListener` for the characteristic, then enqueue a `BluetoothDataEventSubscribeToCharacteristics` (or call `device.subscribe()` directly). Incoming notifications are delivered to `processData()`; `unsubscribe()` removes the listener when the native side confirms success.

```java
BluetoothDataListener dataListener = new BluetoothDataListener() {
    @Override
    public void processData(byte[] data, int len) {
        System.out.println("Received " + len + " bytes of data.");
    }

    @Override
    public String getCharacteristicsUUID() {
        return "your-characteristic-uuid-here";
    }
};
device.addBluetoothDataListener(dataListener);

CompletableFuture<BluetoothDataEventSubscribeToCharacteristicsCompleted> subscribeFuture = new CompletableFuture<>();
device.addCompletableFutureOnSubscribeToCharacteristicsCompleted(
        "your-characteristic-uuid-here",
        subscribeFuture
);

BluetoothDataEventSubscribeToCharacteristics subscribeEvent =
        BluetoothDataEventSubscribeToCharacteristics.buildBluetoothDataEventSubscribeToCharacteristics(
                device.getDeviceID(),
                "your-service-uuid-here",
                "your-characteristic-uuid-here");
bluetoothManager.addBluetoothEvent(subscribeEvent);

subscribeFuture.thenAccept(event ->
        System.out.println("Subscribed: " + event.getStatus()));
```

To stop notifications, enqueue a `BluetoothDataEventUnsubscribeFromCharacteristics` with the same service and characteristic UUIDs.

### CompletableFuture (Async Operations)
`BluetoothDevice` maintains a FIFO queue of `CompletableFuture` instances per characteristic. Register the future **before** enqueuing the operation event (or calling the device method), then wait without blocking the event thread. Every operation type has a matching pair of methods:

| Operation | Add a future | Event type |
|-----------|--------------|------------|
| Read | `addCompletableFutureOnReadFromCharacteristicsCompleted` | `BluetoothDataEventReadFromCharacteristicsCompleted` |
| Write | `addCompletableFutureBluetoothDataEventWriteToCharacteristicsCompleted` | `BluetoothDataEventWriteToCharacteristicsCompleted` |
| Subscribe | `addCompletableFutureOnSubscribeToCharacteristicsCompleted` | `BluetoothDataEventSubscribeToCharacteristicsCompleted` |
| Unsubscribe | `addCompletableFutureOnUnsubscribeFromCharacteristicsCompleted` | `BluetoothDataEventUnsubscribeFromCharacteristicsCompleted` |

`BluetoothManager` also exposes settable futures for higher-level events: `setCompletableFutureOnDeviceFoundEvent`, `setCompletableFutureOnDiscoveryCompleteEvent`, `setCompletableFutureOnDeviceConnectionCompleteEvent`, and `setCompletableFutureOnDeviceDisconnectionCompleteEvent`.

These manager-level futures are single-shot and global rather than per-device: once completed they are not reset, and events from any device complete them, so check `getDeviceId()` when managing multiple devices. Setting `setCompletableFutureOnDeviceConnectionCompleteEvent` also suppresses automatic GATT discovery; see [Connecting and Disconnecting](#connecting-and-disconnecting).

For reads, the completion event also carries the payload through `getData()` and `getDataLen()`, so you can use futures instead of a `BluetoothDataListener` when a one-off read is sufficient. Note that the read event's UUID accessor is `getCharacteristicsUUID()` (plural), while the write event uses `getCharacteristicUUID()`.

```java
byte[] payload = {1};

CompletableFuture<BluetoothDataEventWriteToCharacteristicsCompleted> writeFuture = new CompletableFuture<>();
device.addCompletableFutureBluetoothDataEventWriteToCharacteristicsCompleted(
        "your-characteristic-uuid-here",
        writeFuture
);

BluetoothDataEventWriteToCharacteristics writeEvent =
        BluetoothDataEventWriteToCharacteristics.buildBluetoothDataEventWriteToCharacteristics(
                device.getDeviceID(),
                "your-service-uuid-here",
                "your-characteristic-uuid-here",
                payload);
bluetoothManager.addBluetoothEvent(writeEvent);

// Handle completion without blocking the caller
writeFuture.thenAccept(event -> {
    System.out.println("Write completed for: " + event.getCharacteristicUUID());
});
```

For a one-off read, the completion event carries the payload:

```java
CompletableFuture<BluetoothDataEventReadFromCharacteristicsCompleted> readFuture = new CompletableFuture<>();
device.addCompletableFutureOnReadFromCharacteristicsCompleted(
        "your-characteristic-uuid-here",
        readFuture
);

BluetoothDataEventReadFromCharacteristics readEvent =
        BluetoothDataEventReadFromCharacteristics.buildBluetoothDataEventReadFromCharacteristics(
                device.getDeviceID(),
                "your-service-uuid-here",
                "your-characteristic-uuid-here");
bluetoothManager.addBluetoothEvent(readEvent);

readFuture.thenAccept(event -> {
    byte[] data = event.getData();
    int len = event.getDataLen();
    System.out.println("Read " + len + " bytes");
});
```

### Write Constraints
- `len` must be between 1 and 4096 bytes and must not exceed `data.length`.
- Only one write can be in progress per device. A second `writeDataToCharacteristic()` call while `isWriteInProgress()` is `true` is ignored rather than queued; wait for the write future to complete before starting the next write.
- The native layer chooses write-with-response or write-without-response automatically from the discovered characteristic properties.
- Write-completion events carry the characteristic UUID but not the service UUID (`getServiceUUID()` is `null`, because the native write callback does not include it).

### Reactive Streams (Java 9 Flow.Publisher)
Both `BluetoothManager` and `BluetoothDevice` implement the `Flow.Publisher<BluetoothEvent>` interface. This allows you to integrate btleplug4Java into a reactive programming workflow by subscribing a `Flow.Subscriber` to receive `BluetoothEvent` instances. This is the `Flow.Publisher` overload of `subscribe()`; it is separate from the GATT `subscribe(serviceUUID, characteristicUUID)` operation shown above.

```java
device.subscribe(new Flow.Subscriber<BluetoothEvent>() {
    @Override
    public void onSubscribe(Flow.Subscription subscription) {
        subscription.request(Long.MAX_VALUE); // request all events
    }

    @Override
    public void onNext(BluetoothEvent item) {
        System.out.println("Received Event: " + item.getClass().getSimpleName());
    }

    @Override
    public void onError(Throwable throwable) {
        throwable.printStackTrace();
    }

    @Override
    public void onComplete() {
        System.out.println("Device Event Stream Completed");
    }
});
```

Event coverage differs by publisher: `BluetoothManager` publishes discovery, connection, disconnection, and error events, while `BluetoothDevice` publishes operation-completion events (read, write, subscribe, unsubscribe) for that device. Notification payloads are delivered only to `BluetoothDataListener`; they are not published as `Flow` events. Subscribers are notified asynchronously, so do not block in `onNext`.

## Project Structure

| Path | Description |
|------|-------------|
| `src/main/java/module-info.java` | JPMS module descriptor (`btleplug4Java`) |
| `src/main/java/org/btleplug4Java/` | Core Java API (`BluetoothManager`, `BluetoothDevice`, listeners, JNA bindings) |
| `src/main/java/org/btleplug4Java/events/` | Bluetooth event types (discovery, connection, read, write, subscribe, unsubscribe, errors) |
| `src/main/java/org/btleplug4Java/exception/` | Custom exceptions mapped from native error codes |
| `src/main/resources/<os>-<arch>/` | Precompiled native libraries, laid out by JNA platform name |
| `src/test/java/org/btleplug4Java/` | Unit tests using JUnit 6 (Jupiter) and Mockito; the native library is replaced with a mock |
| `src/test/resources/` | Empty test resources directory; tests that exercise native calls inject a mocked `BtleplugNativeLibrary` |
| `rust-ffi/` | Rust crate (`btleplug_4_java`) providing the native `cdylib` |
| `rust-ffi/Cargo.toml` | Rust dependencies (btleplug 0.13.5, Tokio, futures, serde_json, uuid) |
| `build.gradle` | Gradle build configuration (JNA, Gson, SLF4J, JUnit, Mockito, JaCoCo; `cargoBuild` and `copyNativeLib` tasks) |

## Key Classes

| Class | Purpose |
|-------|---------|
| `BluetoothManager` | Central manager (`Flow.Publisher`, `AutoCloseable`): initialize, scan, process events, shut down |
| `BluetoothDevice` | Represents a discovered BLE device (`Flow.Publisher`, `Comparable`): connect, discovery, read, write, subscribe |
| `BluetoothCharacteristic` | Immutable model of a GATT characteristic and its supported properties |
| `BtleplugNativeLibrary` | JNA interface mapping the native C functions and error codes |
| `BtleplugCallbacks` | JNA callback interfaces for asynchronous native events |
| `BlueToothCallbacks` | JNA `Structure` mirroring the native callback struct |
| `BluetoothServiceListener` | Listener for device-discovery and discovery-complete events filtered by service UUID (one listener per UUID) |
| `BluetoothDeviceListener` | Listener for all device-found, discovery-complete, and error events |
| `BluetoothDataListener` | Listener for characteristic data from reads and notifications; keyed by characteristic UUID (one listener per UUID) |
| `BluetoothEvent` | Base interface for all BLE events emitted by `Flow.Publisher` instances |
| `BluetoothDataEvent` | Interface for enqueued data operations; adds service and characteristic UUID accessors |
| `BluetoothEventError` | Event carrying an optional device ID (`null` for global/adapter errors), optional characteristic UUID, positive error code, and error message |
| `BluetoothEventForgetBluetoothDevice` | Queued command that removes a device from the manager's cache (no native disconnect or cleanup) |
| `BluetoothDeviceFoundEvent` | Discovery event carrying device ID, name, RSSI, and advertised service UUIDs |

## Troubleshooting
### Unsatisfied Link Error
`java.lang.UnsatisfiedLinkError` on startup means JNA could not find or load the native Rust FFI library. Check the following:

- The resource directory matches your OS and architecture: `win32-x86-64`, `linux-x86-64`, `linux-aarch64`, or `darwin-aarch64`.
- If you changed the Rust code, rebuild and copy the library with `./gradlew copyNativeLib`, then rebuild the JAR.
- To load a library from an external directory instead of the JAR, set `-Djna.library.path=/path/to/library` (or `-Djava.library.path=...`).
- On Linux, verify that the library's system dependencies are present with `ldd libbtleplug_4_java.so`.

### Platform-Specific Permissions
BLE libraries will fail silently or crash if the underlying OS hasn't granted the JVM Bluetooth permissions. This can be done by

| OS | Permission Requirement                                                                                                                                                                                                                                                                                                                                                                                                                                                                                     |
|-------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `Linux` | The JVM needs permissions to access the raw network/Bluetooth socket. Users must run the Java app as root or grant capabilities to the Java executable:`sudo setcap 'cap_net_raw,cap_net_admin+eip' $(readlink -f $(which java))` WARNING: Applying cap_net_raw and cap_net_admin to the system-wide JVM binary means any Java application run by any user on your machine will have those elevated network privileges. This security risk can be mitigated by using a localized JDK for your application. BlueZ (`bluetoothd`) must also be running and accessible over D-Bus. |
| `macOS` | The executing process (e.g., Terminal, IntelliJ IDEA, or your packaged app) must have Bluetooth permission granted in System Settings > Privacy & Security > Bluetooth. Packaged apps also need `NSBluetoothAlwaysUsageDescription` in `Info.plist`, and sandboxed apps need the `com.apple.security.device.bluetooth` entitlement. |
| `Windows` | Bluetooth must be enabled globally in Windows settings, and the host radio must support BLE. |

## Contributing
We welcome contributions from the community. Whether you are fixing a bug, adding a new GATT feature, or improving documentation, your help is always appreciated. Please remember to review our Code of Conduct before submitting a pull request.

### Development Workflow

Since this project spans both Java and Rust, you will need to ensure both environments are set up correctly.

1. **Fork and Clone:** Fork the repository and clone it to your local machine.
2. **Make Native Changes (Rust):**
    - Navigate to the `rust-ffi/` directory.
    - Run `cargo fmt` to ensure your code matches the standard Rust formatting.
    - Run `cargo clippy --all-targets -- -D warnings` to catch common mistakes and improve Rust code quality.
    - Run `cargo test` to execute the Rust unit tests.
    - Build the release binary: `cargo build --release`.
3. **Make Java Changes:**
    - Write or update JUnit 6 tests in `src/test/java/org/btleplug4Java/`.
    - Run `./gradlew build`. This compiles the Rust crate through `cargoBuild`, copies the library into the correct `src/main/resources/<os>-<arch>/` directory through `copyNativeLib`, compiles the Java sources, and runs the tests.
    - To refresh only the native binary without running the full Java build, use `./gradlew copyNativeLib`.
4. **Submit a Pull Request:** Describe your changes in detail, including why the change was made and any new features added. If AI was used to assist in the creation of the code beyond basic code completion please list the provider, model, and version used.

## Logging and Debugging

btleplug4Java uses SLF4J for Java-side logging. The library declares only `slf4j-api`, so applications must provide an SLF4J 2.x binding (for example `slf4j-simple`) at runtime. The test suite uses `slf4j-simple` as its binding.

The native library prints internal errors to standard error (`eprintln!`) and forwards relevant errors to Java through the `ErrorCallBack`, which becomes a `BluetoothEventError` delivered to registered listeners and `Flow.Subscriber` instances.

## Issues and Bug Reports

Because Bluetooth Low Energy (BLE) behaves differently across operating systems, detailed bug reports are critical. If you encounter an issue, please open an issue on GitHub and include the following information:

**Environment Details:**
* **Operating System & Version:** (e.g., Windows 11, macOS 14.1, Ubuntu 22.04)
* **JDK Version:** (e.g., OpenJDK 21.0.1)
* **Rust Version (if compiling from source):** (e.g., rustc 1.85.0)

**Issue Details:**
* **Expected Behavior:** What did you expect to happen?
* **Actual Behavior:** What actually happened? (Include full stack traces for Java `Exceptions` or Rust panics).
* **Device Info:** If the issue is related to a specific BLE device, please include the device type or model.
* **Steps to Reproduce:** Provide a minimal code snippet or a clear list of steps that reliably reproduces the problem.

Additionally, if you have questions or concerns, please feel free to post them in the repository's Discussions section.
## License

BSD 3-Clause. See [LICENSE.md](LICENSE.md) for the full text.
