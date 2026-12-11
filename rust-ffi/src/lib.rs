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
#![allow(clippy::not_unsafe_ptr_arg_deref)]
use btleplug::api::Peripheral as _;
use btleplug::api::{Central, CentralEvent, Manager as _, ScanFilter};
use btleplug::platform::{Manager, Peripheral};
use futures::stream::StreamExt;
use std::collections::{HashMap, HashSet};
use std::ffi::CString;
use std::os::raw::{c_char, c_uchar};
use std::ptr;
use std::sync::atomic::{AtomicBool, AtomicU64, AtomicUsize, Ordering};
use std::sync::{Mutex, MutexGuard, OnceLock, RwLock};
use std::time::Duration;
use std::time::Instant;
use tokio::runtime::Handle;
use tokio::sync::{Semaphore, watch};

// SAFETY (lifetime contract): every callback below is invoked synchronously from
// the Rust side, and all pointer arguments (id, name, data, ...) point into temporary
// Rust buffers (CString / Vec) that are dropped as soon as the callback returns.
// The C/Java side MUST copy whatever it needs during the call and MUST NOT retain
// the pointers for later use. The JNA callbacks in the Java wrapper already do this.
// Empty payloads (services list, read/write/notification data) are reported as a
// null pointer with a count/len of zero, never as a dangling pointer.
//
// The native side can be shut down once via blue_tooth_shutdown(), after which no
// new callback invocation is started (an already in-flight callback may still
// return) and no further operations are accepted. Re-initialization after
// shutdown is not supported.

// Define the C-compatible function pointer types

// Invoked when a BLE peripheral is discovered or its advertisement/properties update.
// `services` points to an array of `services_count` C-string UUIDs (or null if `services_count == 0`).
pub type DeviceFoundCallBack = extern "C" fn(
    id: *const c_char,
    name: *const c_char,
    rssi: i16,
    services: *const *const c_char,
    services_count: u32,
);

// Invoked when a peripheral's connection state changes (`connected == true` on connect, `false` on disconnect or connect failure).
pub type ConnectionCallBack = extern "C" fn(id: *const c_char, connected: bool);

// Invoked after GATT service/characteristic discovery completes with a JSON array of characteristic descriptors.
pub type DiscoveryCallBack = extern "C" fn(id: *const c_char, characteristics_json: *const c_char);

// Invoked after a characteristic write succeeds, echoing the written bytes (`data`, `len`).
pub type DataWrittenToDeviceCallback = extern "C" fn(
    id: *const c_char,
    characteristics_uuid: *const c_char,
    data: *const c_uchar,
    len: u32,
);

// Invoked when an explicit characteristic read completes with the read payload (`data`, `len`).
pub type DataReadCallBack = extern "C" fn(
    id: *const c_char,
    characteristics_uuid: *const c_char,
    data: *const c_uchar,
    len: u32,
);

// Invoked when a notification or indication arrives for a subscribed characteristic.
pub type DataReceivedCallBack = extern "C" fn(
    id: *const c_char,
    characteristics_uuid: *const c_char,
    data: *const c_uchar,
    len: u32,
);

// Invoked when subscribing to a characteristic finishes (`success == true` if enabled).
pub type SubscribeCompleteCallBack =
    extern "C" fn(id: *const c_char, characteristics_uuid: *const c_char, success: bool);

// Invoked when unsubscribing from a characteristic finishes (`success == true` if disabled).
pub type UnsubscribeCompleteCallBack =
    extern "C" fn(id: *const c_char, characteristics_uuid: *const c_char, success: bool);

// Invoked when an asynchronous operation fails. `id` is null for adapter/global
// errors and `uuid` is null when the failure is not tied to a characteristic.
// `error_code` is one of the positive `ERR_*` constants below.
pub type ErrorCallBack = extern "C" fn(
    id: *const c_char,
    uuid: *const c_char,
    error_code: u32,
    error_message: *const c_char,
);

// C-ABI callback table registered by the caller in [`blue_tooth_initialize`].
#[repr(C)]
#[derive(Copy, Clone)]
pub struct BlueToothCallbacks {
    pub on_device_found: DeviceFoundCallBack,
    pub on_connection_state: ConnectionCallBack,
    pub on_discovery_complete: DiscoveryCallBack,
    pub on_write_complete: DataWrittenToDeviceCallback,
    pub on_data_read: DataReadCallBack,
    pub on_data_received: DataReceivedCallBack,
    pub on_subscribe_complete: SubscribeCompleteCallBack,
    pub on_unsubscribe_complete: UnsubscribeCompleteCallBack,
    pub on_error: ErrorCallBack,
}

// Global native state holding the multi-threaded Tokio runtime (`None` once taken
// by [`blue_tooth_shutdown`]) and the registered FFI callbacks.
pub struct BluetoothState {
    runtime: Option<tokio::runtime::Runtime>,
    callbacks: BlueToothCallbacks,
}

impl BluetoothState {
    // Helper: a clone of the runtime handle, or None if the runtime is gone.
    fn runtime_handle(&self) -> Option<Handle> {
        self.runtime
            .as_ref()
            .map(|runtime| runtime.handle().clone())
    }
}

// Per-device subscription tracking: the set of subscribed characteristic UUIDs
// and the single active notification relay task guard (shared across all
// subscriptions on that device).
struct DeviceSubscriptionState {
    chars: HashSet<uuid::Uuid>,
    listener: Option<ListenerGuard>,
}

//Global storage for the BluetoothState (contains Tokio runtime and BlueToothCallbacks)
static BLUETOOTH_STATE: OnceLock<Mutex<BluetoothState>> = OnceLock::new();

// Helper: lock and return the global Bluetooth state, or None if never initialized.
fn lock_bluetooth_state() -> Option<MutexGuard<'static, BluetoothState>> {
    BLUETOOTH_STATE.get().map(|state| {
        state
            .lock()
            .unwrap_or_else(|poisoned| poisoned.into_inner())
    })
}

//Global storage map for detected Peripheral
static PERIPHERALS: OnceLock<RwLock<HashMap<String, Peripheral>>> = OnceLock::new();

// Device IDs with a connect attempt currently in flight. Serializes connects per
// device: BlueZ (and WinRT) return "operation already in progress" style errors
// when two GATT connects for the same peripheral overlap. Entries are released
// by a Drop guard so an aborted or panicking task cannot leak a reservation.
static PENDING_CONNECTS: OnceLock<Mutex<HashSet<String>>> = OnceLock::new();

// Global FIFO gate serializing BLE connect attempts across all devices so a
// queued device does not burn its CONNECT_ATTEMPT_TIMEOUT waiting behind an
// earlier connect in the controller/kernel.
static CONNECT_GATE: OnceLock<Semaphore> = OnceLock::new();

fn connect_gate() -> &'static Semaphore {
    CONNECT_GATE.get_or_init(|| Semaphore::new(1))
}

// True while the scan event loop is running. Guards against spawning it twice.
static SCAN_ACTIVE: AtomicBool = AtomicBool::new(false);

// Incremented each time a fresh scan loop is spawned. The loop only clears the
// cached adapter on exit if no newer loop has replaced it in the meantime.
static SCAN_GENERATION: AtomicU64 = AtomicU64::new(0);

// True between blue_tooth_start_scan and blue_tooth_stop_scan: what the caller
// asked for. A connect uses it to decide whether scanning should be resumed.
static SCAN_REQUESTED: AtomicBool = AtomicBool::new(false);

// Number of in-flight connects currently holding discovery paused. The last one
// to release restarts the scan (if the caller still wants one).
static SCAN_PAUSE_HOLDS: AtomicUsize = AtomicUsize::new(0);

// True from the moment we stop discovery for a connect / GATT discovery until the
// resume task has either restarted it or decided not to. Covers the short gap
// between the last hold being released and the debounced restart.
static SCAN_STOPPED_BY_PAUSE: AtomicBool = AtomicBool::new(false);

// Global storage to track explicit read echoes: (device_id, characteristic_uuid) -> (Instant, Vec<u8>)
type ExplicitReadMap = HashMap<(String, uuid::Uuid), (std::time::Instant, Vec<u8>)>;
static RECENT_EXPLICIT_READS: OnceLock<Mutex<ExplicitReadMap>> = OnceLock::new();

// BlueZ D-Bus signals typically arrive within 10-50ms of the read completing.
const READ_ECHO_WINDOW: Duration = Duration::from_millis(250);

// Set by blue_tooth_shutdown(). Every callback invocation is gated on this flag,
// so no new trampoline invocation starts after the Java side has torn down.
static SHUTDOWN: AtomicBool = AtomicBool::new(false);

// Device IDs of peripherals that are currently connected in this session
static CONNECTED_DEVICES: OnceLock<RwLock<HashSet<String>>> = OnceLock::new();

// Single source of truth for both subscriptions and listener tasks
static DEVICE_SUBSCRIPTIONS: OnceLock<RwLock<HashMap<String, DeviceSubscriptionState>>> =
    OnceLock::new();

// Upper bound for an explicit `blue_tooth_disconnect` call so a wedged BLE
// stack cannot hang the disconnect task indefinitely.
const DISCONNECT_TIMEOUT: Duration = Duration::from_secs(5);

/// Minimum interval between querying D-Bus `properties()` for an already-discovered device.
const PROPERTY_THROTTLE_DURATION: Duration = Duration::from_secs(5);

/// Shorter backoff used when a device was seen but its local name was not yet received (e.g. waiting on a BlueZ Scan Response packet).
const PROPERTY_RETRY_UNNAMED_DURATION: Duration = Duration::from_millis(300);

/// Tracks `(last_inspected_instant, has_valid_name)` per device identifier.
static DISCOVERY_THROTTLE: OnceLock<RwLock<HashMap<String, (Instant, bool)>>> = OnceLock::new();

// Standardized error codes for FFI returns.
//
// These are ABI: never renumber an existing code. Negative values are returned
// synchronously by the entry points (and map to the checked exceptions in the
// Java wrapper); positive values are reported asynchronously through
// `on_error` and stay distinct from the negative synchronous codes.
//
// Ranges:
//   -9..-1  synchronous entry-point failures
//    1..3   general / asynchronous operation failures
//  100..106 Bluetooth adapter and scan failures
//  200..205 Bluetooth connection failures
//  300..311 Bluetooth GATT failures
pub const SUCCESS: i32 = 0;
pub const ERR_NOT_INITIALIZED: i32 = -1;
pub const ERR_ALREADY_INITIALIZED: i32 = -2;
pub const ERR_NULL_POINTER: i32 = -3;
pub const ERR_INVALID_UTF8_ID: i32 = -4;
pub const ERR_INVALID_UTF8_UUID: i32 = -5;
pub const ERR_INVALID_UUID_FORMAT: i32 = -6;
pub const ERR_SHUTDOWN: i32 = -7;
pub const ERR_INVALID_WRITE_LEN: i32 = -8;
pub const ERR_TOKIO_RUNTIME: i32 = -9;

// Standardized general error codes
pub const ERR_UNKNOWN: i32 = 1;
pub const ERR_PERMISSION_DENIED: i32 = 2;
pub const ERR_RUNTIME_INIT_FAILED: i32 = 3;

// Standardized bluetooth Adapter and scan error codes
pub const ERR_BLE_STACK_UNAVAILABLE: i32 = 100;
pub const ERR_NO_ADAPTER: i32 = 101;
pub const ERR_SCAN_START_FAILED: i32 = 102;
pub const ERR_SCAN_STOP_FAILED: i32 = 103;
pub const ERR_SCAN_RESUME_FAILED: i32 = 104;
// Informational: stopping a scan that is not running already matches the desired
// end state. The callback is still emitted for callers that want to observe it.
pub const ERR_NO_ACTIVE_SCAN: i32 = 105;
pub const ERR_SCAN_ENDED_UNEXPECTEDLY: i32 = 106;

// Standardized bluetooth connection error codes
pub const ERR_DEVICE_NOT_FOUND: i32 = 200;
pub const ERR_CONNECT_IN_PROGRESS: i32 = 201;
pub const ERR_CONNECT_TIMEOUT: i32 = 202;
pub const ERR_CONNECT_FAILED: i32 = 203;
pub const ERR_DISCONNECT_FAILED: i32 = 204;
pub const ERR_NOT_CONNECTED: i32 = 205;

// Standardized bluetooth GATT error codes
pub const ERR_DISCOVERY_FAILED: i32 = 300;
pub const ERR_SERVICES_NOT_DISCOVERED: i32 = 301;
pub const ERR_CHARACTERISTIC_NOT_FOUND: i32 = 302;
pub const ERR_NOT_READABLE: i32 = 303;
pub const ERR_NOT_WRITABLE: i32 = 304;
pub const ERR_NOT_SUBSCRIBABLE: i32 = 305;
pub const ERR_READ_FAILED: i32 = 306;
pub const ERR_WRITE_FAILED: i32 = 307;
pub const ERR_SUBSCRIBE_FAILED: i32 = 308;
pub const ERR_UNSUBSCRIBE_FAILED: i32 = 309;
pub const ERR_NOTIFICATION_LISTENER_FAILED: i32 = 310;
pub const ERR_NOTIFICATION_STREAM_ENDED: i32 = 311;

// Cached adapter, so stop_scan / restart targets the same adapter that owns the event loop.
static ADAPTER: OnceLock<RwLock<Option<btleplug::platform::Adapter>>> = OnceLock::new();

// Handle of the running scan event loop task, used to abort it during shutdown
// so no device event can be delivered while the JVM is tearing down.
static SCAN_LOOP_TASK: OnceLock<RwLock<Option<tokio::task::JoinHandle<()>>>> = OnceLock::new();

// Helper: get a peripheral from the cache by device ID.
fn get_cached_peripheral(device_id: &str) -> Option<Peripheral> {
    PERIPHERALS.get().and_then(|cache| {
        cache
            .read()
            .ok()
            .and_then(|lock| lock.get(device_id).cloned())
    })
}

// Records `device_id` as connected in this session so shutdown knows to disconnect it.
fn mark_device_connected(device_id: &str) {
    let set = CONNECTED_DEVICES.get_or_init(|| RwLock::new(HashSet::new()));
    if let Ok(mut lock) = set.write() {
        lock.insert(device_id.to_string());
    }
}

// Removes `device_id` from the session's connected-device set.
fn mark_device_disconnected(device_id: &str) {
    if let Some(set) = CONNECTED_DEVICES.get()
        && let Ok(mut lock) = set.write()
    {
        lock.remove(device_id);
    }
}

// Drains and returns all device IDs recorded as connected in this session.
fn take_connected_devices() -> HashSet<String> {
    let Some(set) = CONNECTED_DEVICES.get() else {
        return HashSet::new();
    };
    let mut lock = set.write().unwrap_or_else(|poisoned| poisoned.into_inner());
    lock.drain().collect()
}

// Synchronous rollback when peripheral.notifications().await fails during setup.
// Does NOT send cancellation or await task handles, avoiding self-await deadlocks.
fn rollback_subscription_listener(device_id: &str, char_uuid: uuid::Uuid, generation: u64) {
    let Some(map) = DEVICE_SUBSCRIPTIONS.get() else {
        return;
    };
    let mut lock = map.write().unwrap_or_else(|p| p.into_inner());
    if let Some(entry) = lock.get_mut(device_id) {
        entry.chars.remove(&char_uuid);
        if let Some(ref guard) = entry.listener
            && guard.generation == generation
        {
            entry.listener = None;
        }
        if entry.chars.is_empty() && entry.listener.is_none() {
            lock.remove(device_id);
        }
    }
}

// Determines whether `peripheral.properties().await` should be queried over D-Bus.
fn should_inspect_properties(id_str: &str, is_new_discovery: bool) -> bool {
    if is_new_discovery {
        return true;
    }
    let throttle_cache = DISCOVERY_THROTTLE.get_or_init(|| RwLock::new(HashMap::new()));
    let Ok(read_lock) = throttle_cache.read() else {
        return true;
    };
    if let Some(&(last_time, has_valid_name)) = read_lock.get(id_str) {
        let required_delay = if has_valid_name {
            PROPERTY_THROTTLE_DURATION
        } else {
            PROPERTY_RETRY_UNNAMED_DURATION
        };
        last_time.elapsed() >= required_delay
    } else {
        true
    }
}

// Records the timestamp and naming status after querying properties.
fn record_inspected_properties(id_str: &str, has_valid_name: bool) {
    let throttle_cache = DISCOVERY_THROTTLE.get_or_init(|| RwLock::new(HashMap::new()));
    if let Ok(mut write_lock) = throttle_cache.write() {
        write_lock.insert(id_str.to_string(), (Instant::now(), has_valid_name));
    }
}

