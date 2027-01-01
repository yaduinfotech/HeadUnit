package com.example.bluetooth

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHeadset
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.HeadunitSettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class BluetoothMonitorState(
    val isBluetoothAvailable: Boolean = false,
    val permissionGranted: Boolean = false,
    val isServiceRunning: Boolean = false,
    val connectedDeviceName: String? = null,
    val lastAutoTriggerDevice: String? = null,
)

/**
 * Pure policy helper for deciding whether a Bluetooth HFP state transition should launch
 * Wi-Fi Android Auto projection.
 */
object BluetoothHfpTriggerPolicy {
    const val COOLDOWN_MS = 20_000L

    fun shouldTriggerAutoWifi(
        newState: Int,
        previousState: Int,
        nowMs: Long,
        lastTriggerMs: Long,
        isSessionAlreadyActiveOrConnecting: Boolean,
    ): Boolean {
        if (newState != BluetoothProfile.STATE_CONNECTED) return false
        if (previousState == BluetoothProfile.STATE_CONNECTED) return false
        if (isSessionAlreadyActiveOrConnecting) return false
        if (lastTriggerMs > 0L && (nowMs - lastTriggerMs) < COOLDOWN_MS) return false
        return true
    }

    fun hasConnectPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_CONNECT,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun isBluetoothHardwareAvailable(context: Context): Boolean {
        val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        return manager?.adapter != null
    }
}

/**
 * In-process shared state bridge between [BluetoothHfpMonitorService] and ViewModel/UI.
 * Ensures notification Stop actions and active projection state stay accurately synchronized.
 */
object BluetoothMonitorStatus {
    private val _state = MutableStateFlow(BluetoothMonitorState())
    val state: StateFlow<BluetoothMonitorState> = _state.asStateFlow()

    @Volatile
    var isProjectionBusy: Boolean = false

    fun refreshCapabilities(context: Context) {
        _state.update {
            it.copy(
                isBluetoothAvailable = BluetoothHfpTriggerPolicy.isBluetoothHardwareAvailable(context),
                permissionGranted = BluetoothHfpTriggerPolicy.hasConnectPermission(context),
            )
        }
    }

    internal fun setRunning(running: Boolean) {
        _state.update {
            it.copy(
                isServiceRunning = running,
                connectedDeviceName = if (!running) null else it.connectedDeviceName,
            )
        }
    }

    internal fun setConnectedDevice(name: String?) {
        _state.update { it.copy(connectedDeviceName = name) }
    }

    internal fun recordAutoTrigger(name: String?) {
        _state.update {
            it.copy(lastAutoTriggerDevice = name ?: "Bluetooth hands-free")
        }
    }
}

/**
 * Android 14+/16+-compliant `connectedDevice` foreground service that monitors Bluetooth
 * Hands-Free Profile (HFP) connection events and automatically launches Wi-Fi Android Auto
 * projection when any car hands-free device connects.
 */
