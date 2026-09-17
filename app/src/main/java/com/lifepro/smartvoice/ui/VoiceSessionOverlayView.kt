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

    private val waveform: WaveformView
    private val tvStatus: TextView
    private val tvPartial: TextView
    private val tvBrand: TextView

    init {
        LayoutInflater.from(context).inflate(R.layout.view_voice_overlay, this, true)
        waveform = findViewById(R.id.waveform)
        tvStatus = findViewById(R.id.tvStatus)
        tvPartial = findViewById(R.id.tvPartial)
        tvBrand = findViewById(R.id.tvBrand)
    }

    fun bind(state: VoiceSessionUiState) {
        when (state) {
            is VoiceSessionUiState.Idle -> {
                tvBrand.text = "Lifepro SmartVOICE"
                tvStatus.text = context.getString(R.string.voice_idle)
                tvPartial.text = ""
                tvPartial.visibility = GONE
                waveform.stop()
            }
            is VoiceSessionUiState.Listening -> {
                tvStatus.text = context.getString(R.string.voice_listening)
                if (state.partialText.isNotEmpty()) {
                    tvPartial.text = "“${state.partialText}”"
                    tvPartial.visibility = VISIBLE
                } else {
                    tvPartial.visibility = GONE
                }
                waveform.start()
            }
            is VoiceSessionUiState.Processing -> {
                tvStatus.text = context.getString(R.string.voice_processing)
                tvPartial.visibility = GONE
                waveform.stop()
            }
            is VoiceSessionUiState.Error -> {
                tvStatus.text = state.message
                tvPartial.visibility = GONE
                waveform.stop()
            }
            is VoiceSessionUiState.Success -> {
                waveform.stop()
                visibility = GONE
            }
        }
        if (state !is VoiceSessionUiState.Success) visibility = VISIBLE
    }

    fun showIdle() = bind(VoiceSessionUiState.Idle)
}