// Clears the discovery throttle map when scanning stops.
fn clear_discovery_throttle() {
    if let Some(throttle_cache) = DISCOVERY_THROTTLE.get() {
        if let Ok(mut write_lock) = throttle_cache.write() {
            write_lock.clear();
        }
    }
}

// RAII reservation for a per-device connect attempt. Dropping it (success,
// failure, early return or task abort) releases the device for a later attempt.
struct ConnectReservation {
    device_id: String,
}

impl ConnectReservation {
    // Returns None if another connect for the same device is already in flight.
    fn acquire(device_id: &str) -> Option<Self> {
        let pending = PENDING_CONNECTS.get_or_init(|| Mutex::new(HashSet::new()));
        let mut set = pending
            .lock()
            .unwrap_or_else(|poisoned| poisoned.into_inner());
        if !set.insert(device_id.to_string()) {
            return None;
        }
        Some(Self {
            device_id: device_id.to_string(),
        })
    }
}

impl Drop for ConnectReservation {
    fn drop(&mut self) {
        if let Some(pending) = PENDING_CONNECTS.get() {
            let mut set = pending
                .lock()
                .unwrap_or_else(|poisoned| poisoned.into_inner());
            set.remove(&self.device_id);
        }
    }
}

// Abort the scan event loop task (if any) and drop the stored handle. Safe to
// call from any thread; the loop is cancelled at its next await point. Blocks on
// the write lock rather than skipping on contention (try_write): the lock is
// only ever touched briefly and never held across an await, so this completes
// promptly -- and guarantees the old loop's handle is actually aborted instead
// of being left to run into the teardown.
fn abort_scan_loop() {
    let Some(handle_cache) = SCAN_LOOP_TASK.get() else {
        return;
    };
    let mut write_lock = handle_cache
        .write()
        .unwrap_or_else(|poisoned| poisoned.into_inner());
    if let Some(handle) = write_lock.take() {
        handle.abort();
    }
}

// Safe upper bound for a single GATT write payload. The ATT protocol allows up
// to 512 bytes; this generous cap only serves to bound the from_raw_parts read
// against a corrupted/overlapping `len` argument from the C/Java side.
const MAX_WRITE_LEN: usize = 4096;

// Connect hardening. BlueZ commonly reports transient EALREADY / timeout errors
// while a previous (possibly stale, system-wide) link is still being torn down,
// so retry a few times and explicitly disconnect between attempts. The attempt
// timeout bounds a wedged D-Bus connect call so the per-device reservation
// cannot be held forever. Every failure path -- including non-retryable errors --
// finishes with an explicit bounded disconnect (`clear_stale_link`), so a
// timed-out or abandoned connect cannot leave a half-open stack-held link behind
// and block every later reconnect.
const CONNECT_MAX_ATTEMPTS: u32 = 3;
const CONNECT_ATTEMPT_TIMEOUT: Duration = Duration::from_secs(30);
const CONNECT_CLEANUP_TIMEOUT: Duration = Duration::from_secs(3);
const CONNECT_RETRY_DELAY: Duration = Duration::from_millis(500);

// Errors that will not become transient by retrying.
fn is_retryable_connect_error(error: &btleplug::Error) -> bool {
    !matches!(
        error,
        btleplug::Error::DeviceNotFound
            | btleplug::Error::NoAdapterAvailable
            | btleplug::Error::NotSupported(_)
            | btleplug::Error::PermissionDenied
            | btleplug::Error::InvalidBDAddr(_)
    )
}

// Maps a btleplug error to the standardized asynchronous error code for the
// operation that produced it. `fallback` is the operation's own *_FAILED code,
// used for errors that have no more specific classification.
fn classify(error: &btleplug::Error, fallback: i32) -> i32 {
    match error {
        btleplug::Error::PermissionDenied => ERR_PERMISSION_DENIED,
        btleplug::Error::NoAdapterAvailable => ERR_NO_ADAPTER,
        btleplug::Error::DeviceNotFound => ERR_DEVICE_NOT_FOUND,
        btleplug::Error::NotConnected => ERR_NOT_CONNECTED,
        _ => fallback,
    }
}

// Connects to `peripheral` with up to `CONNECT_MAX_ATTEMPTS` tries, bounding
// each attempt by `CONNECT_ATTEMPT_TIMEOUT`, clearing any stale link after each
// failure, and backing off linearly (`CONNECT_RETRY_DELAY * attempt`) between
// retryable failures. Returns the standardized error code alongside the message
// so the caller can forward both to `on_error`: by the time the connect fails
// the btleplug error value is gone.
async fn connect_with_retries(peripheral: &Peripheral) -> Result<(), (i32, String)> {
    let mut last_error: Option<(i32, String)> = None;

    for attempt in 1..=CONNECT_MAX_ATTEMPTS {
        match tokio::time::timeout(CONNECT_ATTEMPT_TIMEOUT, peripheral.connect()).await {
            Ok(Ok(())) => return Ok(()),
            Ok(Err(error)) => {
                last_error = Some((
                    classify(&error, ERR_CONNECT_FAILED),
                    format!("Failed to connect: {}", error),
                ));
                if !is_retryable_connect_error(&error) {
                    // Even a non-retryable failure must finish by clearing any
                    // half-open link (see `clear_stale_link`), or the abandoned
                    // connect state blocks every later reconnect.
                    clear_stale_link(peripheral).await;
                    return Err(last_error.unwrap());
                }
            }
            Err(_) => {
                last_error = Some((
                    ERR_CONNECT_TIMEOUT,
                    format!(
                        "Failed to connect: timed out after {} seconds",
                        CONNECT_ATTEMPT_TIMEOUT.as_secs()
                    ),
                ));
            }
        }

        clear_stale_link(peripheral).await;

        if attempt < CONNECT_MAX_ATTEMPTS {
            tokio::time::sleep(CONNECT_RETRY_DELAY * attempt).await;
        }
    }

    Err(last_error.unwrap_or_else(|| (ERR_CONNECT_FAILED, "Failed to connect".to_string())))
}

// Clear the half-open/stale link after a failed connect attempt. On BlueZ this
// also tears down a connection retained by the bluetoothd daemon from a previous
// process, which is what blocks reconnection after a restart. Every failure path
// of `connect_with_retries` must finish here -- including non-retryable errors:
// an abandoned or late-completing connect operation can leave the stack holding
// the link with nobody tracking it, and the next connect then collides with it
// until a supervision timeout finally clears it. Bounded by
// CONNECT_CLEANUP_TIMEOUT so a wedged disconnect cannot hold up the sequence.
async fn clear_stale_link(peripheral: &Peripheral) {
    let _ = tokio::time::timeout(CONNECT_CLEANUP_TIMEOUT, peripheral.disconnect()).await;
}

// Give the controller a moment to actually stop scanning before the connect
// request goes out. Tune (or remove) after testing on the target hardware.
const SCAN_SETTLE_DELAY: Duration = Duration::from_millis(250);

// After the last hold is released, wait this long before restarting discovery.
// A successful connect is normally followed within milliseconds by GATT service
// discovery (which takes its own hold); the delay keeps the scan from restarting
// in between and overlapping that discovery.
const SCAN_RESUME_DELAY: Duration = Duration::from_millis(1500);

// BlueZ, notably on a Raspberry Pi where Wi-Fi and Bluetooth share one radio,
// connects slowly or not at all, and resolves GATT services slowly, while LE
// discovery is running. A connect, and the GATT service discovery that follows it,
// each hold a `ScanPauseGuard` for their whole duration; the scan is stopped when
// the first guard is taken and restarted (after `SCAN_RESUME_DELAY`) once the last
// one is dropped. Because the release lives in `Drop`, it also runs if the task
// panics or is aborted, so scanning can never be left paused for good.
struct ScanPauseGuard {
    callbacks: BlueToothCallbacks,
}

impl Drop for ScanPauseGuard {
    fn drop(&mut self) {
        if SCAN_PAUSE_HOLDS.fetch_sub(1, Ordering::SeqCst) == 1 {
            // Drop cannot await, so hand the restart to the runtime.
            let callbacks = self.callbacks;
            if let Ok(handle) = Handle::try_current() {
                handle.spawn(async move { resume_scan(&callbacks).await });
            }
        }
    }
}

// Call from inside a spawned task. Returns `None` (and does nothing) when the
// caller has not asked for a scan, or there is no adapter to pause.
async fn pause_scan(callbacks: &BlueToothCallbacks) -> Option<ScanPauseGuard> {
    if !SCAN_REQUESTED.load(Ordering::SeqCst) {
        return None;
    }
    let adapter = ADAPTER
        .get()
        .and_then(|cache| cache.read().ok())
        .and_then(|lock| lock.clone())?;
    // Take the hold before any await so cancellation still releases it.
    let first = SCAN_PAUSE_HOLDS.fetch_add(1, Ordering::SeqCst) == 0;
    let guard = ScanPauseGuard {
        callbacks: *callbacks,
    };
    // If a previous hold already stopped the scan and its restart has not run yet,
    // there is nothing to stop.
    if first && !SCAN_STOPPED_BY_PAUSE.swap(true, Ordering::SeqCst) {
        let _ = tokio::time::timeout(CONNECT_CLEANUP_TIMEOUT, adapter.stop_scan()).await;
        tokio::time::sleep(SCAN_SETTLE_DELAY).await;
    }
    Some(guard)
}

// Waits `SCAN_RESUME_DELAY` after the last `ScanPauseGuard` is released and
// restarts unfiltered scanning if no new pause hold was taken, the caller has
// not stopped scanning, and shutdown has not begun.
async fn resume_scan(callbacks: &BlueToothCallbacks) {
    tokio::time::sleep(SCAN_RESUME_DELAY).await;
    // Another connect / discovery took a hold in the meantime: it will restart.
    if SCAN_PAUSE_HOLDS.load(Ordering::SeqCst) != 0 {
        return;
    }
    // Already handled by an earlier resume task.
    if !SCAN_STOPPED_BY_PAUSE.swap(false, Ordering::SeqCst) {
        return;
    }
    // The caller called stop_scan meanwhile, or the library is shutting down.
    if SHUTDOWN.load(Ordering::SeqCst) || !SCAN_REQUESTED.load(Ordering::SeqCst) {
        return;
    }
    let adapter = ADAPTER
        .get()
        .and_then(|cache| cache.read().ok())
        .and_then(|lock| lock.clone());
    if let Some(adapter) = adapter
        && let Err(e) = adapter.start_scan(ScanFilter::default()).await
    {
        fire_error(
            callbacks,
            classify(&e, ERR_SCAN_RESUME_FAILED),
            &format!("Failed to resume scan: {}", e),
        );
    }
}

// Helper: convert a Rust string into a [`CString`], returning `Err(())` if it contains an interior NUL byte.
fn cstring(s: &str) -> Result<CString, ()> {
    CString::new(s).map_err(|_| ())
}

// Helper: return a null pointer instead of [`Vec`]'s dangling non-null pointer
// for empty slices. The Java side checks `count`/`len` and treats a null
// pointer as "no data", so this keeps empty vectors from being dereferenced.
fn ptr_or_null<T>(slice: &[T]) -> *const T {
    if slice.is_empty() {
        ptr::null()
    } else {
        slice.as_ptr()
    }
}

// Helper: invoke a callback, skipping it entirely once shutdown has begun.
fn fire<F: FnOnce(&BlueToothCallbacks)>(callbacks: &BlueToothCallbacks, f: F) {
    if !SHUTDOWN.load(Ordering::SeqCst) {
        f(callbacks);
    }
}

// Helper: make a message safe for the C string boundary by removing interior
// NUL bytes (the scan path already does this for device names). Without this a
// single NUL would make `CString::new` fail and drop the whole error callback,
// including its code.
fn sanitize_message(msg: &str) -> String {
    if msg.contains('\0') {
        msg.replace('\0', "")
    } else {
        msg.to_string()
    }
}

// Helper: fire an error callback (global error, no device ID).
fn fire_error(callbacks: &BlueToothCallbacks, error_code: i32, msg: &str) {
    let msg = sanitize_message(msg);
    if let Ok(c_err) = cstring(&msg) {
        fire(callbacks, |cb| {
            (cb.on_error)(ptr::null(), ptr::null(), error_code as u32, c_err.as_ptr())
        });
    }
}

// Helper: fire an error callback with a device ID and, when the failure is tied
// to one, the characteristic UUID.
fn fire_error_for_device(
    callbacks: &BlueToothCallbacks,
    device_id: &str,
    error_code: i32,
    char_uuid: Option<&uuid::Uuid>,
    msg: &str,
) {
    let msg = sanitize_message(msg);
    let uuid_string = char_uuid.map(uuid::Uuid::to_string);
    let (Ok(c_id), Ok(c_err)) = (cstring(device_id), cstring(&msg)) else {
        return;
    };
    let c_uuid = uuid_string.as_deref().and_then(|value| cstring(value).ok());
    fire(callbacks, |cb| {
        (cb.on_error)(
            c_id.as_ptr(),
            c_uuid.as_ref().map_or(ptr::null(), |value| value.as_ptr()),
            error_code as u32,
            c_err.as_ptr(),
        )
    });
}

// Tears down any running notification relay and marks the device disconnected.
// Idempotent: safe to call multiple times or from multiple paths concurrently.
async fn cleanup_device_state(device_id: &str) {
    teardown_listener(device_id).await;
    mark_device_disconnected(device_id);
    if let Some(throttle_cache) = DISCOVERY_THROTTLE.get() {
        if let Ok(mut write_lock) = throttle_cache.write() {
            write_lock.remove(device_id);
        }
    }
}

// Records the payload of an explicit `peripheral.read()` so `relay_notifications`
// can suppress the duplicate D-Bus `PropertiesChanged` echo that BlueZ emits on
// read completion, while pruning entries older than 2 seconds.
fn record_explicit_read(device_id: &str, char_uuid: uuid::Uuid, payload: &[u8]) {
    let map = RECENT_EXPLICIT_READS.get_or_init(|| Mutex::new(HashMap::new()));
    if let Ok(mut lock) = map.lock() {
        let now = std::time::Instant::now();
        // Prune stale entries
        lock.retain(|_, (time, _)| now.duration_since(*time) < Duration::from_secs(2));
        lock.insert((device_id.to_string(), char_uuid), (now, payload.to_vec()));
    }
}

// Returns `true` (and consumes the recorded read) if `payload` matches an
// explicit read for `(device_id, char_uuid)` within `READ_ECHO_WINDOW`.
fn is_read_echo(device_id: &str, char_uuid: uuid::Uuid, payload: &[u8]) -> bool {
    let Some(map) = RECENT_EXPLICIT_READS.get() else {
        return false;
    };
    let Ok(mut lock) = map.lock() else {
        return false;
    };
    if let Some((time, expected_data)) = lock.get(&(device_id.to_string(), char_uuid))
        && time.elapsed() <= READ_ECHO_WINDOW
        && expected_data.as_slice() == payload
    {
        lock.remove(&(device_id.to_string(), char_uuid));
        return true;
    }
    false
}

// Initializes the Bluetooth system and state.
//
// # Safety
//
// The caller must ensure that `callbacks` points to a valid, initialized
// `BlueToothCallbacks` struct for the duration of this call (or is null).
// The function copies the struct contents and does not retain the pointer.
//
// # Arguments
// * `callbacks` - Pointer to a `BlueToothCallbacks` struct containing FFI callbacks.
//
// # Returns
// * `SUCCESS` on success.
// * `ERR_NULL_POINTER` if callbacks pointer is null.
// * `ERR_TOKIO_RUNTIME` if the Tokio runtime failed to initialize.
// * `ERR_ALREADY_INITIALIZED` if the system was already initialized.
// * `ERR_SHUTDOWN` if the system had previously been shut down.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn blue_tooth_initialize(callbacks: *const BlueToothCallbacks) -> i32 {
    if SHUTDOWN.load(Ordering::SeqCst) {
        return ERR_SHUTDOWN; // Native side already shut down; re-initialization is not supported.
    }

    if callbacks.is_null() {
        return ERR_NULL_POINTER;
    }

    // Copy the struct out of the caller's memory; the caller (JNA) must keep the
    // underlying buffer valid only for the duration of this call.
    let callbacks = unsafe { *callbacks };

    let new_runtime = match tokio::runtime::Builder::new_multi_thread()
        .enable_all()
        .build()
    {
        Ok(runtime) => runtime,
        Err(e) => {
            let error_str = sanitize_message(&format!("Failed to build Tokio runtime: {}", e));
            if let Ok(c_error) = CString::new(error_str) {
                fire(&callbacks, |cb| {
                    (cb.on_error)(
                        ptr::null(),
                        ptr::null(),
                        ERR_RUNTIME_INIT_FAILED as u32,
                        c_error.as_ptr(),
                    )
                });
            }
            return ERR_TOKIO_RUNTIME;
        }
    };
    if BLUETOOTH_STATE
        .set(Mutex::new(BluetoothState {
            runtime: Some(new_runtime),
            callbacks,
        }))
        .is_err()
    {
        eprintln!("System already initialized");
        return ERR_ALREADY_INITIALIZED;
    }
    SUCCESS
}

