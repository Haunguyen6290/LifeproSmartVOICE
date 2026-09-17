package com.lifepro.smartvoice.action

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.provider.Settings
import android.view.KeyEvent

class MediaController(private val context: Context) {
    private val audio: AudioManager by lazy { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    fun play(): ActionResult = dispatchKey(KeyEvent.KEYCODE_MEDIA_PLAY)
    fun pause(): ActionResult = dispatchKey(KeyEvent.KEYCODE_MEDIA_PAUSE)
    fun next(): ActionResult = dispatchKey(KeyEvent.KEYCODE_MEDIA_NEXT)
    fun previous(): ActionResult = dispatchKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
    fun volumeUp(): ActionResult { audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI); return ActionResult.Success }
    fun volumeDown(): ActionResult { audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI); return ActionResult.Success }
    fun volumeMax(): ActionResult { audio.setStreamVolume(AudioManager.STREAM_MUSIC, audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC), AudioManager.FLAG_SHOW_UI); return ActionResult.Success }
    fun volumeMin(): ActionResult { audio.setStreamVolume(AudioManager.STREAM_MUSIC, 0, AudioManager.FLAG_SHOW_UI); return ActionResult.Success }
    fun mute(): ActionResult { audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_TOGGLE_MUTE, AudioManager.FLAG_SHOW_UI); return ActionResult.Success }

    fun brightnessUp(): ActionResult = adjustBrightness(+30)
    fun brightnessDown(): ActionResult = adjustBrightness(-30)
    fun brightnessMax(): ActionResult = setBrightness(255)
    fun brightnessMin(): ActionResult = setBrightness(20)

    private fun adjustBrightness(delta: Int): ActionResult {
        return try {
            if (!Settings.System.canWrite(context)) {
                // Fallback: mở cài đặt màn hình
                val i = Intent(Settings.ACTION_DISPLAY_SETTINGS).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                context.startActivity(i)
                return ActionResult.Failure("BRIGHTNESS_PERMISSION_REQUIRED")
            }
            val cur = Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
            val next = (cur + delta).coerceIn(20, 255)
            Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, next)
            // tắt auto brightness để giá trị có hiệu lực
            Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            ActionResult.Success
        } catch (e: Exception) { ActionResult.Failure(e.message ?: "BRIGHTNESS_FAILED") }
    }

    private fun setBrightness(value: Int): ActionResult {
        return try {
            if (!Settings.System.canWrite(context)) {
                val i = Intent(Settings.ACTION_DISPLAY_SETTINGS).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                context.startActivity(i)
                return ActionResult.Failure("BRIGHTNESS_PERMISSION_REQUIRED")
            }
            Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, value.coerceIn(20, 255))
            ActionResult.Success
        } catch (e: Exception) { ActionResult.Failure(e.message ?: "BRIGHTNESS_FAILED") }
    }

    private fun dispatchKey(keyCode: Int): ActionResult {
        return try {
            val down = KeyEvent(KeyEvent.ACTION_DOWN, keyCode)
            val up = KeyEvent(KeyEvent.ACTION_UP, keyCode)
            audio.dispatchMediaKeyEvent(down)
            audio.dispatchMediaKeyEvent(up)
            ActionResult.Success
        } catch (e: Exception) { ActionResult.Failure(e.message ?: "MEDIA_FAILED") }
    }
}
