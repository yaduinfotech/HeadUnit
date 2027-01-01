package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.audio.AudioCodecFormat
import com.example.audio.AudioSinkConfig
import com.example.audio.EqPreset
import com.example.audio.SpeedVolumeLevel
import com.example.protocol.DriverPosition
import com.example.protocol.NightModePreference
import com.example.ui.ConnectionMode
import com.example.ui.HudSpeedUnit
import com.example.video.VideoDecoderConfig
import com.example.video.VideoResolution
import com.example.wifi.TcpHeadunitClient
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.headunitSettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "openheadunit_settings",
)

data class HeadunitSettings(
    val connectionMode: ConnectionMode = ConnectionMode.USB_AOA,
    val wifiHost: String = "",
    val wifiPort: Int = TcpHeadunitClient.DEFAULT_PORT,
    val videoResolution: VideoResolution = VideoResolution.HD_720P,
    val videoDpi: Int = VideoDecoderConfig.DEFAULT_DPI,
    val videoFps: Int = VideoDecoderConfig.DEFAULT_FPS,
    val useHardwareDecoder: Boolean = true,
    val aoaRequestAudioMode: Boolean = false,
    val audioSinkConfig: AudioSinkConfig = AudioSinkConfig(),
    val driverPosition: DriverPosition = DriverPosition.LEFT,
    val nightModePreference: NightModePreference = NightModePreference.AUTO,
    val microphoneEnabled: Boolean = true,
    val gpsSensorEnabled: Boolean = false,
    val autoStartFraming: Boolean = true,
    val lastUsbVidPid: String = "",
    val eqPreset: EqPreset = EqPreset.FLAT,
    val speedVolumeLevel: SpeedVolumeLevel = SpeedVolumeLevel.OFF,
    val btAutoConnectEnabled: Boolean = false,
    val hudOverlayEnabled: Boolean = false,
    val hudSpeedUnit: HudSpeedUnit = HudSpeedUnit.KMH,
)

/**
 * Persists car-friendly OpenHeadunit preferences on-device via Jetpack DataStore Preferences.
 */