// Starts scanning for Bluetooth LE devices.
//
// If a scan is already active, it attempts to restart the scan on the existing
// adapter; if a connect or GATT discovery has paused scanning, the request is
// recorded and the pending resume task restarts it. Resulting discoveries are
// reported via `on_device_found`.
//
// # Returns
// * `SUCCESS` on success.
// * `ERR_NOT_INITIALIZED` if not initialized.
// * `ERR_SHUTDOWN` if the system is shut down.
#[unsafe(no_mangle)]
pub extern "C" fn blue_tooth_start_scan() -> i32 {
    if SHUTDOWN.load(Ordering::SeqCst) {
        return ERR_SHUTDOWN;
    }

    let Some(bluetooth_state) = lock_bluetooth_state() else {
        eprintln!("Error: BluetoothState was not initialized");
        return ERR_NOT_INITIALIZED;
    };

    let Some(runtime) = bluetooth_state.runtime_handle() else {
        return ERR_NOT_INITIALIZED;
    };

    let callbacks: BlueToothCallbacks = bluetooth_state.callbacks;

    if SHUTDOWN.load(Ordering::SeqCst) {
        return ERR_SHUTDOWN;
    }

    SCAN_REQUESTED.store(true, Ordering::SeqCst);

    // Only one event loop may run at a time.
    if SCAN_ACTIVE
        .compare_exchange(false, true, Ordering::SeqCst, Ordering::SeqCst)
        .is_err()
    {
        // A connect / GATT discovery has paused the scan and its resume task will
        // restart it, so do not restart it underneath that work.
        if SCAN_STOPPED_BY_PAUSE.load(Ordering::SeqCst) {
            return SUCCESS;
        }

        // The event loop is already running; restart scanning on the cached adapter.
        // NOTE: We intentionally retain ScanFilter::default() here because SensorPush HT.w
        // does not broadcast its custom 128-bit service UUID in the advertising packet.
        let adapter = ADAPTER
            .get()
            .and_then(|cache| cache.read().ok())
            .and_then(|lock| lock.clone());
        match adapter {
            Some(adapter) => {
                let cb = callbacks;
                runtime.spawn(async move {
                    if let Err(e) = adapter.start_scan(ScanFilter::default()).await {
                        fire_error(
                            &cb,
                            classify(&e, ERR_SCAN_START_FAILED),
                            &format!("Failed to restart scan: {}", e),
                        );
                    }
                });
            }
            None => {
                fire_error(
                    &callbacks,
                    ERR_NO_ADAPTER,
                    "Cannot restart scan: no cached adapter. Initialize a new scan loop.",
                );
            }
        }
        return SUCCESS;
    }

    let scan_generation = SCAN_GENERATION.fetch_add(1, Ordering::SeqCst) + 1;

    let scan_task = runtime.spawn(async move {
        let manager = match Manager::new().await {
            Ok(m) => m,
            Err(e) => {
                fire_error(
                    &callbacks,
                    classify(&e, ERR_BLE_STACK_UNAVAILABLE),
                    &format!("Failed to create BLE manager: {}", e),
                );
                SCAN_ACTIVE.store(false, Ordering::SeqCst);
                return;
            }
        };
        let adapters = match manager.adapters().await {
            Ok(a) => a,
            Err(e) => {
                fire_error(
                    &callbacks,
                    classify(&e, ERR_BLE_STACK_UNAVAILABLE),
                    &format!("Failed to list Bluetooth adapters: {}", e),
                );
                SCAN_ACTIVE.store(false, Ordering::SeqCst);
                return;
            }
        };

        if adapters.is_empty() {
            fire_error(&callbacks, ERR_NO_ADAPTER, "No Bluetooth adapters found");
            SCAN_ACTIVE.store(false, Ordering::SeqCst);
            return;
        }

        // Use the first available system Bluetooth adapter.
        let adapter = adapters[0].clone();

        let adapter_cache = ADAPTER.get_or_init(|| RwLock::new(None));
        if let Ok(mut write_lock) = adapter_cache.write() {
            *write_lock = Some(adapter.clone());
        }

        // Unfiltered scan is required for SensorPush HT.w and broadcast beacons
        if let Err(e) = adapter.start_scan(ScanFilter::default()).await {
            fire_error(
                &callbacks,
                classify(&e, ERR_SCAN_START_FAILED),
                &format!("Failed to start scan: {}", e),
            );
            SCAN_ACTIVE.store(false, Ordering::SeqCst);
            return;
        }

        let mut events = match adapter.events().await {
            Ok(e) => e,
            Err(e) => {
                fire_error(
                    &callbacks,
                    classify(&e, ERR_SCAN_START_FAILED),
                    &format!("Failed to subscribe to adapter events: {}", e),
                );
                SCAN_ACTIVE.store(false, Ordering::SeqCst);
                return;
            }
        };

        let cache = PERIPHERALS.get_or_init(|| RwLock::new(HashMap::new()));

        while let Some(event) = events.next().await {
            if SHUTDOWN.load(Ordering::SeqCst) {
                break;
            }

            match event {
                CentralEvent::DeviceDiscovered(ref id) | CentralEvent::DeviceUpdated(ref id) => {
                    let is_new = matches!(event, CentralEvent::DeviceDiscovered(_));
                    let id_str = id.to_string();

                    // 1. Throttle check: Drop duplicate D-Bus roundtrips for frequent advertisements
                    if !should_inspect_properties(&id_str, is_new) {
                        continue;
                    }

                    if let Ok(peripheral) = adapter.peripheral(&id).await {
                        // 2. Optimized cache insertion: only acquire write lock if not already stored
                        let already_cached = cache
                            .read()
                            .map(|lock| lock.contains_key(&id_str))
                            .unwrap_or(false);

                        if !already_cached {
                            if let Ok(mut write_lock) = cache.write() {
                                write_lock.insert(id_str.clone(), peripheral.clone());
                            }
                        }

                        // 3. Query properties over D-Bus only when throttler permits
                        if let Ok(Some(properties)) = peripheral.properties().await {
                            let has_real_name = properties.local_name.is_some();
                            record_inspected_properties(&id_str, has_real_name);

                            let name = properties
                                .local_name
                                .unwrap_or_else(|| "Unnamed Device".to_string());
                            let safe_name = name.replace('\0', "");
                            let rssi = properties.rssi.unwrap_or(0);

                            // Combine UUIDs from both 'services' and 'service_data'
                            let unique_uuids: std::collections::HashSet<_> = properties
                                .services
                                .iter()
                                .chain(properties.service_data.keys())
                                .collect();

                            let service_strings: Vec<CString> = unique_uuids
                                .into_iter()
                                .filter_map(|uuid| CString::new(uuid.to_string()).ok())
                                .collect();

                            let service_ptrs: Vec<*const c_char> =
                                service_strings.iter().map(|c_str| c_str.as_ptr()).collect();

                            if let (Ok(c_id), Ok(c_name)) = (cstring(&id_str), cstring(&safe_name))
                            {
                                let small_length = u32::try_from(service_ptrs.len()).unwrap_or(0);
                                fire(&callbacks, |cb| {
                                    (cb.on_device_found)(
                                        c_id.as_ptr(),
                                        c_name.as_ptr(),
                                        rssi,
                                        if service_ptrs.is_empty() {
                                            std::ptr::null()
                                        } else {
                                            service_ptrs.as_ptr()
                                        },
                                        small_length,
                                    )
                                });
                            }
                        }
                    }
                }

                CentralEvent::DeviceDisconnected(id) => {
                    let id_str = id.to_string();
                    // Ignore transient disconnect events emitted while a connect
                    // attempt is still in flight (e.g., from `clear_stale_link`
                    // between retries) so we don't clear state or notify Java early.
                    let connecting = PENDING_CONNECTS.get().is_some_and(|pending| {
                        pending
                            .lock()
                            .unwrap_or_else(|p| p.into_inner())
                            .contains(&id_str)
                    });
                    if connecting {
                        continue;
                    }
                    cleanup_device_state(&id_str).await;
                    if let Ok(c_id) = cstring(&id_str) {
                        fire(&callbacks, |cb| {
                            (cb.on_connection_state)(c_id.as_ptr(), false)
                        });
                    }
                }
                _ => {}
            }
        }

        // The adapter's event stream ended on its own. If the caller still wants
        // a scan and we are not shutting down, report it before clearing state;
        // otherwise this is an expected stop.
        if !SHUTDOWN.load(Ordering::SeqCst) && SCAN_REQUESTED.load(Ordering::SeqCst) {
            fire_error(
                &callbacks,
                ERR_SCAN_ENDED_UNEXPECTEDLY,
                "Scan event stream ended unexpectedly; the cached adapter was cleared.",
            );
        }

        // Event stream ended; clean up handles
        if let Some(handle_cache) = SCAN_LOOP_TASK.get()
            && let Ok(mut write_lock) = handle_cache.try_write()
        {
            write_lock.take();
        }
        SCAN_ACTIVE.store(false, Ordering::SeqCst);
        // Only clear the cached adapter if no newer scan loop has replaced this one.
        if SCAN_GENERATION.load(Ordering::SeqCst) == scan_generation
            && let Ok(mut write_lock) = adapter_cache.try_write()
        {
            *write_lock = None;
        }
    });

    let handle_cache = SCAN_LOOP_TASK.get_or_init(|| RwLock::new(None));
    if let Ok(mut write_lock) = handle_cache.try_write() {
        *write_lock = Some(scan_task);
    }

    SUCCESS
}

// Stops the current Bluetooth LE scan.
//
// # Returns
// * `SUCCESS` on success.
// * `ERR_NOT_INITIALIZED` if not initialized.
// * `ERR_SHUTDOWN` if the system is shut down.
#[unsafe(no_mangle)]
pub extern "C" fn blue_tooth_stop_scan() -> i32 {
    if SHUTDOWN.load(Ordering::SeqCst) {
        return ERR_SHUTDOWN;
    }

    SCAN_REQUESTED.store(false, Ordering::SeqCst);

    // Clear throttle cache so subsequent start_scan calls discover devices fresh
    clear_discovery_throttle();

    let Some(bluetooth_state) = lock_bluetooth_state() else {
        eprintln!("Error: BluetoothState was not initialized");
        return ERR_NOT_INITIALIZED;
    };

    let adapter = ADAPTER
        .get()
        .and_then(|cache| cache.read().ok())
        .and_then(|lock| lock.clone());

    let Some(runtime) = bluetooth_state.runtime_handle() else {
        return ERR_NOT_INITIALIZED;
    };

    let callbacks: BlueToothCallbacks = bluetooth_state.callbacks;

    runtime.spawn(async move {
        match adapter {
            Some(adapter) => {
                if let Err(e) = adapter.stop_scan().await {
                    fire_error(
                        &callbacks,
                        classify(&e, ERR_SCAN_STOP_FAILED),
                        &format!("Failed to stop scan: {}", e),
                    );
                }
            }
            None => {
                // Informational only: there is no scan to stop, which already
                // matches the requested end state.
                fire_error(&callbacks, ERR_NO_ACTIVE_SCAN, "No active scan to stop.");
            }
        }
    });
    SUCCESS
}

// Attempts to connect to a BLE device.
//
// # Safety
// `id` must be null or point to a valid, NUL-terminated UTF-8 C string for the
// duration of this call.
//
// # Arguments
// * `id` - Pointer to the C-string device ID.
//
// # Returns
// * `SUCCESS` on success (connection attempt started; also returned when a
//   connect for the same device is already in flight, in which case an error is
//   reported via `on_error`).
// * `ERR_NULL_POINTER` if the ID is null.
// * `ERR_INVALID_UTF8_ID` if the ID string is invalid UTF-8.
// * `ERR_NOT_INITIALIZED` if not initialized.
// * `ERR_SHUTDOWN` if the system is shut down.
#[unsafe(no_mangle)]
pub extern "C" fn blue_tooth_connect(id: *const c_char) -> i32 {
    if SHUTDOWN.load(Ordering::SeqCst) {
        return ERR_SHUTDOWN;
    }

    if id.is_null() {
        return ERR_NULL_POINTER;
    }

    let target_id = unsafe {
        match std::ffi::CStr::from_ptr(id).to_str() {
            Ok(s) => s.to_string(),
            Err(_) => return ERR_INVALID_UTF8_ID,
        }
    };

    let Some(bluetooth_state) = lock_bluetooth_state() else {
        eprintln!("Error: BluetoothState was not initialized");
        return ERR_NOT_INITIALIZED; // Return an FFI error code
    };

    let Some(runtime) = bluetooth_state.runtime_handle() else {
        return ERR_NOT_INITIALIZED; // Return an FFI error code
    };

    let callbacks: BlueToothCallbacks = bluetooth_state.callbacks;

    // Reserve this device before spawning so overlapping connect calls see the
    // reservation immediately instead of racing a second GATT connect.
    let Some(reservation) = ConnectReservation::acquire(&target_id) else {
        fire_error_for_device(
            &callbacks,
            &target_id,
            ERR_CONNECT_IN_PROGRESS,
            None,
            "A connection attempt is already in progress for this device.",
        );
        return SUCCESS;
    };

    runtime.spawn(async move {
        // Held (moved into this task) until the connect finishes; dropped on
        // every exit path, including task abort.
        let target_peripheral = get_cached_peripheral(&target_id);

        match target_peripheral {
            Some(peripheral) => {
                // Serialize connects across devices before pausing scan or starting
                // the per-attempt timeout clock.
                let Ok(permit) = connect_gate().acquire().await else {
                    return;
                };
                if SHUTDOWN.load(Ordering::SeqCst) {
                    return;
                }

                // Dropped at the end of this arm (after the callbacks below). The
                // scan restarts after SCAN_RESUME_DELAY unless GATT discovery (or
                // another connect) takes a hold first.
                let _scan_pause = pause_scan(&callbacks).await;
                let result = connect_with_retries(&peripheral).await;
                // Release the per-device reservation and global gate before reporting,
                // so the scan loop's disconnect handling treats this connect as finished,
                // a retry from the failure callback is not rejected as "in progress",
                // and the next queued device can begin immediately.
                drop(reservation);
                drop(permit);
                match result {
                    Ok(()) => {
                        mark_device_connected(&target_id);
                        if let Ok(c_id) = cstring(&target_id) {
                            fire(&callbacks, |cb| {
                                (cb.on_connection_state)(c_id.as_ptr(), true)
                            });
                        }
                    }
                    Err((error_code, message)) => {
                        fire_error_for_device(&callbacks, &target_id, error_code, None, &message);
                        if let Ok(c_id) = cstring(&target_id) {
                            fire(&callbacks, |cb| {
                                (cb.on_connection_state)(c_id.as_ptr(), false)
                            });
                        }
                    }
                }
            }
            None => {
                fire_error_for_device(
                    &callbacks,
                    &target_id,
                    ERR_DEVICE_NOT_FOUND,
                    None,
                    "Device not found in cache. Was it discovered during scan?",
                );
                if let Ok(c_id) = cstring(&target_id) {
                    fire(&callbacks, |cb| {
                        (cb.on_connection_state)(c_id.as_ptr(), false)
                    });
                }
            }
        }
    });
    SUCCESS
}

