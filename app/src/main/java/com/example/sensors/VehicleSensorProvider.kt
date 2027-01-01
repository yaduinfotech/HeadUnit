package com.example.sensors

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.BatteryManager
import android.os.Looper
import androidx.core.content.ContextCompat
import com.example.input.ProtoWireWriter
import com.example.protocol.AapSensorType
import com.example.protocol.NightModePreference
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.Closeable
import kotlin.math.roundToInt

/**
 * Android Auto Sensor Channel (Channel 1) message identifiers.
 */
object AapSensorMessageId {
    const val SENSOR_START_REQUEST = 0x8001
    const val SENSOR_START_RESPONSE = 0x8002
    const val SENSOR_EVENT_INDICATION = 0x8003
}

data class VehicleSensorTelemetry(
    val hasLightSensor: Boolean = false,
    val ambientLux: Float? = null,
    val isNightModeActive: Boolean = true,
    val nightModePreference: NightModePreference = NightModePreference.AUTO,
    val gpsPermissionGranted: Boolean = false,
    val gpsEnabledInSettings: Boolean = false,
    val hasGpsFix: Boolean = false,
    val speedMetersPerSec: Float = 0f,
    val latitudeDeg: Double? = null,
    val longitudeDeg: Double? = null,
    val bearingDeg: Float? = null,
    val accuracyMeters: Float? = null,
    val drivingStatusRestricted: Boolean = false,
    val batteryPercent: Int? = null,
    val isCharging: Boolean = false,
    val subscribedSensorTypes: Set<Int> = emptySet(),
    val eventsSent: Long = 0L,
)

/**
 * Real device sensor & telemetry bridge for the Android Auto Sensor channel (CH1) and Coolwalk rail.
 * - Reads real ambient light via [SensorManager] (`TYPE_LIGHT`) for automatic Night Mode.
 * - Reads real GPS speed / location / bearing via [LocationManager] when location permission is granted.
 * - Reads real battery percentage & charging state via [Intent.ACTION_BATTERY_CHANGED].
 * - Zero fake/simulated values: when a sensor or permission is unavailable, telemetry states so explicitly.
 */
