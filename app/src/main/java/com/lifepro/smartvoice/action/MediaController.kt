package com.lifepro.smartvoice.action

import android.content.Context
import android.media.AudioManager
import android.view.KeyEvent

class MediaController(private val context: Context) {
    private val audio: AudioManager by lazy { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    fun play(): ActionResult = dispatchKey(KeyEvent.KEYCODE_MEDIA_PLAY)
    fun pause(): ActionResult = dispatchKey(KeyEvent.KEYCODE_MEDIA_PAUSE)
    fun next(): ActionResult = dispatchKey(KeyEvent.KEYCODE_MEDIA_NEXT)
    fun previous(): ActionResult = dispatchKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
    fun volumeUp(): ActionResult { audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI); return ActionResult.Success }
    fun volumeDown(): ActionResult { audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI); return ActionResult.Success }
    fun mute(): ActionResult { audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_TOGGLE_MUTE, AudioManager.FLAG_SHOW_UI); return ActionResult.Success }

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