// Disconnects from a BLE device.
//
// # Safety
// `id` must be null or point to a valid, NUL-terminated UTF-8 C string for the
// duration of this call.
//
// # Arguments
// * `id` - Pointer to the C-string device ID.
//
// # Returns
// * `SUCCESS` on success (disconnection attempt started).
// * `ERR_NULL_POINTER` if the ID is null.
// * `ERR_INVALID_UTF8_ID` if the ID string is invalid UTF-8.
// * `ERR_NOT_INITIALIZED` if not initialized.
// * `ERR_SHUTDOWN` if the system is shut down.
#[unsafe(no_mangle)]
pub extern "C" fn blue_tooth_disconnect(id: *const c_char) -> i32 {
    if SHUTDOWN.load(Ordering::SeqCst) {
        return ERR_SHUTDOWN;
    }
    if id.is_null() {
        return ERR_NULL_POINTER;
    }
    let target_id = unsafe {
        match std::ffi::CStr::from_ptr(id).to_str() {
            Ok(s) => s.to_string(),
            Err(_) => return ERR_INVALID_UTF8_ID,
        }
    };
    let Some(bluetooth_state) = lock_bluetooth_state() else {
        eprintln!("Error: BluetoothState was not initialized");
        return ERR_NOT_INITIALIZED;
    };
    let Some(runtime) = bluetooth_state.runtime_handle() else {
        return ERR_NOT_INITIALIZED;
    };
    let callbacks: BlueToothCallbacks = bluetooth_state.callbacks;
    runtime.spawn(async move {
        let target_peripheral = get_cached_peripheral(&target_id);
        match target_peripheral {
            Some(peripheral) => {
                // Do NOT check is_connected() here. Calling disconnect() unconditionally ensures
                // that any half-open, stale, or system-held link (e.g. bluetoothd on BlueZ) is
                // forcefully severed by the stack.
                let disconnect_result =
                    tokio::time::timeout(DISCONNECT_TIMEOUT, peripheral.disconnect()).await;
                // Always tear down active notification listeners
                cleanup_device_state(&target_id).await;
                match disconnect_result {
                    // Success, OR the device was already disconnected (both are desired end states)
                    Ok(Ok(())) | Ok(Err(btleplug::Error::NotConnected)) => {
                        if let Ok(c_id) = cstring(&target_id) {
                            fire(&callbacks, |cb| {
                                (cb.on_connection_state)(c_id.as_ptr(), false)
                            });
                        }
                    }
                    Ok(Err(e)) => {
                        fire_error_for_device(
                            &callbacks,
                            &target_id,
                            classify(&e, ERR_DISCONNECT_FAILED),
                            None,
                            &format!("Failed to disconnect: {}", e),
                        );
                        // Still notify Java that the state is disconnected so the UI/Java state resets
                        if let Ok(c_id) = cstring(&target_id) {
                            fire(&callbacks, |cb| {
                                (cb.on_connection_state)(c_id.as_ptr(), false)
                            });
                        }
                    }
                    Err(_) => {
                        fire_error_for_device(
                            &callbacks,
                            &target_id,
                            ERR_DISCONNECT_FAILED,
                            None,
                            "Disconnection attempt timed out after 5 seconds",
                        );
                        if let Ok(c_id) = cstring(&target_id) {
                            fire(&callbacks, |cb| {
                                (cb.on_connection_state)(c_id.as_ptr(), false)
                            });
                        }
                    }
                }
            }
            None => {
                // An uncached device is not a failure: the requested end state
                // (disconnected) already holds. Clean up and report state only.
                cleanup_device_state(&target_id).await;
                if let Ok(c_id) = cstring(&target_id) {
                    fire(&callbacks, |cb| {
                        (cb.on_connection_state)(c_id.as_ptr(), false)
                    });
                }
            }
        }
    });
    SUCCESS
}

// Discovers services and characteristics for a connected BLE device.
//
// The list of characteristics is returned as a JSON string via `on_discovery_complete`.
//
// # Safety
// `id` must be null or point to a valid, NUL-terminated UTF-8 C string for the
// duration of this call.
//
// # Arguments
// * `id` - Pointer to the C-string device ID.
//
// # Returns
// * `SUCCESS` on success (discovery started).
// * `ERR_NULL_POINTER` if the ID is null.
// * `ERR_INVALID_UTF8_ID` if the ID string is invalid UTF-8.
// * `ERR_NOT_INITIALIZED` if not initialized.
// * `ERR_SHUTDOWN` if the system is shut down.
#[unsafe(no_mangle)]
pub extern "C" fn blue_tooth_discover_characteristics(id: *const c_char) -> i32 {
    if SHUTDOWN.load(Ordering::SeqCst) {
        return ERR_SHUTDOWN;
    }

    if id.is_null() {
        return ERR_NULL_POINTER;
    }

    let target_id = unsafe {
        match std::ffi::CStr::from_ptr(id).to_str() {
            Ok(s) => s.to_string(),
            Err(_) => return ERR_INVALID_UTF8_ID,
        }
    };

    let Some(bluetooth_state) = lock_bluetooth_state() else {
        eprintln!("Error: BluetoothState was not initialized");
        return ERR_NOT_INITIALIZED; // Return an FFI error code
    };

    let Some(runtime) = bluetooth_state.runtime_handle() else {
        return ERR_NOT_INITIALIZED; // Return an FFI error code
    };

    let callbacks: BlueToothCallbacks = bluetooth_state.callbacks;

    runtime.spawn(async move {
        let target_peripheral = get_cached_peripheral(&target_id);

        match target_peripheral {
            Some(peripheral) => {
                // Keep the scan paused while services resolve; released when this
                // arm ends, including on the early return below.
                let _scan_pause = pause_scan(&callbacks).await;
                if let Err(e) = peripheral.discover_services().await {
                    fire_error_for_device(
                        &callbacks,
                        &target_id,
                        classify(&e, ERR_DISCOVERY_FAILED),
                        None,
                        &format!("Failed to discover services: {}", e),
                    );
                    return;
                }

                let characteristics = peripheral.characteristics();
                let mut char_list = Vec::new();

                for c in characteristics {
                    let props = c.properties;
                    let char_json = serde_json::json!({
                        "uuid": c.uuid.to_string(),
                        "service_uuid": c.service_uuid.to_string(),
                        "properties": {
                            "broadcast": props.contains(btleplug::api::CharPropFlags::BROADCAST),
                            "read": props.contains(btleplug::api::CharPropFlags::READ),
                            "write_without_response": props.contains(btleplug::api::CharPropFlags::WRITE_WITHOUT_RESPONSE),
                            "write": props.contains(btleplug::api::CharPropFlags::WRITE),
                            "notify": props.contains(btleplug::api::CharPropFlags::NOTIFY),
                            "indicate": props.contains(btleplug::api::CharPropFlags::INDICATE),
                        }
                    });
                    char_list.push(char_json);
                }

                let json_string = serde_json::to_string(&char_list).unwrap_or_else(|_| "[]".to_string());

                if let (Ok(c_id), Ok(c_json)) = (cstring(&target_id), cstring(&json_string)) {
                    fire(&callbacks, |cb| (cb.on_discovery_complete)(c_id.as_ptr(), c_json.as_ptr()));
                }
            }
            None => {
                fire_error_for_device(
                    &callbacks,
                    &target_id,
                    ERR_DEVICE_NOT_FOUND,
                    None,
                    "Device not found in cache. Cannot discover characteristics.",
                );
            }
        }
    });
    SUCCESS
}

// Reads the value of a specific characteristic.
//
// Data is returned via `on_data_read`.
//
// # Safety
// `id` and `characteristics_uuid` must be null or point to valid, NUL-terminated
// UTF-8 C strings for the duration of this call.
//
// # Arguments
// * `id` - Pointer to the C-string device ID.
// * `characteristics_uuid` - Pointer to the C-string UUID of the characteristic.
//
// # Returns
// * `SUCCESS` on success (read started).
// * `ERR_NULL_POINTER` if arguments are null.
// * `ERR_INVALID_UTF8_ID` if the ID string is invalid UTF-8.
// * `ERR_INVALID_UTF8_UUID` if the UUID string is invalid UTF-8.
// * `ERR_INVALID_UUID_FORMAT` if the UUID could not be parsed.
// * `ERR_NOT_INITIALIZED` if not initialized.
// * `ERR_SHUTDOWN` if the system is shut down.
#[unsafe(no_mangle)]
pub extern "C" fn blue_tooth_read_characteristic(
    id: *const c_char,
    characteristics_uuid: *const c_char,
) -> i32 {
    if SHUTDOWN.load(Ordering::SeqCst) {
        return ERR_SHUTDOWN;
    }

    if id.is_null() || characteristics_uuid.is_null() {
        return ERR_NULL_POINTER;
    }

    let target_id = unsafe {
        match std::ffi::CStr::from_ptr(id).to_str() {
            Ok(s) => s.to_string(),
            Err(_) => return ERR_INVALID_UTF8_ID,
        }
    };

    let target_uuid_str = unsafe {
        match std::ffi::CStr::from_ptr(characteristics_uuid).to_str() {
            Ok(s) => s.to_string(),
            Err(_) => return ERR_INVALID_UTF8_UUID,
        }
    };

    let parsed_uuid = match uuid::Uuid::parse_str(&target_uuid_str) {
        Ok(u) => u,
        Err(_) => return ERR_INVALID_UUID_FORMAT,
    };

    let Some(bluetooth_state) = lock_bluetooth_state() else {
        eprintln!("Error: BluetoothState was not initialized");
        return ERR_NOT_INITIALIZED; // Return an FFI error code
    };

    let Some(runtime) = bluetooth_state.runtime_handle() else {
        return ERR_NOT_INITIALIZED; // Return an FFI error code
    };

    let callbacks: BlueToothCallbacks = bluetooth_state.callbacks;

    runtime.spawn(async move {
        let target_peripheral = get_cached_peripheral(&target_id);

        match target_peripheral {
            Some(peripheral) => {
                let characteristics = peripheral.characteristics();
                let services_not_discovered = characteristics.is_empty();
                let characteristic = characteristics.into_iter().find(|c| c.uuid == parsed_uuid);

                match characteristic {
                    Some(c) => {
                        if !c.properties.contains(btleplug::api::CharPropFlags::READ) {
                            fire_error_for_device(
                                &callbacks,
                                &target_id,
                                ERR_NOT_READABLE,
                                Some(&parsed_uuid),
                                &format!(
                                    "Characteristic {} does not support reading.",
                                    target_uuid_str
                                ),
                            );
                            return;
                        }
                        match peripheral.read(&c).await {
                            Ok(data) => {
                                // Record this read so the notification relay suppresses any duplicate echo
                                record_explicit_read(&target_id, parsed_uuid, &data);
                                if let (Ok(c_id), Ok(c_uuid)) =
                                    (cstring(&target_id), cstring(&target_uuid_str))
                                {
                                    fire(&callbacks, |cb| {
                                        (cb.on_data_read)(
                                            c_id.as_ptr(),
                                            c_uuid.as_ptr(),
                                            ptr_or_null(&data),
                                            data.len() as u32,
                                        )
                                    });
                                }
                            }
                            Err(e) => {
                                fire_error_for_device(
                                    &callbacks,
                                    &target_id,
                                    classify(&e, ERR_READ_FAILED),
                                    Some(&parsed_uuid),
                                    &format!(
                                        "Failed to read characteristic {}: {}",
                                        target_uuid_str, e
                                    ),
                                );
                            }
                        }
                    }
                    None => {
                        let (error_code, message) = if services_not_discovered {
                            (
                                ERR_SERVICES_NOT_DISCOVERED,
                                "Services and characteristics have not been discovered for this device.".to_string(),
                            )
                        } else {
                            (
                                ERR_CHARACTERISTIC_NOT_FOUND,
                                format!("Characteristic {} not found.", target_uuid_str),
                            )
                        };
                        fire_error_for_device(
                            &callbacks,
                            &target_id,
                            error_code,
                            Some(&parsed_uuid),
                            &message,
                        );
                    }
                }
            }
            None => {
                fire_error_for_device(
                    &callbacks,
                    &target_id,
                    ERR_DEVICE_NOT_FOUND,
                    None,
                    "Device not found in cache. Cannot read.",
                );
            }
        }
    });
    SUCCESS
}

// Writes data to a specific characteristic.
//
// Success is reported via `on_write_complete`.
//
// # Safety
// `id` and `characteristics_uuid` must be null or point to valid, NUL-terminated
// UTF-8 C strings, and `data` must be null or point to at least `len` readable
// bytes for the duration of this call.
//
// # Arguments
// * `id` - Pointer to the C-string device ID.
// * `characteristics_uuid` - Pointer to the C-string UUID of the characteristic.
// * `data` - Pointer to the byte array to write.
// * `len` - Length of the data array.
//
// # Returns
// * `SUCCESS` on success (write started).
// * `ERR_NULL_POINTER` if arguments are null.
// * `ERR_INVALID_UTF8_ID` if the ID string is invalid UTF-8.
// * `ERR_INVALID_UTF8_UUID` if the UUID string is invalid UTF-8.
// * `ERR_INVALID_UUID_FORMAT` if the UUID could not be parsed.
// * `ERR_INVALID_WRITE_LEN` if length is 0 or exceeds `MAX_WRITE_LEN`.
// * `ERR_NOT_INITIALIZED` if not initialized.
// * `ERR_SHUTDOWN` if the system is shut down.
#[unsafe(no_mangle)]
pub extern "C" fn blue_tooth_write_characteristic(
    id: *const c_char,
    characteristics_uuid: *const c_char,
    data: *const c_uchar,
    len: u32,
) -> i32 {
    if SHUTDOWN.load(Ordering::SeqCst) {
        return ERR_SHUTDOWN;
    }

    if id.is_null() || characteristics_uuid.is_null() || data.is_null() {
        return ERR_NULL_POINTER;
    }

    let target_id = unsafe {
        match std::ffi::CStr::from_ptr(id).to_str() {
            Ok(s) => s.to_string(),
            Err(_) => return ERR_INVALID_UTF8_ID,
        }
    };

    let target_uuid_str = unsafe {
        match std::ffi::CStr::from_ptr(characteristics_uuid).to_str() {
            Ok(s) => s.to_string(),
            Err(_) => return ERR_INVALID_UTF8_UUID,
        }
    };

    let parsed_uuid = match uuid::Uuid::parse_str(&target_uuid_str) {
        Ok(u) => u,
        Err(_) => return ERR_INVALID_UUID_FORMAT,
    };

    // Reject lengths that could make the pointer dereference below read out of
    // bounds. JNA copies the Java byte[] into a buffer of exactly data.length
    // bytes, so len must never exceed that.
    if len == 0 || len as usize > MAX_WRITE_LEN {
        return ERR_INVALID_WRITE_LEN;
    }

    let data_vec = unsafe { std::slice::from_raw_parts(data, len as usize).to_vec() };

    let Some(bluetooth_state) = lock_bluetooth_state() else {
        eprintln!("Error: BluetoothState was not initialized");
        return ERR_NOT_INITIALIZED; // Return an FFI error code
    };

    let Some(runtime) = bluetooth_state.runtime_handle() else {
        return ERR_NOT_INITIALIZED; // Return an FFI error code
    };

    let callbacks: BlueToothCallbacks = bluetooth_state.callbacks;

    runtime.spawn(async move {
        let target_peripheral = get_cached_peripheral(&target_id);

        match target_peripheral {
            Some(peripheral) => {
                let characteristics = peripheral.characteristics();
                let services_not_discovered = characteristics.is_empty();
                let characteristic = characteristics.into_iter().find(|c| c.uuid == parsed_uuid);

                match characteristic {
                    Some(c) => {
                        // Prefer acknowledged writes when a characteristic supports both modes.
                        let write_type =
                            if c.properties.contains(btleplug::api::CharPropFlags::WRITE) {
                                btleplug::api::WriteType::WithResponse
                            } else if c
                                .properties
                                .contains(btleplug::api::CharPropFlags::WRITE_WITHOUT_RESPONSE)
                            {
                                btleplug::api::WriteType::WithoutResponse
                            } else {
                                fire_error_for_device(
                                    &callbacks,
                                    &target_id,
                                    ERR_NOT_WRITABLE,
                                    Some(&parsed_uuid),
                                    &format!(
                                        "Characteristic {} does not support writing.",
                                        target_uuid_str
                                    ),
                                );
                                return;
                            };

                        match peripheral.write(&c, &data_vec, write_type).await {
                            Ok(_) => {
                                if let (Ok(c_id), Ok(c_uuid)) =
                                    (cstring(&target_id), cstring(&target_uuid_str))
                                {
                                    fire(&callbacks, |cb| {
                                        (cb.on_write_complete)(
                                            c_id.as_ptr(),
                                            c_uuid.as_ptr(),
                                            ptr_or_null(&data_vec),
                                            data_vec.len() as u32,
                                        )
                                    });
                                }
                            }
                            Err(e) => {
                                fire_error_for_device(
                                    &callbacks,
                                    &target_id,
                                    classify(&e, ERR_WRITE_FAILED),
                                    Some(&parsed_uuid),
                                    &format!(
                                        "Failed to write to characteristic {}: {}",
                                        target_uuid_str, e
                                    ),
                                );
                            }
                        }
                    }
                    None => {
                        let (error_code, message) = if services_not_discovered {
                            (
                                ERR_SERVICES_NOT_DISCOVERED,
                                "Services and characteristics have not been discovered for this device.".to_string(),
                            )
                        } else {
                            (
                                ERR_CHARACTERISTIC_NOT_FOUND,
                                format!("Characteristic {} not found.", target_uuid_str),
                            )
                        };
                        fire_error_for_device(
                            &callbacks,
                            &target_id,
                            error_code,
                            Some(&parsed_uuid),
                            &message,
                        );
                    }
                }
            }
            None => {
                fire_error_for_device(
                    &callbacks,
                    &target_id,
                    ERR_DEVICE_NOT_FOUND,
                    None,
                    "Device not found in cache. Cannot write.",
                );
            }
        }
    });
    SUCCESS
}