class VehicleSensorProvider(
    context: Context,
    private val onSensorEventReady: (sensorType: Int, protoPayload: ByteArray) -> Unit = { _, _ -> },
    private val onLog: (isError: Boolean, tag: String, message: String) -> Unit = { _, _, _ -> },
) : Closeable {

    private val appContext = context.applicationContext
    private val sensorManager = appContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val lightSensor: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_LIGHT)
    private val locationManager = appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager

    private val _telemetry = MutableStateFlow(
        VehicleSensorTelemetry(
            hasLightSensor = lightSensor != null,
            isNightModeActive = readSystemNightMode(),
            gpsPermissionGranted = hasLocationPermission(),
        ),
    )
    val telemetry: StateFlow<VehicleSensorTelemetry> = _telemetry.asStateFlow()

    @Volatile
    private var nightPreference: NightModePreference = NightModePreference.AUTO

    @Volatile
    private var systemNightMode: Boolean = readSystemNightMode()

    @Volatile
    private var gpsEnabled: Boolean = false

    @Volatile
    private var speedVolumeActive: Boolean = false

    @Volatile
    private var hudOverlayActive: Boolean = false

    private var lightListenerRegistered = false
    private var locationListenerRegistered = false
    private var batteryReceiverRegistered = false

    private val lightListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent?) {
            val lux = event?.values?.firstOrNull() ?: return
            val prevNight = _telemetry.value.isNightModeActive
            val effectiveNight = resolveNightMode(
                preference = nightPreference,
                ambientLux = lux,
                currentIsNight = prevNight,
                systemIsNight = systemNightMode,
            )
            _telemetry.update { it.copy(ambientLux = lux, isNightModeActive = effectiveNight) }
            if (effectiveNight != prevNight && AapSensorType.SENSOR_NIGHT_MODE in _telemetry.value.subscribedSensorTypes) {
                emitNightData(effectiveNight)
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    private val locationListener = LocationListener { loc ->
        handleLocationUpdate(loc)
    }

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            updateBatteryFromIntent(intent)
        }
    }

    fun start() {
        if (!batteryReceiverRegistered) {
            val sticky = ContextCompat.registerReceiver(
                appContext,
                batteryReceiver,
                IntentFilter(Intent.ACTION_BATTERY_CHANGED),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            batteryReceiverRegistered = true
            updateBatteryFromIntent(sticky)
        }
        if (lightSensor != null && !lightListenerRegistered) {
            lightListenerRegistered = sensorManager?.registerListener(
                lightListener,
                lightSensor,
                SensorManager.SENSOR_DELAY_NORMAL,
            ) == true
        }
        updateLocationRegistration()
    }

    fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    fun refreshPermissions() {
        _telemetry.update { it.copy(gpsPermissionGranted = hasLocationPermission()) }
        updateLocationRegistration()
    }

    fun setNightModePreference(pref: NightModePreference) {
        nightPreference = pref
        val current = _telemetry.value
        val effectiveNight = resolveNightMode(
            preference = pref,
            ambientLux = current.ambientLux,
            currentIsNight = current.isNightModeActive,
            systemIsNight = systemNightMode,
        )
        _telemetry.update {
            it.copy(
                nightModePreference = pref,
                isNightModeActive = effectiveNight,
            )
        }
        if (AapSensorType.SENSOR_NIGHT_MODE in current.subscribedSensorTypes) {
            emitNightData(effectiveNight)
        }
    }

    fun updateSystemNightMode(isSystemNight: Boolean) {
        systemNightMode = isSystemNight
        val current = _telemetry.value
        val effectiveNight = resolveNightMode(
            preference = nightPreference,
            ambientLux = current.ambientLux,
            currentIsNight = current.isNightModeActive,
            systemIsNight = isSystemNight,
        )
        if (effectiveNight != current.isNightModeActive) {
            _telemetry.update { it.copy(isNightModeActive = effectiveNight) }
            if (AapSensorType.SENSOR_NIGHT_MODE in current.subscribedSensorTypes) {
                emitNightData(effectiveNight)
            }
        }
    }

    private fun readSystemNightMode(): Boolean {
        val mask = appContext.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return mask == Configuration.UI_MODE_NIGHT_YES
    }

    fun setGpsSensorEnabled(enabled: Boolean) {
        gpsEnabled = enabled
        _telemetry.update {
            it.copy(
                gpsEnabledInSettings = enabled,
                gpsPermissionGranted = hasLocationPermission(),
            )
        }
        updateLocationRegistration()
    }

    fun setSpeedVolumeActive(active: Boolean) {
        if (speedVolumeActive == active) return
        speedVolumeActive = active
        _telemetry.update { it.copy(gpsPermissionGranted = hasLocationPermission()) }
        updateLocationRegistration()
    }

    fun setHudOverlayActive(active: Boolean) {
        if (hudOverlayActive == active) return
        hudOverlayActive = active
        _telemetry.update { it.copy(gpsPermissionGranted = hasLocationPermission()) }
        updateLocationRegistration()
    }

    fun handleSensorStartRequest(sensorType: Int): Boolean {
        val supported = when (sensorType) {
            AapSensorType.SENSOR_DRIVING_STATUS,
            AapSensorType.SENSOR_NIGHT_MODE,
            -> true

            AapSensorType.SENSOR_LOCATION,
            AapSensorType.SENSOR_SPEED,
            AapSensorType.SENSOR_COMPASS,
            -> gpsEnabled && hasLocationPermission()

            else -> false
        }
        if (supported) {
            _telemetry.update { it.copy(subscribedSensorTypes = it.subscribedSensorTypes + sensorType) }
            // Send initial live reading immediately
            when (sensorType) {
                AapSensorType.SENSOR_DRIVING_STATUS -> emitDrivingStatus(_telemetry.value.drivingStatusRestricted)
                AapSensorType.SENSOR_NIGHT_MODE -> emitNightData(_telemetry.value.isNightModeActive)
                AapSensorType.SENSOR_SPEED -> emitSpeedData(_telemetry.value.speedMetersPerSec)
            }
        }
        return supported
    }

    fun clearSubscriptions() {
        _telemetry.update { it.copy(subscribedSensorTypes = emptySet()) }
    }

    fun recordEventSent() {
        _telemetry.update { it.copy(eventsSent = it.eventsSent + 1) }
    }

    @SuppressLint("MissingPermission")
    private fun updateLocationRegistration() {
        val lm = locationManager ?: return
        val shouldListen = (gpsEnabled || speedVolumeActive || hudOverlayActive) && hasLocationPermission()
        if (shouldListen && !locationListenerRegistered) {
            runCatching {
                val provider = when {
                    lm.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
                    lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
                    else -> null
                }
                if (provider != null) {
                    lm.requestLocationUpdates(
                        provider,
                        1_000L,
                        1f,
                        locationListener,
                        Looper.getMainLooper(),
                    )
                    locationListenerRegistered = true
                    lm.getLastKnownLocation(provider)?.let { handleLocationUpdate(it) }
                    onLog(false, "SNS", "Subscribed to $provider for speed/location sensors")
                } else {
                    onLog(true, "SNS", "No active location provider enabled on device")
                }
            }.onFailure { err ->
                onLog(true, "SNS", "Location listener failed: ${err.message}")
            }
        } else if (!shouldListen && locationListenerRegistered) {
            runCatching { lm.removeUpdates(locationListener) }
            locationListenerRegistered = false
            _telemetry.update {
                it.copy(
                    hasGpsFix = false,
                    speedMetersPerSec = 0f,
                    latitudeDeg = null,
                    longitudeDeg = null,
                    bearingDeg = null,
                    accuracyMeters = null,
                    drivingStatusRestricted = false,
                )
            }
        }
    }

    private fun handleLocationUpdate(location: Location) {
        val speedMs = if (location.hasSpeed()) location.speed.coerceAtLeast(0f) else 0f
        val restricted = speedMs >= MOVING_SPEED_THRESHOLD_MS
        val prevRestricted = _telemetry.value.drivingStatusRestricted
        _telemetry.update {
            it.copy(
                hasGpsFix = true,
                speedMetersPerSec = speedMs,
                latitudeDeg = location.latitude,
                longitudeDeg = location.longitude,
                bearingDeg = if (location.hasBearing()) location.bearing else null,
                accuracyMeters = if (location.hasAccuracy()) location.accuracy else null,
                drivingStatusRestricted = restricted,
            )
        }
        val subscribed = _telemetry.value.subscribedSensorTypes
        if (AapSensorType.SENSOR_LOCATION in subscribed) {
            onSensorEventReady(
                AapSensorType.SENSOR_LOCATION,
                SensorEventSerializer.serializeLocationEvent(location),
            )
        }
        if (AapSensorType.SENSOR_SPEED in subscribed) {
            emitSpeedData(speedMs)
        }
        if (AapSensorType.SENSOR_COMPASS in subscribed && location.hasBearing()) {
            onSensorEventReady(
                AapSensorType.SENSOR_COMPASS,
                SensorEventSerializer.serializeCompassEvent(location.bearing),
            )
        }
        if (restricted != prevRestricted && AapSensorType.SENSOR_DRIVING_STATUS in subscribed) {
            emitDrivingStatus(restricted)
        }
    }

    private fun emitNightData(isNight: Boolean) {
        onSensorEventReady(
            AapSensorType.SENSOR_NIGHT_MODE,
            SensorEventSerializer.serializeNightModeEvent(isNight),
        )
    }

    private fun emitDrivingStatus(restricted: Boolean) {
        onSensorEventReady(
            AapSensorType.SENSOR_DRIVING_STATUS,
            SensorEventSerializer.serializeDrivingStatusEvent(restricted),
        )
    }

    private fun emitSpeedData(speedMs: Float) {
        onSensorEventReady(
            AapSensorType.SENSOR_SPEED,
            SensorEventSerializer.serializeSpeedEvent(speedMs),
        )
    }

    private fun updateBatteryFromIntent(intent: Intent?) {
        if (intent == null) return
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val pct = if (level >= 0 && scale > 0) ((level * 100f) / scale).roundToInt().coerceIn(0, 100) else null
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        _telemetry.update { it.copy(batteryPercent = pct, isCharging = charging) }
    }

    override fun close() {
        if (lightListenerRegistered) {
            runCatching { sensorManager?.unregisterListener(lightListener) }
            lightListenerRegistered = false
        }
        if (locationListenerRegistered) {
            runCatching { locationManager?.removeUpdates(locationListener) }
            locationListenerRegistered = false
        }
        if (batteryReceiverRegistered) {
            runCatching { appContext.unregisterReceiver(batteryReceiver) }
            batteryReceiverRegistered = false
        }
    }

    companion object {
        const val NIGHT_ON_LUX_THRESHOLD = 35f
        const val DAY_ON_LUX_THRESHOLD = 65f
        private const val MOVING_SPEED_THRESHOLD_MS = 2.0f // ~7.2 km/h

        /**
         * Resolves effective Day/Night mode with hysteresis so brief shadows or passing
         * streetlights do not flicker the dashboard theme while driving.
         */
        fun resolveNightMode(
            preference: NightModePreference,
            ambientLux: Float?,
            currentIsNight: Boolean,
            systemIsNight: Boolean,
        ): Boolean = when (preference) {
            NightModePreference.DAY -> false
            NightModePreference.NIGHT -> true
            NightModePreference.AUTO -> {
                if (ambientLux == null) {
                    systemIsNight
                } else {
                    when {
                        ambientLux < NIGHT_ON_LUX_THRESHOLD -> true
                        ambientLux > DAY_ON_LUX_THRESHOLD -> false
                        else -> currentIsNight
                    }
                }
            }
        }
    }
}

