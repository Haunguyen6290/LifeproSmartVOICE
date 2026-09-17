package com.lifepro.smartvoice.ui

import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import android.widget.FrameLayout
import android.widget.TextView
import com.lifepro.smartvoice.R

class VoiceSessionOverlayView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    private val waveform: WaveformView?
    private val waveformLeft: WaveformView?
    private val waveformRight: WaveformView?
    private val tvStatus: TextView
    private val tvPartial: TextView
    private val tvBrand: TextView

    init {
        LayoutInflater.from(context).inflate(R.layout.view_voice_overlay, this, true)
        waveform = findViewById(R.id.waveform)
        waveformLeft = findViewById(R.id.waveformLeft)
        waveformRight = findViewById(R.id.waveformRight)
        // lệch pha sóng phải để đối xứng
        waveformRight?.setPhaseOffset(70)
        tvStatus = findViewById(R.id.tvStatus)
        tvPartial = findViewById(R.id.tvPartial)
        tvBrand = findViewById(R.id.tvBrand)
    }

    private fun startWave() {
        waveform?.start()
        waveformLeft?.start()
        waveformRight?.start()
    }

    private fun stopWave() {
        waveform?.stop()
        waveformLeft?.stop()
        waveformRight?.stop()
    }

    fun bind(state: VoiceSessionUiState) {
        when (state) {
            is VoiceSessionUiState.Idle -> {
                tvBrand.text = "Lifepro SmartBOX"
                tvStatus.text = context.getString(R.string.voice_idle)
                tvPartial.text = ""
                tvPartial.visibility = GONE
                stopWave()
            }
            is VoiceSessionUiState.Listening -> {
                tvStatus.text = context.getString(R.string.voice_listening)
                if (state.partialText.isNotEmpty()) {
                    tvPartial.text = "“${state.partialText}”"
                    tvPartial.visibility = VISIBLE
                } else {
                    tvPartial.visibility = GONE
                }
                startWave()
            }
            is VoiceSessionUiState.Processing -> {
                tvStatus.text = context.getString(R.string.voice_processing)
                tvPartial.visibility = GONE
                stopWave()
            }
            is VoiceSessionUiState.Error -> {
                tvStatus.text = state.message
                tvPartial.visibility = GONE
                stopWave()
            }
            is VoiceSessionUiState.Success -> {
                stopWave()
                visibility = GONE
            }
        }
        if (state !is VoiceSessionUiState.Success) visibility = VISIBLE
    }

    fun showIdle() = bind(VoiceSessionUiState.Idle)
}