// Minimal accessor over a single BLE notification, so the relay loop below can
// be driven by anything that looks like a notification -- in production that's
// `btleplug::api::ValueNotification`, in tests a small fake -- without tying
// this code to that struct's exact field layout, which has changed across
// btleplug versions (some add `service_uuid`/`handle` fields).
trait NotificationValue {
    fn characteristic_uuid(&self) -> uuid::Uuid;
    fn payload(&self) -> &[u8];
}

impl NotificationValue for btleplug::api::ValueNotification {
    fn characteristic_uuid(&self) -> uuid::Uuid {
        self.uuid
    }
    fn payload(&self) -> &[u8] {
        &self.value
    }
}

// A per-device notification listener registration: the watch sender used to
// cancel the relay, the handle of the relay task once it is spawned, and the
// generation tag identifying this registration. Storing the task handle lets
// teardown await the relay's actual exit, so a replacement listener is never
// created while a draining old one is still alive: btleplug fans every one of a
// device's notifications out to every open notifications() stream, so two
// overlapping relays would fire `on_data_received` twice per event.
struct ListenerGuard {
    cancel_tx: watch::Sender<bool>,
    generation: u64,
    task: Option<tokio::task::JoinHandle<()>>,
}

// Upper bound for waiting on a relay's exit during teardown. The relay reacts to
// the cancel signal at its next await point, so this normally completes almost
// immediately; the bound only prevents a wedged relay from stalling callers.
const LISTENER_TEARDOWN_TIMEOUT: Duration = Duration::from_secs(2);

// Monotonic tag for listener registrations. Rollback paths use it to prove the
// registration they are removing is still their own, so a stale rollback can
// never tear down a newer listener registered in the meantime.
static LISTENER_GENERATION: AtomicU64 = AtomicU64::new(0);

// Atomically checks whether a notification listener is already running for
// `device_id`, records the subscription for `char_uuid`, and if no listener
// is running, reserves the slot and hands back the receiver half for a new
// listener to use, along with the registration's generation tag (pass
// it to `attach_listener_task` once the relay task is spawned, and to
// `rollback_subscription_listener` if listener creation fails). Returns `None`
// when the device already has an active listener -- callers must NOT spawn a second
// listener in that case: btleplug delivers every one of a device's
// notifications on a single stream, so a second listener would cause
// `on_data_received` to fire twice per event.
fn register_listener_if_absent(
    subs_map: &RwLock<HashMap<String, DeviceSubscriptionState>>,
    device_id: &str,
    char_uuid: uuid::Uuid,
) -> Option<(watch::Receiver<bool>, u64)> {
    let mut lock = subs_map.write().unwrap_or_else(|p| p.into_inner());
    let entry = lock
        .entry(device_id.to_string())
        .or_insert_with(|| DeviceSubscriptionState {
            chars: HashSet::new(),
            listener: None,
        });
    entry.chars.insert(char_uuid);
    if entry.listener.is_none() {
        let (cancel_tx, cancel_rx) = watch::channel(false);
        let generation = LISTENER_GENERATION.fetch_add(1, Ordering::SeqCst);
        entry.listener = Some(ListenerGuard {
            cancel_tx,
            generation,
            task: None,
        });
        Some((cancel_rx, generation))
    } else {
        None
    }
}

// Records the relay task's handle on its registration so teardown can await the
// relay's exit. No-op when teardown already removed the registration: the relay
// sees the cancel signal and exits on its own in that case.

fn attach_listener_task(device_id: &str, generation: u64, task: tokio::task::JoinHandle<()>) {
    let Some(map) = DEVICE_SUBSCRIPTIONS.get() else {
        return;
    };
    let mut lock = map.write().unwrap_or_else(|p| p.into_inner());
    if let Some(entry) = lock.get_mut(device_id)
        && let Some(ref mut guard) = entry.listener
        && guard.generation == generation
    {
        guard.task = Some(task);
    }
}

// Remove the device's listener registration, signal cancellation, and wait until
// the relay task has actually exited before returning. Awaiting the exit is what
// makes teardown safe: by the time a re-subscribe can register a fresh listener,
// the old relay is gone, so the old relay can never overlap -- and double-fire
// `on_data_received` -- with a new one. No-op when the device has no listener.
async fn teardown_listener(device_id: &str) {
    let task = {
        let Some(map) = DEVICE_SUBSCRIPTIONS.get() else {
            return;
        };
        let mut write_lock = map.write().unwrap_or_else(|p| p.into_inner());
        let Some(mut entry) = write_lock.remove(device_id) else {
            return;
        };
        if let Some(guard) = entry.listener.take() {
            let _ = guard.cancel_tx.send(true);
            guard.task
        } else {
            None
        }
    };

    // Map lock released; now wait for the relay to observe the cancel and exit.
    if let Some(task) = task {
        let _ = tokio::time::timeout(LISTENER_TEARDOWN_TIMEOUT, task).await;
    }
}

// Self-cleanup a relay performs when it exits without an explicit teardown
// having run -- typically because the stream ended early (the device dropped the
// link without an observable DeviceDisconnected, or the adapter hiccupped).
// Without this, the listener slot and the device's subscriptions stay
// registered and, after the device reconnects, `register_listener_if_absent`
// refuses a fresh listener -- the device then looks reconnected but silently
// delivers no notifications. Only removes the registration that is still this
// relay's own (matched by generation), so a cancelled relay whose teardown
// already removed the slot -- or a newer listener registered in the meantime --
// is never touched. No cancellation is sent and no task is awaited: the relay is
// finishing itself. Must be called after the relay returns.
fn finish_listener_on_stream_end(device_id: &str, generation: u64) {
    let Some(map) = DEVICE_SUBSCRIPTIONS.get() else {
        return;
    };
    let mut lock = map.write().unwrap_or_else(|p| p.into_inner());
    if let Some(entry) = lock.get_mut(device_id)
        && entry
            .listener
            .as_ref()
            .is_some_and(|g| g.generation == generation)
    {
        entry.listener = None;
        entry.chars.clear();
        lock.remove(device_id);
    }
}

// Pumps notifications from `stream` into `on_data_received`, exactly once per
// item, until either the stream ends or `cancel_rx` is signalled. `biased`
// prioritises the cancel branch and each item is gated on a re-read of the
// cancel flag, so once cancellation is signalled the relay cannot deliver
// another event -- which would otherwise let a replacement listener deliver
// the same event a second time. Generic over the stream/item type so this can
// be driven by a fake stream in tests, with no BLE hardware or adapter involved.
//
// Returns `true` when the stream ended on its own (the relay did not observe a
// cancellation first), so the caller can report the silent subscription loss.
async fn relay_notifications<S>(
    stream: S,
    mut cancel_rx: watch::Receiver<bool>,
    dev_id: String,
    cb: BlueToothCallbacks,
) -> bool
where
    S: futures::Stream,
    S::Item: NotificationValue,
{
    tokio::pin!(stream);

    loop {
        tokio::select! {
            biased;

            _ = cancel_rx.changed() => {
                return false;
            }
            notif = stream.next() => {
                match notif {
                    Some(notification) => {
                        if *cancel_rx.borrow_and_update() {
                            return false;
                        }
                        let char_uuid = notification.characteristic_uuid();
                        let payload = notification.payload();
                        // Suppress if this notification is an echo of an explicit read
                        if is_read_echo(&dev_id, char_uuid, payload) {
                            continue;
                        }
                        if let (Ok(c_id), Ok(c_uuid)) = (cstring(&dev_id), cstring(&char_uuid.to_string())) {
                            fire(&cb, |cb| {
                                (cb.on_data_received)(
                                    c_id.as_ptr(),
                                    c_uuid.as_ptr(),
                                    ptr_or_null(payload),
                                    payload.len() as u32,)
                            });
                        }
                    }
                    None => return true,
                }
            }
        }
    }
}

// Subscribes to notifications or indications for a characteristic.
//
// Updates are delivered via `on_data_received`. Success is reported via `on_subscribe_complete`.
//
// # Safety
// `id` and `characteristics_uuid` must be null or point to valid, NUL-terminated
// UTF-8 C strings for the duration of this call.
//
// # Arguments
// * `id` - Pointer to the C-string device ID.
// * `characteristics_uuid` - Pointer to the C-string UUID of the characteristic.
//
// # Returns
// * `SUCCESS` on success (subscription started).
// * `ERR_NULL_POINTER` if arguments are null.
// * `ERR_INVALID_UTF8_ID` if the ID string is invalid UTF-8.
// * `ERR_INVALID_UTF8_UUID` if the UUID string is invalid UTF-8.
// * `ERR_INVALID_UUID_FORMAT` if the UUID could not be parsed.
// * `ERR_NOT_INITIALIZED` if not initialized.
// * `ERR_SHUTDOWN` if the system is shut down.
#[unsafe(no_mangle)]
pub extern "C" fn blue_tooth_subscribe(
    id: *const c_char,
    characteristics_uuid: *const c_char,
) -> i32 {
    if SHUTDOWN.load(Ordering::SeqCst) {
        return ERR_SHUTDOWN;
    }
    if id.is_null() || characteristics_uuid.is_null() {
        return ERR_NULL_POINTER;
    }
    let target_id = unsafe {
        match std::ffi::CStr::from_ptr(id).to_str() {
            Ok(s) => s.to_string(),
            Err(_) => return ERR_INVALID_UTF8_ID,
        }
    };
    let target_uuid_str = unsafe {
        match std::ffi::CStr::from_ptr(characteristics_uuid).to_str() {
            Ok(s) => s.to_string(),
            Err(_) => return ERR_INVALID_UTF8_UUID,
        }
    };
    let parsed_uuid = match uuid::Uuid::parse_str(&target_uuid_str) {
        Ok(u) => u,
        Err(_) => return ERR_INVALID_UUID_FORMAT,
    };
    let Some(bluetooth_state) = lock_bluetooth_state() else {
        eprintln!("Error: BluetoothState was not initialized");
        return ERR_NOT_INITIALIZED;
    };
    let Some(runtime) = bluetooth_state.runtime_handle() else {
        return ERR_NOT_INITIALIZED;
    };
    let callbacks: BlueToothCallbacks = bluetooth_state.callbacks;
    runtime.spawn(async move {
        let target_peripheral = get_cached_peripheral(&target_id);
        match target_peripheral {
            Some(peripheral) => {
                let characteristics = peripheral.characteristics();
                let services_not_discovered = characteristics.is_empty();
                let characteristic = characteristics.into_iter().find(|c| c.uuid == parsed_uuid);
                match characteristic {
                    Some(c) => {
                        let supports_notify =
                            c.properties.contains(btleplug::api::CharPropFlags::NOTIFY);
                        let supports_indicate = c
                            .properties
                            .contains(btleplug::api::CharPropFlags::INDICATE);
                        if !supports_notify && !supports_indicate {
                            fire_error_for_device(
                                &callbacks,
                                &target_id,
                                ERR_NOT_SUBSCRIBABLE,
                                Some(&parsed_uuid),
                                &format!(
                                    "Characteristic {} does not support NOTIFY or INDICATE.",
                                    target_uuid_str
                                ),
                            );
                            if let (Ok(c_id), Ok(c_uuid)) =
                                (cstring(&target_id), cstring(&target_uuid_str))
                            {
                                fire(&callbacks, |cb| {
                                    (cb.on_subscribe_complete)(
                                        c_id.as_ptr(),
                                        c_uuid.as_ptr(),
                                        false,
                                    )
                                });
                            }
                            return;
                        }
                        match peripheral.subscribe(&c).await {
                            Ok(()) => {
                                if let (Ok(c_id), Ok(c_uuid)) =
                                    (cstring(&target_id), cstring(&target_uuid_str))
                                {
                                    fire(&callbacks, |cb| {
                                        (cb.on_subscribe_complete)(
                                            c_id.as_ptr(),
                                            c_uuid.as_ptr(),
                                            true,
                                        )
                                    });
                                }
                                // Atomically record subscription and reserve listener slot if absent
                                let (new_cancel_rx, listener_generation) = {
                                    let map = DEVICE_SUBSCRIPTIONS
                                        .get_or_init(|| RwLock::new(HashMap::new()));
                                    match register_listener_if_absent(map, &target_id, parsed_uuid)
                                    {
                                        Some((cancel_rx, generation)) => {
                                            (Some(cancel_rx), generation)
                                        }
                                        None => (None, 0),
                                    }
                                };
                                // Spawn the single relay task for this device if reserved
                                if let Some(cancel_rx) = new_cancel_rx {
                                    let cb = callbacks;
                                    let dev_id = target_id.clone();
                                    let peripheral_clone = peripheral.clone();
                                    let relay_handle = tokio::spawn(async move {
                                        let notification_stream =
                                            match peripheral_clone.notifications().await {
                                                Ok(stream) => stream,
                                                Err(e) => {
                                                    // subscribe() reported success but no
                                                    // notification stream could be opened, so
                                                    // roll back and tell the caller instead of
                                                    // silently leaving a subscription that can
                                                    // never deliver data.
                                                    fire_error_for_device(
                                                        &cb,
                                                        &dev_id,
                                                        ERR_NOTIFICATION_LISTENER_FAILED,
                                                        Some(&parsed_uuid),
                                                        &format!(
                                                            "Failed to open notifications for characteristic {}: {}",
                                                            parsed_uuid, e
                                                        ),
                                                    );
                                                    // Rollback synchronously: removes slot without awaiting itself
                                                    rollback_subscription_listener(
                                                        &dev_id,
                                                        parsed_uuid,
                                                        listener_generation,
                                                    );
                                                    return;
                                                }
                                            };
                                        let stream_ended = relay_notifications(
                                            notification_stream,
                                            cancel_rx,
                                            dev_id.clone(),
                                            cb,
                                        )
                                        .await;
                                        finish_listener_on_stream_end(&dev_id, listener_generation);
                                        if stream_ended {
                                            // The relay ended on its own (device dropped the
                                            // link or the adapter hiccuped) and just cleared
                                            // this device's subscriptions. Report it so the
                                            // caller knows notifications stopped.
                                            fire_error_for_device(
                                                &cb,
                                                &dev_id,
                                                ERR_NOTIFICATION_STREAM_ENDED,
                                                None,
                                                "Notification stream ended unexpectedly; subscriptions were cleared.",
                                            );
                                        }
                                    });
                                    attach_listener_task(
                                        &target_id,
                                        listener_generation,
                                        relay_handle,
                                    );
                                }
                            }
                            Err(e) => {
                                fire_error_for_device(
                                    &callbacks,
                                    &target_id,
                                    classify(&e, ERR_SUBSCRIBE_FAILED),
                                    Some(&parsed_uuid),
                                    &format!("Failed to subscribe to {}: {}", target_uuid_str, e),
                                );
                                if let (Ok(c_id), Ok(c_uuid)) =
                                    (cstring(&target_id), cstring(&target_uuid_str))
                                {
                                    fire(&callbacks, |cb| {
                                        (cb.on_subscribe_complete)(
                                            c_id.as_ptr(),
                                            c_uuid.as_ptr(),
                                            false,
                                        )
                                    });
                                }
                            }
                        }
                    }
                    None => {
                        let (error_code, message) = if services_not_discovered {
                            (
                                ERR_SERVICES_NOT_DISCOVERED,
                                "Services and characteristics have not been discovered for this device.".to_string(),
                            )
                        } else {
                            (
                                ERR_CHARACTERISTIC_NOT_FOUND,
                                format!("Characteristic {} not found.", target_uuid_str),
                            )
                        };
                        fire_error_for_device(
                            &callbacks,
                            &target_id,
                            error_code,
                            Some(&parsed_uuid),
                            &message,
                        );
                        if let (Ok(c_id), Ok(c_uuid)) =
                            (cstring(&target_id), cstring(&target_uuid_str))
                        {
                            fire(&callbacks, |cb| {
                                (cb.on_subscribe_complete)(c_id.as_ptr(), c_uuid.as_ptr(), false)
                            });
                        }
                    }
                }
            }
            None => {
                fire_error_for_device(
                    &callbacks,
                    &target_id,
                    ERR_DEVICE_NOT_FOUND,
                    None,
                    "Device not found in cache. Cannot subscribe.",
                );
                if let (Ok(c_id), Ok(c_uuid)) = (cstring(&target_id), cstring(&target_uuid_str)) {
                    fire(&callbacks, |cb| {
                        (cb.on_subscribe_complete)(c_id.as_ptr(), c_uuid.as_ptr(), false)
                    });
                }
            }
        }
    });
    SUCCESS
}