/**
 * Pure protobuf serializers for Android Auto `SensorEventIndication (0x8003)`.
 */
object SensorEventSerializer {

    fun serializeSensorStartResponse(status: Int = 0): ByteArray {
        return ProtoWireWriter().apply {
            writeVarintField(1, status)
        }.toByteArray()
    }

    fun serializeNightModeEvent(isNight: Boolean): ByteArray {
        // SensorEventIndication { NightData night_mode = 10 { bool night_mode = 1; } }
        return ProtoWireWriter().apply {
            writeSubmessage(10) {
                writeBooleanField(1, isNight)
            }
        }.toByteArray()
    }

    fun serializeDrivingStatusEvent(restricted: Boolean): ByteArray {
        // DRIVE_STATUS_UNRESTRICTED = 0; NO_KEYBOARD_INPUT | NO_VOICE_INPUT = 0x18 when moving
        val mask = if (restricted) 0x01 or 0x02 or 0x08 else 0
        return ProtoWireWriter().apply {
            writeSubmessage(13) {
                writeVarintField(1, mask)
            }
        }.toByteArray()
    }

    fun serializeSpeedEvent(speedMetersPerSec: Float): ByteArray {
        // SpeedData uses fixed-point int32 speed_e3 (m/s * 1000)
        val speedE3 = (speedMetersPerSec * 1_000f).roundToInt()
        return ProtoWireWriter().apply {
            writeSubmessage(3) {
                writeVarintField(1, speedE3)
            }
        }.toByteArray()
    }