class HeadunitSettingsRepository(
    context: Context,
    private val defaultVideoFps: Int = VideoDecoderConfig.DEFAULT_FPS,
) {

    private val dataStore = context.applicationContext.headunitSettingsDataStore

    val settingsFlow: Flow<HeadunitSettings> = dataStore.data.map { prefs ->
        val modeName = prefs[KEY_CONNECTION_MODE]
        val mode = ConnectionMode.entries.firstOrNull { it.name == modeName }
            ?: ConnectionMode.USB_AOA

        val resName = prefs[KEY_VIDEO_RESOLUTION]
        val resolution = VideoResolution.entries.firstOrNull { it.name == resName }
            ?: VideoResolution.HD_720P

        val audioCodecName = prefs[KEY_AUDIO_CODEC]
        val audioCodec = AudioCodecFormat.entries.firstOrNull { it.name == audioCodecName }
            ?: AudioCodecFormat.AUTO

        val driverPosName = prefs[KEY_DRIVER_POSITION]
        val driverPos = DriverPosition.entries.firstOrNull { it.name == driverPosName }
            ?: DriverPosition.LEFT

        val nightName = prefs[KEY_NIGHT_MODE]
        val nightMode = NightModePreference.entries.firstOrNull { it.name == nightName }
            ?: NightModePreference.AUTO

        val fps = resolveVideoFps(savedFps = prefs[KEY_VIDEO_FPS], defaultFps = defaultVideoFps)

        val eqPresetName = prefs[KEY_EQ_PRESET]
        val eqPreset = EqPreset.entries.firstOrNull { it.name == eqPresetName }
            ?: EqPreset.FLAT

        val speedVolName = prefs[KEY_SPEED_VOLUME_LEVEL]
        val speedVolumeLevel = SpeedVolumeLevel.entries.firstOrNull { it.name == speedVolName }
            ?: SpeedVolumeLevel.OFF

        val hudUnitName = prefs[KEY_HUD_SPEED_UNIT]
        val hudSpeedUnit = HudSpeedUnit.entries.firstOrNull { it.name == hudUnitName }
            ?: HudSpeedUnit.KMH

        HeadunitSettings(
            connectionMode = mode,
            wifiHost = prefs[KEY_WIFI_HOST].orEmpty(),
            wifiPort = prefs[KEY_WIFI_PORT] ?: TcpHeadunitClient.DEFAULT_PORT,
            videoResolution = resolution,
            videoDpi = (prefs[KEY_VIDEO_DPI] ?: VideoDecoderConfig.DEFAULT_DPI)
                .coerceIn(VideoDecoderConfig.MIN_DPI, VideoDecoderConfig.MAX_DPI),
            videoFps = fps,
            useHardwareDecoder = prefs[KEY_HW_DECODER] ?: true,
            aoaRequestAudioMode = prefs[KEY_AOA_AUDIO_MODE] ?: false,
            audioSinkConfig = AudioSinkConfig(
                mediaEnabled = prefs[KEY_SINK_MEDIA] ?: true,
                navigationEnabled = prefs[KEY_SINK_NAV] ?: true,
                voiceCallEnabled = prefs[KEY_SINK_CALL] ?: false,
                codecFormat = audioCodec,
            ),
            driverPosition = driverPos,
            nightModePreference = nightMode,
            microphoneEnabled = prefs[KEY_MIC_ENABLED] ?: true,
            gpsSensorEnabled = prefs[KEY_GPS_SENSOR_ENABLED] ?: false,
            autoStartFraming = prefs[KEY_AUTO_START_FRAMING] ?: true,
            lastUsbVidPid = prefs[KEY_LAST_USB_VID_PID].orEmpty(),
            eqPreset = eqPreset,
            speedVolumeLevel = speedVolumeLevel,
            btAutoConnectEnabled = prefs[KEY_BT_AUTO_CONNECT] ?: false,
            hudOverlayEnabled = prefs[KEY_HUD_OVERLAY_ENABLED] ?: false,
            hudSpeedUnit = hudSpeedUnit,
        )
    }

    suspend fun setConnectionMode(mode: ConnectionMode) {
        dataStore.edit { it[KEY_CONNECTION_MODE] = mode.name }
    }

    suspend fun setWifiEndpoint(host: String, port: Int) {
        dataStore.edit {
            it[KEY_WIFI_HOST] = host.trim()
            it[KEY_WIFI_PORT] = port
        }
    }

    suspend fun setVideoResolution(resolution: VideoResolution) {
        dataStore.edit { it[KEY_VIDEO_RESOLUTION] = resolution.name }
    }

    suspend fun setVideoDpi(dpi: Int) {
        dataStore.edit {
            it[KEY_VIDEO_DPI] = dpi.coerceIn(VideoDecoderConfig.MIN_DPI, VideoDecoderConfig.MAX_DPI)
        }
    }

    suspend fun setVideoFps(fps: Int) {
        val safeFps = if (fps <= VideoDecoderConfig.FPS_30) VideoDecoderConfig.FPS_30 else VideoDecoderConfig.FPS_60
        dataStore.edit { it[KEY_VIDEO_FPS] = safeFps }
    }

    suspend fun setHardwareDecoder(enabled: Boolean) {
        dataStore.edit { it[KEY_HW_DECODER] = enabled }
    }

    suspend fun setAoaAudioMode(enabled: Boolean) {
        dataStore.edit { it[KEY_AOA_AUDIO_MODE] = enabled }
    }

    suspend fun setAudioSinkConfig(config: AudioSinkConfig) {
        dataStore.edit {
            it[KEY_SINK_MEDIA] = config.mediaEnabled
            it[KEY_SINK_NAV] = config.navigationEnabled
            it[KEY_SINK_CALL] = config.voiceCallEnabled
            it[KEY_AUDIO_CODEC] = config.codecFormat.name
        }
    }

    suspend fun setDriverPosition(position: DriverPosition) {
        dataStore.edit { it[KEY_DRIVER_POSITION] = position.name }
    }

    suspend fun setNightModePreference(pref: NightModePreference) {
        dataStore.edit { it[KEY_NIGHT_MODE] = pref.name }
    }

    suspend fun setMicrophoneEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_MIC_ENABLED] = enabled }
    }

    suspend fun setGpsSensorEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_GPS_SENSOR_ENABLED] = enabled }
    }

    suspend fun setAutoStartFraming(enabled: Boolean) {
        dataStore.edit { it[KEY_AUTO_START_FRAMING] = enabled }
    }

    suspend fun setLastUsbVidPid(vidPid: String) {
        dataStore.edit { it[KEY_LAST_USB_VID_PID] = vidPid.trim() }
    }

    suspend fun setEqPreset(preset: EqPreset) {
        dataStore.edit { it[KEY_EQ_PRESET] = preset.name }
    }

    suspend fun setSpeedVolumeLevel(level: SpeedVolumeLevel) {
        dataStore.edit { it[KEY_SPEED_VOLUME_LEVEL] = level.name }
    }

    suspend fun setBtAutoConnectEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_BT_AUTO_CONNECT] = enabled }
    }

    suspend fun setHudOverlayEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_HUD_OVERLAY_ENABLED] = enabled }
    }

    suspend fun setHudSpeedUnit(unit: HudSpeedUnit) {
        dataStore.edit { it[KEY_HUD_SPEED_UNIT] = unit.name }
    }

    suspend fun resetToDefaults() {
        dataStore.edit { it.clear() }
    }

    companion object {
        private val KEY_CONNECTION_MODE = stringPreferencesKey("connection_mode")
        private val KEY_WIFI_HOST = stringPreferencesKey("wifi_host")
        private val KEY_WIFI_PORT = intPreferencesKey("wifi_port")
        private val KEY_VIDEO_RESOLUTION = stringPreferencesKey("video_resolution")
        private val KEY_VIDEO_DPI = intPreferencesKey("video_dpi")
        private val KEY_VIDEO_FPS = intPreferencesKey("video_fps")
        private val KEY_HW_DECODER = booleanPreferencesKey("hw_decoder")
        private val KEY_AOA_AUDIO_MODE = booleanPreferencesKey("aoa_audio_mode")
        private val KEY_SINK_MEDIA = booleanPreferencesKey("sink_media_enabled")
        private val KEY_SINK_NAV = booleanPreferencesKey("sink_nav_enabled")
        private val KEY_SINK_CALL = booleanPreferencesKey("sink_call_enabled")
        private val KEY_AUDIO_CODEC = stringPreferencesKey("audio_codec_format")
        private val KEY_DRIVER_POSITION = stringPreferencesKey("driver_position")
        private val KEY_NIGHT_MODE = stringPreferencesKey("night_mode_pref")
        private val KEY_MIC_ENABLED = booleanPreferencesKey("mic_enabled")
        private val KEY_GPS_SENSOR_ENABLED = booleanPreferencesKey("gps_sensor_enabled")
        private val KEY_AUTO_START_FRAMING = booleanPreferencesKey("auto_start_framing")
        private val KEY_LAST_USB_VID_PID = stringPreferencesKey("last_usb_vid_pid")
        private val KEY_EQ_PRESET = stringPreferencesKey("eq_preset")
        private val KEY_SPEED_VOLUME_LEVEL = stringPreferencesKey("speed_volume_level")
        private val KEY_BT_AUTO_CONNECT = booleanPreferencesKey("bt_auto_connect_enabled")
        private val KEY_HUD_OVERLAY_ENABLED = booleanPreferencesKey("hud_overlay_enabled")
        private val KEY_HUD_SPEED_UNIT = stringPreferencesKey("hud_speed_unit")

        fun resolveVideoFps(savedFps: Int?, defaultFps: Int): Int {
            val effective = savedFps ?: defaultFps
            return if (effective <= VideoDecoderConfig.FPS_30) {
                VideoDecoderConfig.FPS_30
            } else {
                VideoDecoderConfig.FPS_60
            }
        }
    }
}