// Unsubscribes from notifications or indications for a characteristic.
//
// Success is reported via `on_unsubscribe_complete`.
//
// # Safety
// `id` and `characteristics_uuid` must be null or point to valid, NUL-terminated
// UTF-8 C strings for the duration of this call.
//
// # Arguments
// * `id` - Pointer to the C-string device ID.
// * `characteristics_uuid` - Pointer to the C-string UUID of the characteristic.
//
// # Returns
// * `SUCCESS` on success (unsubscription started).
// * `ERR_NULL_POINTER` if arguments are null.
// * `ERR_INVALID_UTF8_ID` if the ID string is invalid UTF-8.
// * `ERR_INVALID_UTF8_UUID` if the UUID string is invalid UTF-8.
// * `ERR_INVALID_UUID_FORMAT` if the UUID could not be parsed.
// * `ERR_NOT_INITIALIZED` if not initialized.
// * `ERR_SHUTDOWN` if the system is shut down.
#[unsafe(no_mangle)]
pub extern "C" fn blue_tooth_unsubscribe(
    id: *const c_char,
    characteristics_uuid: *const c_char,
) -> i32 {
    if SHUTDOWN.load(Ordering::SeqCst) {
        return ERR_SHUTDOWN;
    }
    if id.is_null() || characteristics_uuid.is_null() {
        return ERR_NULL_POINTER;
    }
    let target_id = unsafe {
        match std::ffi::CStr::from_ptr(id).to_str() {
            Ok(s) => s.to_string(),
            Err(_) => return ERR_INVALID_UTF8_ID,
        }
    };
    let target_uuid_str = unsafe {
        match std::ffi::CStr::from_ptr(characteristics_uuid).to_str() {
            Ok(s) => s.to_string(),
            Err(_) => return ERR_INVALID_UTF8_UUID,
        }
    };
    let parsed_uuid = match uuid::Uuid::parse_str(&target_uuid_str) {
        Ok(u) => u,
        Err(_) => return ERR_INVALID_UUID_FORMAT,
    };
    let Some(bluetooth_state) = lock_bluetooth_state() else {
        eprintln!("Error: BluetoothState was not initialized");
        return ERR_NOT_INITIALIZED;
    };
    let Some(runtime) = bluetooth_state.runtime_handle() else {
        return ERR_NOT_INITIALIZED;
    };
    let callbacks: BlueToothCallbacks = bluetooth_state.callbacks;
    runtime.spawn(async move {
        let target_peripheral = get_cached_peripheral(&target_id);
        match target_peripheral {
            Some(peripheral) => {
                let characteristics = peripheral.characteristics();
                let services_not_discovered = characteristics.is_empty();
                let characteristic = characteristics.into_iter().find(|c| c.uuid == parsed_uuid);
                match characteristic {
                    Some(c) => {
                        match peripheral.unsubscribe(&c).await {
                            Ok(()) => {
                                if let (Ok(c_id), Ok(c_uuid)) =
                                    (cstring(&target_id), cstring(&target_uuid_str))
                                {
                                    fire(&callbacks, |cb| {
                                        (cb.on_unsubscribe_complete)(
                                            c_id.as_ptr(),
                                            c_uuid.as_ptr(),
                                            true,
                                        )
                                    });
                                }
                                // Atomically remove characteristic and extract listener if set becomes empty
                                let task_to_await = {
                                    let Some(map) = DEVICE_SUBSCRIPTIONS.get() else {
                                        return;
                                    };
                                    let mut lock = map.write().unwrap_or_else(|p| p.into_inner());
                                    if let Some(entry) = lock.get_mut(&target_id) {
                                        entry.chars.remove(&parsed_uuid);
                                        if entry.chars.is_empty() {
                                            // All characteristics unsubscribed: take the listener and purge the entry
                                            let removed_state = lock.remove(&target_id).unwrap();
                                            if let Some(guard) = removed_state.listener {
                                                let _ = guard.cancel_tx.send(true);
                                                guard.task
                                            } else {
                                                None
                                            }
                                        } else {
                                            None
                                        }
                                    } else {
                                        None
                                    }
                                };
                                // Await the relay exit outside the lock so the old listener never overlaps
                                if let Some(task) = task_to_await {
                                    let _ =
                                        tokio::time::timeout(LISTENER_TEARDOWN_TIMEOUT, task).await;
                                }
                            }
                            Err(e) => {
                                fire_error_for_device(
                                    &callbacks,
                                    &target_id,
                                    classify(&e, ERR_UNSUBSCRIBE_FAILED),
                                    Some(&parsed_uuid),
                                    &format!(
                                        "Failed to unsubscribe from {}: {}",
                                        target_uuid_str, e
                                    ),
                                );
                                if let (Ok(c_id), Ok(c_uuid)) =
                                    (cstring(&target_id), cstring(&target_uuid_str))
                                {
                                    fire(&callbacks, |cb| {
                                        (cb.on_unsubscribe_complete)(
                                            c_id.as_ptr(),
                                            c_uuid.as_ptr(),
                                            false,
                                        )
                                    });
                                }
                            }
                        }
                    }
                    None => {
                        let (error_code, message) = if services_not_discovered {
                            (
                                ERR_SERVICES_NOT_DISCOVERED,
                                "Services and characteristics have not been discovered for this device.".to_string(),
                            )
                        } else {
                            (
                                ERR_CHARACTERISTIC_NOT_FOUND,
                                format!("Characteristic {} not found.", target_uuid_str),
                            )
                        };
                        fire_error_for_device(
                            &callbacks,
                            &target_id,
                            error_code,
                            Some(&parsed_uuid),
                            &message,
                        );
                        if let (Ok(c_id), Ok(c_uuid)) =
                            (cstring(&target_id), cstring(&target_uuid_str))
                        {
                            fire(&callbacks, |cb| {
                                (cb.on_unsubscribe_complete)(c_id.as_ptr(), c_uuid.as_ptr(), false)
                            });
                        }
                    }
                }
            }
            None => {
                fire_error_for_device(
                    &callbacks,
                    &target_id,
                    ERR_DEVICE_NOT_FOUND,
                    None,
                    "Device not found in cache. Cannot unsubscribe.",
                );
                if let (Ok(c_id), Ok(c_uuid)) = (cstring(&target_id), cstring(&target_uuid_str)) {
                    fire(&callbacks, |cb| {
                        (cb.on_unsubscribe_complete)(c_id.as_ptr(), c_uuid.as_ptr(), false)
                    });
                }
            }
        }
    });
    SUCCESS
}

// Shuts down the native Bluetooth runtime.
// Cancels every pending notification listener, explicitly disconnects cached
// peripherals that are (or were) connected, stops the scan, clears the caches
// and aborts the scan event loop, and sets a shutdown flag that suppresses every
// further callback invocation. Terminal: after this call the native side stays
// shut down and [`blue_tooth_initialize`] cannot be called again.
//
// The explicit disconnect matters on systems where the BLE stack outlives this
// process (notably BlueZ on Linux, where bluetoothd keeps the link until it is
// told to disconnect). Relying on dropping the Peripheral handles leaves the
// sensor connected, so it stops advertising and cannot be reconnected after a
// restart until its supervision timeout expires.
//
// When called from a plain FFI thread (the normal case) this call blocks until
// the cleanup has run and the runtime is stopped, so on return no worker thread
// remains that could invoke a JNA callback while the JVM is tearing down. When
// called from inside a JNA callback (i.e. from a Tokio worker thread) blocking
// is impossible, so the runtime and cleanup are handed to a detached thread;
// route such calls through a dedicated thread (see BluetoothManager.shutdown)
// so the blocking path is the one that runs.
//
// One exception to "no further callbacks fire": a JNA callback already invoked
// when SHUTDOWN is set (`fire` checks the flag at invocation start) runs to
// completion on its caller's thread and cannot be cancelled mid-call. The Java
// side must tolerate this last in-flight callback, which the JNA callbacks
// already do (they only copy data during the call and never retain pointers).
#[unsafe(no_mangle)]
pub extern "C" fn blue_tooth_shutdown() -> i32 {
    // Idempotent: a shutdown that repeats after a completed one is a no-op,
    // reported as SUCCESS rather than a misleading "not initialized" error.
    if SHUTDOWN.load(Ordering::SeqCst) {
        return SUCCESS;
    }

    let Some(mut bluetooth_state) = lock_bluetooth_state() else {
        return ERR_NOT_INITIALIZED;
    };

    SHUTDOWN.store(true, Ordering::SeqCst);
    SCAN_ACTIVE.store(false, Ordering::SeqCst);
    if let Some(gate) = CONNECT_GATE.get() {
        gate.close();
    }

    // Stop delivering device events: the scan loop task is cancelled at its next
    // await point (abort is non-blocking and safe to call from any thread).
    abort_scan_loop();

    // Take the runtime out of the state so it can be stopped (and dropped) once
    // the cleanup has run.
    let Some(runtime) = bluetooth_state.runtime.take() else {
        // Only reachable if a concurrent shutdown drained the runtime between
        // the flag check above and acquiring the state lock: treat as done.
        return SUCCESS;
    };

    // Release the state lock before the blocking phases below. Keeping the
    // guard here would stall every in-flight operation task still waiting on
    // this mutex for the whole teardown, and a worker thread parked inside
    // `state.lock()` keeps the runtime from going idle -- making
    // shutdown_timeout pay its full timeout. Nothing after this point needs
    // the state: later entrants fail fast on the SHUTDOWN check or find the
    // runtime absent.
    drop(bluetooth_state);

    // block_on cannot be entered from a thread that is already driving this
    // runtime (i.e. a JNA callback dispatched from a worker task); in that case
    // hand the runtime and cleanup to a plain thread instead of leaking the
    // runtime. Route such calls to a dedicated thread (see
    // BluetoothManager.shutdown) so the blocking path below is the one that runs.
    if Handle::try_current().is_ok() {
        let spawn_result = std::thread::Builder::new()
            .name("btleplug-native-shutdown-cleanup".to_string())
            .spawn(move || {
                runtime.block_on(shutdown_cleanup());
                runtime.shutdown_timeout(SHUTDOWN_TIMEOUT);
            });
        if let Err(error) = spawn_result {
            eprintln!("Failed to start shutdown cleanup thread: {}", error);
        }
        return SUCCESS;
    }

    runtime.block_on(shutdown_cleanup());

    // Stop the runtime so no worker thread remains that could invoke a JNA
    // callback after this function returns. Dropping the runtime afterwards is
    // safe here because this thread is outside the runtime.
    runtime.shutdown_timeout(SHUTDOWN_TIMEOUT);

    SUCCESS
}

// Upper bound for stopping the runtime on the synchronous shutdown path.
const SHUTDOWN_TIMEOUT: Duration = Duration::from_secs(5);

// Upper bound for each cleanup step. Steps run in parallel and each has its own
// timeout so a wedged stop_scan or disconnect cannot skip the remaining work.
const SHUTDOWN_STEP_TIMEOUT: Duration = Duration::from_secs(3);

// Helper: take the cached adapter without awaiting while the lock is held.
// Poisoned locks are recovered from: shutdown must never skip work because an
// unrelated task panicked earlier.
fn take_cached_adapter() -> Option<btleplug::platform::Adapter> {
    let cache = ADAPTER.get()?;
    let mut write_lock = cache
        .write()
        .unwrap_or_else(|poisoned| poisoned.into_inner());
    write_lock.take()
}

// Helper: drain the peripheral cache so the handles can be disconnected and dropped.
fn take_cached_peripherals() -> Vec<(String, Peripheral)> {
    let Some(cache) = PERIPHERALS.get() else {
        return Vec::new();
    };
    let mut write_lock = cache
        .write()
        .unwrap_or_else(|poisoned| poisoned.into_inner());
    write_lock.drain().collect()
}

// Drain and return all active subscriptions
fn take_active_subscriptions() -> HashMap<String, HashSet<uuid::Uuid>> {
    let Some(map) = DEVICE_SUBSCRIPTIONS.get() else {
        return HashMap::new();
    };
    let mut write_lock = map.write().unwrap_or_else(|poisoned| poisoned.into_inner());
    write_lock
        .drain()
        .map(|(id, state)| (id, state.chars))
        .collect()
}

// Helper: signal every notification relay to stop.
fn cancel_notification_listeners() {
    if let Some(map) = DEVICE_SUBSCRIPTIONS.get() {
        let mut write_lock = map.write().unwrap_or_else(|poisoned| poisoned.into_inner());
        // Signal-only: shutdown is terminal and the SHUTDOWN flag suppresses new
        // callbacks, so awaiting each relay's exit is unnecessary here;
        // the runtime shutdown reaps any remaining relay tasks.
        for (_, state) in write_lock.drain() {
            if let Some(guard) = state.listener {
                let _ = guard.cancel_tx.send(true);
            }
        }
    }
}

// Helper: disconnect the given peripherals concurrently, each with its own
// bounded timeout. Disconnect is attempted without an is_connected check: the
// per-object flag can be stale, and BlueZ can still hold a system-wide link.
async fn disconnect_peripherals(peripherals: Vec<Peripheral>) {
    let disconnects = peripherals.into_iter().map(|peripheral| async move {
        match tokio::time::timeout(SHUTDOWN_STEP_TIMEOUT, peripheral.disconnect()).await {
            Ok(Ok(())) => {}
            Ok(Err(btleplug::Error::NotConnected)) => {}
            Ok(Err(error)) => {
                eprintln!("Shutdown: failed to disconnect peripheral: {}", error);
            }
            Err(_) => {
                eprintln!(
                    "Shutdown: peripheral disconnect timed out after {} seconds",
                    SHUTDOWN_STEP_TIMEOUT.as_secs()
                );
            }
        }
    });

    futures::future::join_all(disconnects).await;
}

// Helper: concurrently unsubscribes all active characteristics on cached
// peripherals before disconnecting during shutdown so CCCDs are disabled
// cleanly, bounding each unsubscribe by `SHUTDOWN_STEP_TIMEOUT`.
async fn unsubscribe_active_characteristics(
    peripherals: &[(String, Peripheral)],
    active_subs: &HashMap<String, HashSet<uuid::Uuid>>,
) {
    let unsubs = peripherals.iter().filter_map(|(device_id, peripheral)| {
        let uuids = active_subs.get(device_id)?;
        if uuids.is_empty() {
            return None;
        }
        // Find matching characteristic objects on the peripheral
        let chars = peripheral.characteristics();
        let target_chars: Vec<_> = chars
            .into_iter()
            .filter(|c| uuids.contains(&c.uuid))
            .collect();
        if target_chars.is_empty() {
            return None;
        }
        Some(async move {
            let per_char_unsubs = target_chars.into_iter().map(|c| async move {
                // Bound each unsubscribe so a wedged peripheral cannot hold up shutdown
                let _ =
                    tokio::time::timeout(SHUTDOWN_STEP_TIMEOUT, peripheral.unsubscribe(&c)).await;
            });
            futures::future::join_all(per_char_unsubs).await;
        })
    });
    futures::future::join_all(unsubs).await;
}

// Helper: clear all shutdown-visible state. Best effort per map; a poisoned or
// contended lock must never prevent the other caches from being cleared.
fn clear_shutdown_caches() {
    if let Some(cache) = PERIPHERALS.get() {
        cache
            .write()
            .unwrap_or_else(|poisoned| poisoned.into_inner())
            .clear();
    }
    if let Some(map) = DEVICE_SUBSCRIPTIONS.get() {
        map.write()
            .unwrap_or_else(|poisoned| poisoned.into_inner())
            .clear();
    }
    if let Some(adapter_cache) = ADAPTER.get() {
        *adapter_cache
            .write()
            .unwrap_or_else(|poisoned| poisoned.into_inner()) = None;
    }
    if let Some(handle_cache) = SCAN_LOOP_TASK.get() {
        handle_cache
            .write()
            .unwrap_or_else(|poisoned| poisoned.into_inner())
            .take();
    }
}

