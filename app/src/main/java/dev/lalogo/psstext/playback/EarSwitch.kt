package dev.lalogo.psstext.playback

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.PowerManager

/**
 * Tells a player that the phone is at the ear, and keeps the screen off there (docs/PLAYER-FAILURES.md P40 to P47).
 * MediaPlayer cannot change its attributes after prepare, so in [onNear] the player opens the note again with
 * [attributes]. In [onAway] it pauses. Use it on the main thread only.
 */
class EarSwitch(context: Context, private val onNear: () -> Unit, private val onAway: () -> Unit) : SensorEventListener {
    private val sensors = context.getSystemService(SensorManager::class.java)
    private val audio = context.getSystemService(AudioManager::class.java)
    private val proximity: Sensor? = sensors.getDefaultSensor(Sensor.TYPE_PROXIMITY)
    private val screenOff = context.getSystemService(PowerManager::class.java)
        .takeIf { it.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK) }
        ?.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "psstext:ear")
        ?.apply { setReferenceCounted(false) }
    private var listening = false

    var atEar = false
        private set

    /** The voice usage goes to the earpiece, as in a call. The media usage goes to the loudspeaker or the headphones. */
    val attributes: AudioAttributes
        get() = AudioAttributes.Builder()
            .setUsage(if (atEar) AudioAttributes.USAGE_VOICE_COMMUNICATION else AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()

    fun start() {
        if (listening || proximity == null) return
        listening = sensors.registerListener(this, proximity, SensorManager.SENSOR_DELAY_NORMAL)
    }

    fun stop() {
        if (!listening) return
        listening = false
        sensors.unregisterListener(this)
        atEar = false
        // P44: at the end of a note the phone is still at the ear, so the screen stays off until the phone moves away.
        if (screenOff?.isHeld == true) screenOff.release(PowerManager.RELEASE_FLAG_WAIT_FOR_NO_PROXIMITY)
    }

    @SuppressLint("WakelockTimeout") // stop() and the move away from the ear release it. The system frees it with the process.
    override fun onSensorChanged(event: SensorEvent) {
        val near = event.values[0] < minOf(NEAR_CM, event.sensor.maximumRange) && usesSpeaker()
        if (!listening || near == atEar) return
        atEar = near
        if (near) screenOff?.acquire() else screenOff?.release()
        if (near) onNear() else onAway()
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit

    /** P42, P43: false with headphones, and on a device with no earpiece. */
    private fun usesSpeaker() = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map { it.type }.let { types ->
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE in types && types.none { it in HEADPHONES }
    }

    private companion object {
        const val NEAR_CM = 5f
        val HEADPHONES = setOf(
            AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE,
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_HEARING_AID,
        )
    }
}