class BluetoothHfpMonitorService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var receiverRegistered = false
    private var headsetProxy: BluetoothHeadset? = null
    private var bluetoothAdapter: BluetoothAdapter? = null
    private var lastTriggerTimestampMs: Long = 0L

    private val hfpReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED) return
            val newState = intent.getIntExtra(BluetoothProfile.EXTRA_STATE, BluetoothProfile.STATE_DISCONNECTED)
            val prevState = intent.getIntExtra(BluetoothProfile.EXTRA_PREVIOUS_STATE, BluetoothProfile.STATE_DISCONNECTED)
            val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
            }
            handleHfpStateChange(device, prevState, newState)
        }
    }

    private val profileListener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile?) {
            if (profile != BluetoothProfile.HEADSET) return
            headsetProxy = proxy as? BluetoothHeadset
            if (!BluetoothHfpTriggerPolicy.hasConnectPermission(this@BluetoothHfpMonitorService)) return
            @SuppressLint("MissingPermission")
            val activeDevice = runCatching { headsetProxy?.connectedDevices?.firstOrNull() }.getOrNull()
            if (activeDevice != null) {
                val name = safeDeviceName(activeDevice)
                BluetoothMonitorStatus.setConnectedDevice(name)
                updateNotification("Connected: ${name ?: "Car Bluetooth"}")
            }
        }

        override fun onServiceDisconnected(profile: Int) {
            if (profile == BluetoothProfile.HEADSET) {
                headsetProxy = null
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_MONITOR) {
            handleStopRequestedByUser()
            return START_NOT_STICKY
        }

        BluetoothMonitorStatus.refreshCapabilities(this)
        if (!BluetoothHfpTriggerPolicy.isBluetoothHardwareAvailable(this) ||
            !BluetoothHfpTriggerPolicy.hasConnectPermission(this)
        ) {
            BluetoothMonitorStatus.setRunning(false)
            stopSelf()
            return START_NOT_STICKY
        }

        val notification = buildNotification("Listening for car Bluetooth")
        val started = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceCompat.startForeground(
                    this,
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        }.isSuccess

        if (!started) {
            BluetoothMonitorStatus.setRunning(false)
            stopSelf()
            return START_NOT_STICKY
        }

        BluetoothMonitorStatus.setRunning(true)
        registerHfpMonitoring()
        return START_STICKY
    }

    private fun handleStopRequestedByUser() {
        val repo = HeadunitSettingsRepository(applicationContext)
        serviceScope.launch {
            runCatching { repo.setBtAutoConnectEnabled(false) }
        }
        cleanupMonitoring()
        BluetoothMonitorStatus.setRunning(false)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun registerHfpMonitoring() {
        if (!receiverRegistered) {
            val filter = IntentFilter(BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED)
            ContextCompat.registerReceiver(
                this,
                hfpReceiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED,
            )
            receiverRegistered = true
        }
        if (headsetProxy == null) {
            val manager = getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            val adapter = manager?.adapter
            bluetoothAdapter = adapter
            if (adapter != null && BluetoothHfpTriggerPolicy.hasConnectPermission(this)) {
                runCatching {
                    adapter.getProfileProxy(this, profileListener, BluetoothProfile.HEADSET)
                }
            }
        }
    }

    private fun handleHfpStateChange(
        device: BluetoothDevice?,
        prevState: Int,
        newState: Int,
    ) {
        val deviceName = safeDeviceName(device)
        when (newState) {
            BluetoothProfile.STATE_CONNECTED -> {
                BluetoothMonitorStatus.setConnectedDevice(deviceName ?: "Car Bluetooth")
                updateNotification("Connected: ${deviceName ?: "Car Bluetooth"}")
                val now = System.currentTimeMillis()
                val shouldLaunch = BluetoothHfpTriggerPolicy.shouldTriggerAutoWifi(
                    newState = newState,
                    previousState = prevState,
                    nowMs = now,
                    lastTriggerMs = lastTriggerTimestampMs,
                    isSessionAlreadyActiveOrConnecting = BluetoothMonitorStatus.isProjectionBusy,
                )
                if (shouldLaunch) {
                    lastTriggerTimestampMs = now
                    BluetoothMonitorStatus.recordAutoTrigger(deviceName)
                    launchWifiAutoConnect(deviceName)
                }
            }

            BluetoothProfile.STATE_DISCONNECTED -> {
                BluetoothMonitorStatus.setConnectedDevice(null)
                updateNotification("Listening for car Bluetooth")
            }
        }
    }

    private fun launchWifiAutoConnect(deviceName: String?) {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            action = ACTION_BT_HFP_AUTO_WIFI
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(EXTRA_BT_HFP_AUTO_WIFI, true)
            if (!deviceName.isNullOrBlank()) {
                putExtra(EXTRA_BT_DEVICE_NAME, deviceName)
            }
        }
        runCatching { startActivity(launchIntent) }
    }

    @SuppressLint("MissingPermission")
    private fun safeDeviceName(device: BluetoothDevice?): String? {
        if (device == null || !BluetoothHfpTriggerPolicy.hasConnectPermission(this)) return null
        return runCatching { device.name }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    private fun ensureNotificationChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val existing = manager.getNotificationChannel(CHANNEL_ID)
        if (existing != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Bluetooth Auto-Connect",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Monitors car Bluetooth hands-free connection to launch Wi-Fi Android Auto."
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(contentText: String): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val stopIntent = Intent(this, BluetoothHfpMonitorService::class.java).apply {
            action = ACTION_STOP_MONITOR
        }
        val stopPending = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("OpenHeadunit Auto-Connect")
            .setContentText(contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(openPending)
            .addAction(0, "Stop", stopPending)
            .build()
    }

    private fun updateNotification(contentText: String) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        runCatching { manager.notify(NOTIFICATION_ID, buildNotification(contentText)) }
    }

    private fun cleanupMonitoring() {
        if (receiverRegistered) {
            runCatching { unregisterReceiver(hfpReceiver) }
            receiverRegistered = false
        }
        val proxy = headsetProxy
        headsetProxy = null
        if (proxy != null) {
            runCatching { bluetoothAdapter?.closeProfileProxy(BluetoothProfile.HEADSET, proxy) }
        }
    }

    override fun onDestroy() {
        cleanupMonitoring()
        BluetoothMonitorStatus.setRunning(false)
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "bt_hfp_auto_connect"
        const val NOTIFICATION_ID = 4102
        const val ACTION_START_MONITOR = "com.aistudio.openheadunit.ACTION_START_BT_MONITOR"
        const val ACTION_STOP_MONITOR = "com.aistudio.openheadunit.ACTION_STOP_BT_MONITOR"
        const val ACTION_BT_HFP_AUTO_WIFI = "com.aistudio.openheadunit.ACTION_BT_HFP_AUTO_WIFI"
        const val EXTRA_BT_HFP_AUTO_WIFI = "extra_bt_hfp_auto_wifi"
        const val EXTRA_BT_DEVICE_NAME = "extra_bt_device_name"

        fun start(context: Context): Boolean {
            if (!BluetoothHfpTriggerPolicy.isBluetoothHardwareAvailable(context) ||
                !BluetoothHfpTriggerPolicy.hasConnectPermission(context)
            ) {
                BluetoothMonitorStatus.refreshCapabilities(context)
                return false
            }
            val intent = Intent(context, BluetoothHfpMonitorService::class.java).apply {
                action = ACTION_START_MONITOR
            }
            return runCatching {
                ContextCompat.startForegroundService(context, intent)
            }.isSuccess
        }

        fun stop(context: Context) {
            val intent = Intent(context, BluetoothHfpMonitorService::class.java)
            runCatching { context.stopService(intent) }
            BluetoothMonitorStatus.setRunning(false)
        }
    }
}