// Disconnects connected peripherals, stops scanning and clears the caches.
// Cancellation and stopping the scan run to completion independently: the
// disconnects are not allowed to be skipped because stop_scan hangs, and the
// cache clear always runs afterwards. Blocking std::sync locks are used
// deliberately: this runs on the shutdown path, where waiting (bounded by the
// per-step timeouts) is acceptable and silently skipping the work is not.
async fn shutdown_cleanup() {
    // 1. Stop background notification relay tasks
    cancel_notification_listeners();
    let adapter = take_cached_adapter();
    let peripherals = take_cached_peripherals(); // Vec<(String, Peripheral)>
    let active_subs = take_active_subscriptions();
    let connected_ids = take_connected_devices(); // HashSet<String>
    // 2. Unsubscribe active characteristics on connected peripherals first
    unsubscribe_active_characteristics(&peripherals, &active_subs).await;
    // 3. Filter peripherals: only disconnect devices that were connected in this session,
    // have active subscriptions, or report as connected to the OS.
    let mut to_disconnect = Vec::new();
    for (device_id, peripheral) in peripherals {
        let was_connected_in_session =
            connected_ids.contains(&device_id) || active_subs.contains_key(&device_id);

        if was_connected_in_session {
            // Definitely connected in this session; disconnect even if is_connected is stale
            to_disconnect.push(peripheral);
        } else if let Ok(true) = peripheral.is_connected().await {
            // Connected outside this session (e.g. system-wide link)
            to_disconnect.push(peripheral);
        }
        // Unconnected scanned devices are ignored!
    }
    // 4. Concurrently stop scanning and disconnect ONLY the connected peripherals
    let stop_scan = async {
        if let Some(adapter) = adapter {
            let _ = tokio::time::timeout(SHUTDOWN_STEP_TIMEOUT, adapter.stop_scan()).await;
        }
    };
    tokio::join!(stop_scan, disconnect_peripherals(to_disconnect));
    // 5. Clean up any remaining cache entries
    clear_shutdown_caches();
}

#[cfg(test)]
mod tests {
    use super::*;

    // ---- FFI argument validation and helper tests ---------------------------

    #[test]
    fn empty_slice_yields_null_pointer() {
        let empty: Vec<u8> = Vec::new();
        assert!(ptr_or_null(&empty).is_null());

        let empty_ref: &[u8] = &[];
        assert!(ptr_or_null(empty_ref).is_null());
    }

    #[test]
    fn non_empty_slice_yields_valid_pointer() {
        let data = vec![1u8, 2, 3];
        let ptr = ptr_or_null(&data);
        assert!(!ptr.is_null());
        assert_eq!(unsafe { *ptr }, 1);
    }

    #[test]
    fn cstring_accepts_valid_string() {
        assert!(cstring("valid").is_ok());
        assert!(cstring("").is_ok());
    }

    #[test]
    fn cstring_rejects_interior_nul() {
        assert!(cstring("bad\0nul").is_err());
    }

    #[test]
    fn write_rejects_null_arguments() {
        let id = c"device-1";
        let uuid = c"00002a19-0000-1000-8000-00805f9b34fb";
        let data = [0x01u8, 0x02];

        assert_eq!(
            blue_tooth_write_characteristic(ptr::null(), uuid.as_ptr(), data.as_ptr(), 2),
            ERR_NULL_POINTER
        );
        assert_eq!(
            blue_tooth_write_characteristic(id.as_ptr(), ptr::null(), data.as_ptr(), 2),
            ERR_NULL_POINTER
        );
        assert_eq!(
            blue_tooth_write_characteristic(id.as_ptr(), uuid.as_ptr(), ptr::null(), 2),
            ERR_NULL_POINTER
        );
    }

    #[test]
    fn write_rejects_zero_len() {
        let id = c"device-1";
        let uuid = c"00002a19-0000-1000-8000-00805f9b34fb";
        let data = [0x01u8, 0x02];

        assert_eq!(
            blue_tooth_write_characteristic(id.as_ptr(), uuid.as_ptr(), data.as_ptr(), 0),
            ERR_INVALID_WRITE_LEN
        );
    }

    #[test]
    fn write_rejects_oversized_len() {
        let id = c"device-1";
        let uuid = c"00002a19-0000-1000-8000-00805f9b34fb";
        let data = [0x01u8];

        assert_eq!(
            blue_tooth_write_characteristic(
                id.as_ptr(),
                uuid.as_ptr(),
                data.as_ptr(),
                (MAX_WRITE_LEN as u32) + 1
            ),
            ERR_INVALID_WRITE_LEN
        );
    }

    #[test]
    fn write_rejects_invalid_uuid() {
        let id = c"device-1";
        let data = [0x01u8];

        assert_eq!(
            blue_tooth_write_characteristic(id.as_ptr(), c"not-a-uuid".as_ptr(), data.as_ptr(), 1),
            ERR_INVALID_UUID_FORMAT
        );
    }

    #[test]
    fn read_rejects_null_id() {
        let uuid = c"00002a19-0000-1000-8000-00805f9b34fb";
        assert_eq!(
            blue_tooth_read_characteristic(ptr::null(), uuid.as_ptr()),
            ERR_NULL_POINTER
        );
    }

    #[test]
    fn read_rejects_invalid_uuid() {
        let id = c"device-1";
        assert_eq!(
            blue_tooth_read_characteristic(id.as_ptr(), c"not-a-uuid".as_ptr()),
            ERR_INVALID_UUID_FORMAT
        );
    }

    #[test]
    fn connect_rejects_invalid_utf8_id() {
        let invalid = c"\xFF\xFE";
        assert_eq!(blue_tooth_connect(invalid.as_ptr()), ERR_INVALID_UTF8_ID);
    }

    #[test]
    fn initialize_rejects_null_callbacks() {
        assert_eq!(
            unsafe { blue_tooth_initialize(ptr::null()) },
            ERR_NULL_POINTER
        );
    }

    #[test]
    fn scan_requires_initialization() {
        assert_eq!(blue_tooth_start_scan(), ERR_NOT_INITIALIZED);
        assert_eq!(blue_tooth_stop_scan(), ERR_NOT_INITIALIZED);
    }

    #[test]
    fn id_only_entry_points_validate_args_and_init() {
        let valid_id = c"device-1";
        let invalid_utf8 = c"\xFF\xFE";
        let entry_points: [extern "C" fn(*const c_char) -> i32; 3] = [
            blue_tooth_connect,
            blue_tooth_disconnect,
            blue_tooth_discover_characteristics,
        ];

        for func in entry_points {
            assert_eq!(func(ptr::null()), ERR_NULL_POINTER);
            assert_eq!(func(invalid_utf8.as_ptr()), ERR_INVALID_UTF8_ID);
            assert_eq!(func(valid_id.as_ptr()), ERR_NOT_INITIALIZED);
        }
    }

    #[test]
    fn characteristic_entry_points_validate_args_and_init() {
        let valid_id = c"device-1";
        let valid_uuid = c"00002a19-0000-1000-8000-00805f9b34fb";
        let invalid_utf8 = c"\xFF\xFE";
        let invalid_uuid = c"not-a-uuid";
        let entry_points: [extern "C" fn(*const c_char, *const c_char) -> i32; 3] = [
            blue_tooth_read_characteristic,
            blue_tooth_subscribe,
            blue_tooth_unsubscribe,
        ];

        for func in entry_points {
            assert_eq!(func(ptr::null(), valid_uuid.as_ptr()), ERR_NULL_POINTER);
            assert_eq!(func(valid_id.as_ptr(), ptr::null()), ERR_NULL_POINTER);
            assert_eq!(
                func(invalid_utf8.as_ptr(), valid_uuid.as_ptr()),
                ERR_INVALID_UTF8_ID
            );
            assert_eq!(
                func(valid_id.as_ptr(), invalid_utf8.as_ptr()),
                ERR_INVALID_UTF8_UUID
            );
            assert_eq!(
                func(valid_id.as_ptr(), invalid_uuid.as_ptr()),
                ERR_INVALID_UUID_FORMAT
            );
            assert_eq!(
                func(valid_id.as_ptr(), valid_uuid.as_ptr()),
                ERR_NOT_INITIALIZED
            );
        }
    }

    #[test]
    fn write_validates_utf8_max_len_and_init() {
        let valid_id = c"device-1";
        let valid_uuid = c"00002a19-0000-1000-8000-00805f9b34fb";
        let invalid_utf8 = c"\xFF\xFE";
        let max_payload = vec![0x55u8; MAX_WRITE_LEN];

        assert_eq!(
            blue_tooth_write_characteristic(
                invalid_utf8.as_ptr(),
                valid_uuid.as_ptr(),
                max_payload.as_ptr(),
                1
            ),
            ERR_INVALID_UTF8_ID
        );
        assert_eq!(
            blue_tooth_write_characteristic(
                valid_id.as_ptr(),
                invalid_utf8.as_ptr(),
                max_payload.as_ptr(),
                1
            ),
            ERR_INVALID_UTF8_UUID
        );
        assert_eq!(
            blue_tooth_write_characteristic(
                valid_id.as_ptr(),
                valid_uuid.as_ptr(),
                max_payload.as_ptr(),
                MAX_WRITE_LEN as u32
            ),
            ERR_NOT_INITIALIZED
        );
    }

    // ---- DataReceivedCallBack: fires exactly once per event -----------------
    //
    // `blue_tooth_subscribe` can't be driven end-to-end here: it needs a real
    // `btleplug::platform::Peripheral` backed by an OS Bluetooth stack. Instead
    // these tests exercise the two pieces of logic that together decide how
    // many times `on_data_received` fires per BLE event:
    //   1. `register_listener_if_absent` -- guarantees only one listener ever
    //      runs per device, even if the device is subscribed to more than one
    //      characteristic (a second, redundant listener would double-fire the
    //      callback for every event, since btleplug delivers all of a
    //      device's notifications on one stream).
    //   2. `relay_notifications` -- the loop that turns stream items into
    //      callback invocations, one-for-one.

    use std::sync::atomic::AtomicU32;

    // Thread-local, NOT a shared `static`: `cargo test` runs different test
    // functions concurrently on different OS threads, and a `#[tokio::test]`
    // body runs entirely on the one thread the harness gave that test (the
    // default `current_thread` runtime never hops threads). A single shared
    // counter would let one test's increments/reset land in the middle of
    // another test's run; this way each test only ever sees its own count.
    thread_local! {
        static TEST_DATA_RECEIVED_COUNT: AtomicU32 = const { AtomicU32::new(0) };
    }

    fn reset_data_received_count() {
        TEST_DATA_RECEIVED_COUNT.with(|c| c.store(0, Ordering::SeqCst));
    }

    fn data_received_count() -> u32 {
        TEST_DATA_RECEIVED_COUNT.with(|c| c.load(Ordering::SeqCst))
    }

    extern "C" fn counting_data_received(
        _id: *const c_char,
        _uuid: *const c_char,
        _data: *const c_uchar,
        _len: u32,
    ) {
        TEST_DATA_RECEIVED_COUNT.with(|c| c.fetch_add(1, Ordering::SeqCst));
    }

    // No-op FFI callback stubs used to populate `BlueToothCallbacks` in unit tests.
    extern "C" fn noop_device_found(
        _id: *const c_char,
        _name: *const c_char,
        _rssi: i16,
        _services: *const *const c_char,
        _count: u32,
    ) {
    }
    extern "C" fn noop_connection(_id: *const c_char, _connected: bool) {}
    extern "C" fn noop_discovery(_id: *const c_char, _json: *const c_char) {}
    extern "C" fn noop_write_complete(
        _id: *const c_char,
        _uuid: *const c_char,
        _data: *const c_uchar,
        _len: u32,
    ) {
    }
    extern "C" fn noop_data_read(
        _id: *const c_char,
        _uuid: *const c_char,
        _data: *const c_uchar,
        _len: u32,
    ) {
    }
    extern "C" fn noop_subscribe_complete(
        _id: *const c_char,
        _uuid: *const c_char,
        _success: bool,
    ) {
    }
    extern "C" fn noop_unsubscribe_complete(
        _id: *const c_char,
        _uuid: *const c_char,
        _success: bool,
    ) {
    }
    extern "C" fn noop_error(
        _id: *const c_char,
        _uuid: *const c_char,
        _error_code: u32,
        _msg: *const c_char,
    ) {
    }

    fn test_callbacks() -> BlueToothCallbacks {
        BlueToothCallbacks {
            on_device_found: noop_device_found,
            on_connection_state: noop_connection,
            on_discovery_complete: noop_discovery,
            on_write_complete: noop_write_complete,
            on_data_read: noop_data_read,
            on_data_received: counting_data_received,
            on_subscribe_complete: noop_subscribe_complete,
            on_unsubscribe_complete: noop_unsubscribe_complete,
            on_error: noop_error,
        }
    }

    // A minimal stand-in for `btleplug::api::ValueNotification`, so these
    // tests don't depend on that struct's exact fields (they differ across
    // btleplug versions).
    struct FakeNotification {
        uuid: uuid::Uuid,
        value: Vec<u8>,
    }

    impl NotificationValue for FakeNotification {
        fn characteristic_uuid(&self) -> uuid::Uuid {
            self.uuid
        }
        fn payload(&self) -> &[u8] {
            &self.value
        }
    }

    #[test]
    fn connect_reservation_serializes_attempts_per_device() {
        let first = ConnectReservation::acquire("reservation-test-device")
            .expect("first connect attempt must be admitted");
        assert!(
            ConnectReservation::acquire("reservation-test-device").is_none(),
            "a second concurrent connect for the same device must be rejected"
        );
        assert!(
            ConnectReservation::acquire("reservation-test-other-device").is_some(),
            "a different device must not be blocked"
        );

        drop(first);
        assert!(
            ConnectReservation::acquire("reservation-test-device").is_some(),
            "the reservation must be released when its guard is dropped"
        );
    }

    #[tokio::test]
    async fn connect_gate_serializes_in_fifo_order() {
        let active = std::sync::Arc::new(AtomicUsize::new(0));
        let max_active = std::sync::Arc::new(AtomicUsize::new(0));
        let order = std::sync::Arc::new(Mutex::new(Vec::new()));

        let initial_permit = connect_gate()
            .acquire()
            .await
            .expect("initial connect gate permit must be acquired");

        let spawn_waiter = |id: usize| {
            let active = active.clone();
            let max_active = max_active.clone();
            let order = order.clone();
            tokio::spawn(async move {
                let _permit = connect_gate()
                    .acquire()
                    .await
                    .expect("waiter must acquire connect gate permit");
                let now_active = active.fetch_add(1, Ordering::SeqCst) + 1;
                max_active.fetch_max(now_active, Ordering::SeqCst);
                order.lock().unwrap().push(id);
                tokio::task::yield_now().await;
                active.fetch_sub(1, Ordering::SeqCst);
            })
        };

        let first = spawn_waiter(1);
        tokio::task::yield_now().await;
        let second = spawn_waiter(2);
        tokio::task::yield_now().await;

        drop(initial_permit);
        first.await.unwrap();
        second.await.unwrap();

        assert_eq!(max_active.load(Ordering::SeqCst), 1);
        assert_eq!(*order.lock().unwrap(), vec![1, 2]);
    }

    #[tokio::test]
    async fn connect_gate_releases_permit_on_abort_and_panic() {
        let started = std::sync::Arc::new(tokio::sync::Notify::new());
        let started_task = started.clone();

        let aborted_handle = tokio::spawn(async move {
            let _permit = connect_gate().acquire().await.unwrap();
            started_task.notify_one();
            std::future::pending::<()>().await;
        });

        started.notified().await;
        aborted_handle.abort();
        let _ = aborted_handle.await;

        let panicking_handle = tokio::spawn(async move {
            let _permit = connect_gate().acquire().await.unwrap();
            panic!("simulated failure while holding connect gate");
        });
        let _ = panicking_handle.await;

        let reacquired = tokio::time::timeout(Duration::from_secs(1), connect_gate().acquire())
            .await
            .expect("connect gate permit must not leak after abort or panic")
            .expect("connect gate must remain open");
        drop(reacquired);
    }

    #[tokio::test]
    async fn closed_connect_gate_rejects_queued_waiter() {
        let gate = std::sync::Arc::new(Semaphore::new(1));
        let permit = gate.acquire().await.unwrap();

        let waiter_gate = gate.clone();
        let waiter = tokio::spawn(async move { waiter_gate.acquire().await.is_ok() });
        tokio::task::yield_now().await;

        gate.close();
        drop(permit);

        assert!(
            !waiter.await.unwrap(),
            "closing the gate must reject queued waiters instead of proceeding unguarded"
        );
    }

    #[test]
    fn second_subscribe_on_already_subscribed_device_gets_no_listener() {
        let subs_map: RwLock<HashMap<String, DeviceSubscriptionState>> =
            RwLock::new(HashMap::new());
        let device_id = "device-under-test";
        let char_a = uuid::Uuid::new_v4();
        let char_b = uuid::Uuid::new_v4();

        // First subscription (e.g. to characteristic A) starts the one
        // listener this device will have while it has any active subscription.
        let first = register_listener_if_absent(&subs_map, device_id, char_a);
        assert!(
            first.is_some(),
            "first subscription on a device must start a listener"
        );

        // Second subscription while the device already has an active
        // subscription (e.g. to characteristic B): must NOT get a listener,
        // or every BLE event on this device would be delivered twice.
        let second = register_listener_if_absent(&subs_map, device_id, char_b);
        assert!(
            second.is_none(),
            "a device with an active subscription must not get a second listener"
        );
    }