    fun serializeCompassEvent(bearingDegrees: Float): ByteArray {
        val bearingE6 = (bearingDegrees * 1_000_000f).roundToInt()
        return ProtoWireWriter().apply {
            writeSubmessage(2) {
                writeVarintField(1, bearingE6)
            }
        }.toByteArray()
    }

    fun serializeLocationEvent(location: Location): ByteArray {
        val latE7 = (location.latitude * 10_000_000.0).roundToInt()
        val lonE7 = (location.longitude * 10_000_000.0).roundToInt()
        val accE3 = (location.accuracy * 1_000f).roundToInt()
        val altE2 = (location.altitude * 100.0).roundToInt()
        val speedE3 = if (location.hasSpeed()) (location.speed * 1_000f).roundToInt() else 0
        val bearingE6 = if (location.hasBearing()) (location.bearing * 1_000_000f).roundToInt() else 0
        return ProtoWireWriter().apply {
            writeSubmessage(1) {
                writeVarintField(1, location.time * 1_000L)
                writeVarintField(2, latE7)
                writeVarintField(3, lonE7)
                writeVarintField(4, accE3)
                writeVarintField(5, altE2)
                writeVarintField(6, speedE3)
                writeVarintField(7, bearingE6)
            }
        }.toByteArray()
    }
}