    #[tokio::test]
    async fn relay_notifications_fires_callback_exactly_once_per_event() {
        reset_data_received_count();
        let (_cancel_tx, cancel_rx) = watch::channel(false);

        let events = vec![
            FakeNotification {
                uuid: uuid::Uuid::new_v4(),
                value: vec![1],
            },
            FakeNotification {
                uuid: uuid::Uuid::new_v4(),
                value: vec![2],
            },
            FakeNotification {
                uuid: uuid::Uuid::new_v4(),
                value: vec![3],
            },
        ];
        let stream = futures::stream::iter(events);

        relay_notifications(stream, cancel_rx, "device-1".to_string(), test_callbacks()).await;

        assert_eq!(data_received_count(), 3);
    }

    #[tokio::test]
    async fn data_received_fires_once_per_event_when_device_has_active_subscription() {
        reset_data_received_count();

        let subs_map: RwLock<HashMap<String, DeviceSubscriptionState>> =
            RwLock::new(HashMap::new());
        let device_id = "aa:bb:cc:dd:ee:ff";
        let char_a = uuid::Uuid::new_v4();
        let char_b = uuid::Uuid::new_v4();

        // Subscribe once (characteristic A) -> this is the device's active
        // subscription, and it gets the one real listener.
        let (first_rx, _first_generation) =
            register_listener_if_absent(&subs_map, device_id, char_a)
                .expect("first subscription on a device must start a listener");

        // Subscribe again while the device already has an active subscription
        // (characteristic B): rejected, so only one relay ever runs for it.
        let second_rx = register_listener_if_absent(&subs_map, device_id, char_b);
        assert!(second_rx.is_none());

        // Drive the single active relay with a couple of BLE events...
        let events = vec![
            FakeNotification {
                uuid: uuid::Uuid::new_v4(),
                value: vec![0xAA],
            },
            FakeNotification {
                uuid: uuid::Uuid::new_v4(),
                value: vec![0xBB],
            },
        ];
        let stream = futures::stream::iter(events);
        relay_notifications(stream, first_rx, device_id.to_string(), test_callbacks()).await;

        // ...and confirm on_data_received fired exactly once per event, not
        // twice, which is what a duplicate listener would have caused.
        assert_eq!(data_received_count(), 2);
    }

    #[tokio::test]
    async fn relay_notifications_stops_firing_after_cancellation() {
        reset_data_received_count();
        let (cancel_tx, cancel_rx) = watch::channel(false);

        // A stream that never yields on its own; only the cancel signal
        // should be able to end the relay.
        let stream = futures::stream::pending::<FakeNotification>();

        cancel_tx.send(true).unwrap();
        relay_notifications(stream, cancel_rx, "device-2".to_string(), test_callbacks()).await;

        assert_eq!(data_received_count(), 0);
    }

    // ---- Stream-end listener cleanup -----------------------------------------
    //
    // These tests exercise `finish_listener_on_stream_end` against the real
    // global maps (unique device IDs, so concurrently running tests cannot
    // collide), which is the path that keeps a reconnecting device able to
    // restore notification delivery after a link was lost without an
    // observable DeviceDisconnected event.

    #[tokio::test]
    async fn stream_end_cleanup_removes_own_registration() {
        let subs_map = DEVICE_SUBSCRIPTIONS.get_or_init(|| RwLock::new(HashMap::new()));
        let device_id = "relay-cleanup-test-device";
        let char_uuid = uuid::Uuid::new_v4();

        let (cancel_rx, generation) = register_listener_if_absent(subs_map, device_id, char_uuid)
            .expect("listener registration must start");

        // An immediately-ending stream, like a device that dropped the link
        // before delivering anything: the relay runs and exits on its own.
        let stream = futures::stream::iter(Vec::<FakeNotification>::new());
        let cb = test_callbacks();
        let task_device_id = device_id;
        let handle = tokio::spawn(async move {
            relay_notifications(stream, cancel_rx, task_device_id.to_string(), cb).await;
            finish_listener_on_stream_end(task_device_id, generation);
        });
        handle.await.unwrap();

        assert!(
            !subs_map.read().unwrap().contains_key(device_id),
            "the relay's own registration must be removed on stream end"
        );
    }

    #[tokio::test]
    async fn stale_stream_end_cleanup_cannot_remove_newer_listener() {
        let subs_map = DEVICE_SUBSCRIPTIONS.get_or_init(|| RwLock::new(HashMap::new()));
        let device_id = "relay-cleanup-stale-test-device";
        let char_uuid = uuid::Uuid::new_v4();

        let (_old_rx, old_generation) = register_listener_if_absent(subs_map, device_id, char_uuid)
            .expect("old listener registration must start");

        // A teardown removed the old slot and the reconnected device
        // re-subscribed, registering a newer listener: the stale relay's
        // cleanup must not raze it.
        subs_map.write().unwrap().remove(device_id);
        let (_new_rx, new_generation) = register_listener_if_absent(subs_map, device_id, char_uuid)
            .expect("new listener registration must start");

        finish_listener_on_stream_end(device_id, old_generation);

        assert!(
            subs_map.read().unwrap().contains_key(device_id),
            "a stale cleanup must never remove a newer listener"
        );

        // The current listener's own cleanup still works.
        finish_listener_on_stream_end(device_id, new_generation);
        assert!(
            !subs_map.read().unwrap().contains_key(device_id),
            "the matching generation must remove its own registration"
        );
    }

    // Shutdown before any initialization must report ERR_NOT_INITIALIZED. This
    // deliberately does not exercise the initialized path: that would set the
    // terminal SHUTDOWN flag process-wide and invalidate every other test that
    // asserts on entry-point return codes running concurrently in this binary.
    #[test]
    fn shutdown_before_initialization_reports_not_initialized() {
        assert_eq!(blue_tooth_shutdown(), ERR_NOT_INITIALIZED);
    }

    // ---- Read-echo suppression ----------------------------------------------

    #[test]
    fn explicit_read_echo_matches_once_and_ignores_mismatches() {
        let device_id = "read-echo-match-device";
        let char_a = uuid::Uuid::new_v4();
        let char_b = uuid::Uuid::new_v4();

        record_explicit_read(device_id, char_a, &[0x01, 0x02]);

        assert!(!is_read_echo("other-device", char_a, &[0x01, 0x02]));
        assert!(!is_read_echo(device_id, char_b, &[0x01, 0x02]));
        assert!(!is_read_echo(device_id, char_a, &[0x01, 0x03]));

        // First exact match consumes the entry; a duplicate must not be treated as an echo.
        assert!(is_read_echo(device_id, char_a, &[0x01, 0x02]));
        assert!(!is_read_echo(device_id, char_a, &[0x01, 0x02]));
    }

    #[test]
    fn explicit_read_echo_expires_after_window() {
        let device_id = "read-echo-expiry-device";
        let char_uuid = uuid::Uuid::new_v4();

        record_explicit_read(device_id, char_uuid, &[0x42]);
        std::thread::sleep(READ_ECHO_WINDOW + Duration::from_millis(40));

        assert!(!is_read_echo(device_id, char_uuid, &[0x42]));
    }

    #[tokio::test]
    async fn relay_notifications_suppresses_explicit_read_echo_once() {
        reset_data_received_count();
        let device_id = "read-echo-relay-device";
        let char_uuid = uuid::Uuid::new_v4();
        let (_cancel_tx, cancel_rx) = watch::channel(false);

        record_explicit_read(device_id, char_uuid, &[0xAA, 0xBB]);

        let events = vec![
            FakeNotification {
                uuid: char_uuid,
                value: vec![0xAA, 0xBB], // Echo of explicit read -> suppressed
            },
            FakeNotification {
                uuid: char_uuid,
                value: vec![0xAA, 0xBB], // Subsequent identical notification -> delivered
            },
            FakeNotification {
                uuid: char_uuid,
                value: vec![0xCC], // Distinct notification -> delivered
            },
        ];
        let stream = futures::stream::iter(events);

        relay_notifications(stream, cancel_rx, device_id.to_string(), test_callbacks()).await;

        assert_eq!(data_received_count(), 2);
    }

    // ---- Listener rollback and teardown -------------------------------------

    #[test]
    fn rollback_subscription_listener_removes_matching_generation() {
        let subs_map = DEVICE_SUBSCRIPTIONS.get_or_init(|| RwLock::new(HashMap::new()));
        let device_id = "rollback-match-device";
        let char_uuid = uuid::Uuid::new_v4();

        let (_cancel_rx, generation) = register_listener_if_absent(subs_map, device_id, char_uuid)
            .expect("listener registration must start");

        rollback_subscription_listener(device_id, char_uuid, generation);
        assert!(!subs_map.read().unwrap().contains_key(device_id));

        // The device must be able to register a fresh listener afterward.
        let (_retry_rx, retry_gen) = register_listener_if_absent(subs_map, device_id, char_uuid)
            .expect("re-registration after rollback must succeed");
        rollback_subscription_listener(device_id, char_uuid, retry_gen);
    }

    #[test]
    fn rollback_subscription_listener_preserves_newer_listener() {
        let subs_map = DEVICE_SUBSCRIPTIONS.get_or_init(|| RwLock::new(HashMap::new()));
        let device_id = "rollback-stale-device";
        let char_a = uuid::Uuid::new_v4();
        let char_b = uuid::Uuid::new_v4();

        let (_old_rx, old_gen) = register_listener_if_absent(subs_map, device_id, char_a)
            .expect("old listener registration must start");

        // Simulate teardown + new subscription before the stale rollback runs.
        subs_map.write().unwrap().remove(device_id);
        let (_new_rx, new_gen) = register_listener_if_absent(subs_map, device_id, char_b)
            .expect("new listener registration must start");

        rollback_subscription_listener(device_id, char_a, old_gen);

        {
            let lock = subs_map.read().unwrap();
            let entry = lock
                .get(device_id)
                .expect("newer listener entry must remain registered");
            assert!(entry.chars.contains(&char_b));
            assert!(
                entry
                    .listener
                    .as_ref()
                    .is_some_and(|g| g.generation == new_gen)
            );
        }

        rollback_subscription_listener(device_id, char_b, new_gen);
    }

    #[tokio::test]
    async fn attach_and_teardown_listener_cancels_relay_and_clears_entry() {
        let subs_map = DEVICE_SUBSCRIPTIONS.get_or_init(|| RwLock::new(HashMap::new()));
        let device_id = "teardown-relay-device";
        let char_uuid = uuid::Uuid::new_v4();

        let (cancel_rx, generation) = register_listener_if_absent(subs_map, device_id, char_uuid)
            .expect("listener registration must start");

        let stream = futures::stream::pending::<FakeNotification>();
        let handle = tokio::spawn(async move {
            relay_notifications(stream, cancel_rx, device_id.to_string(), test_callbacks()).await;
        });
        attach_listener_task(device_id, generation, handle);

        teardown_listener(device_id).await;

        assert!(!subs_map.read().unwrap().contains_key(device_id));

        let (_new_rx, new_gen) = register_listener_if_absent(subs_map, device_id, char_uuid)
            .expect("device must accept a fresh listener after teardown");
        rollback_subscription_listener(device_id, char_uuid, new_gen);
    }

    #[tokio::test]
    async fn attach_listener_task_ignores_mismatched_generation() {
        let subs_map = DEVICE_SUBSCRIPTIONS.get_or_init(|| RwLock::new(HashMap::new()));
        let device_id = "attach-stale-gen-device";
        let char_uuid = uuid::Uuid::new_v4();

        let (_cancel_rx, generation) = register_listener_if_absent(subs_map, device_id, char_uuid)
            .expect("listener registration must start");

        let dummy_task = tokio::spawn(async {});
        attach_listener_task(device_id, generation + 1, dummy_task);

        assert!(
            subs_map
                .read()
                .unwrap()
                .get(device_id)
                .and_then(|entry| entry.listener.as_ref())
                .is_some_and(|guard| guard.task.is_none())
        );

        rollback_subscription_listener(device_id, char_uuid, generation);
    }

    // ---- Discovery property throttling --------------------------------------

    #[test]
    fn discovery_throttle_allows_new_discovery_and_throttles_named_updates() {
        let device_id = "throttle-named-device";

        assert!(should_inspect_properties(device_id, false));
        record_inspected_properties(device_id, true);

        // Repeated DeviceUpdated events are throttled, while a fresh DeviceDiscovered is not.
        assert!(!should_inspect_properties(device_id, false));
        assert!(should_inspect_properties(device_id, true));
    }

    #[test]
    fn discovery_throttle_retries_unnamed_device_after_backoff() {
        let device_id = "throttle-unnamed-device";

        record_inspected_properties(device_id, false);
        assert!(!should_inspect_properties(device_id, false));

        std::thread::sleep(PROPERTY_RETRY_UNNAMED_DURATION + Duration::from_millis(40));
        assert!(should_inspect_properties(device_id, false));
    }

    // ---- Connect error classification ---------------------------------------

    #[test]
    fn classify_maps_known_btleplug_errors_and_uses_fallback() {
        assert_eq!(
            classify(&btleplug::Error::PermissionDenied, ERR_READ_FAILED),
            ERR_PERMISSION_DENIED
        );
        assert_eq!(
            classify(&btleplug::Error::NoAdapterAvailable, ERR_CONNECT_FAILED),
            ERR_NO_ADAPTER
        );
        assert_eq!(
            classify(&btleplug::Error::DeviceNotFound, ERR_CONNECT_FAILED),
            ERR_DEVICE_NOT_FOUND
        );
        assert_eq!(
            classify(&btleplug::Error::NotConnected, ERR_READ_FAILED),
            ERR_NOT_CONNECTED
        );
        assert_eq!(
            classify(
                &btleplug::Error::NotSupported("unsupported".to_string()),
                ERR_WRITE_FAILED
            ),
            ERR_WRITE_FAILED
        );
    }

    #[test]
    fn sanitize_message_strips_interior_nul_bytes() {
        assert_eq!(sanitize_message("plain message"), "plain message");
        assert_eq!(sanitize_message("bad\0message"), "badmessage");
        assert_eq!(sanitize_message("\0lead\0"), "lead");
    }

    #[test]
    fn asynchronous_error_codes_are_distinct_and_positive() {
        let codes = [
            ERR_UNKNOWN,
            ERR_PERMISSION_DENIED,
            ERR_RUNTIME_INIT_FAILED,
            ERR_BLE_STACK_UNAVAILABLE,
            ERR_NO_ADAPTER,
            ERR_SCAN_START_FAILED,
            ERR_SCAN_STOP_FAILED,
            ERR_SCAN_RESUME_FAILED,
            ERR_NO_ACTIVE_SCAN,
            ERR_SCAN_ENDED_UNEXPECTEDLY,
            ERR_DEVICE_NOT_FOUND,
            ERR_CONNECT_IN_PROGRESS,
            ERR_CONNECT_TIMEOUT,
            ERR_CONNECT_FAILED,
            ERR_DISCONNECT_FAILED,
            ERR_NOT_CONNECTED,
            ERR_DISCOVERY_FAILED,
            ERR_SERVICES_NOT_DISCOVERED,
            ERR_CHARACTERISTIC_NOT_FOUND,
            ERR_NOT_READABLE,
            ERR_NOT_WRITABLE,
            ERR_NOT_SUBSCRIBABLE,
            ERR_READ_FAILED,
            ERR_WRITE_FAILED,
            ERR_SUBSCRIBE_FAILED,
            ERR_UNSUBSCRIBE_FAILED,
            ERR_NOTIFICATION_LISTENER_FAILED,
            ERR_NOTIFICATION_STREAM_ENDED,
        ];
        for (index, code) in codes.iter().enumerate() {
            assert!(*code > 0, "asynchronous error codes must be positive");
            assert!(
                !codes[..index].contains(code),
                "duplicate asynchronous error code: {}",
                code
            );
        }
    }

    #[test]
    fn is_retryable_connect_error_classifies_permanent_vs_transient() {
        assert!(!is_retryable_connect_error(
            &btleplug::Error::DeviceNotFound
        ));
        assert!(!is_retryable_connect_error(
            &btleplug::Error::NoAdapterAvailable
        ));
        assert!(!is_retryable_connect_error(&btleplug::Error::NotSupported(
            "unsupported".to_string()
        )));
        assert!(!is_retryable_connect_error(
            &btleplug::Error::PermissionDenied
        ));
        let parse_err = "invalid".parse::<btleplug::api::BDAddr>().unwrap_err();
        assert!(!is_retryable_connect_error(
            &btleplug::Error::InvalidBDAddr(parse_err)
        ));
        assert!(is_retryable_connect_error(&btleplug::Error::NotConnected));
    }
}
