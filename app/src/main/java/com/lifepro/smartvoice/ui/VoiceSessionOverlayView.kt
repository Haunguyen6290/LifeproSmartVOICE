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
    private val tvHeard: TextView
    private val tvBrand: TextView
    private var onDismiss: (() -> Unit)? = null

    init {
        LayoutInflater.from(context).inflate(R.layout.view_voice_overlay, this, true)
        waveform = findViewById(R.id.waveform)
        waveformLeft = findViewById(R.id.waveformLeft)
        waveformRight = findViewById(R.id.waveformRight)
        waveformRight?.setPhaseOffset(70)
        tvStatus = findViewById(R.id.tvStatus)
        tvPartial = findViewById(R.id.tvPartial)
        tvHeard = findViewById(R.id.tvHeard)
        tvBrand = findViewById(R.id.tvBrand)
        setOnClickListener { onDismiss?.invoke() }
        findViewById<android.view.View>(R.id.overlayScrim)?.setOnClickListener { onDismiss?.invoke() }
        findViewById<android.view.View>(R.id.voiceCard)?.setOnClickListener { }
    }

    fun setOnDismiss(action: () -> Unit) { onDismiss = action }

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
                tvBrand.text = "Lifepro SmartVOICE"
                tvStatus.text = context.getString(R.string.voice_idle)
                tvPartial.text = ""
                tvPartial.visibility = GONE
                tvHeard.text = ""
                tvHeard.visibility = GONE
                stopWave()
            }
            is VoiceSessionUiState.Listening -> {
                // Hiển thị statusHint nếu có (vd: "Đang kết nối..."), không thì "Tôi nghe"
                tvStatus.text = if (state.statusHint.isNotEmpty()) state.statusHint else context.getString(R.string.voice_listening)
                // Đổi màu chữ status sang xanh đậm khi đang nghe
                tvStatus.setTextColor(0xFF1B5E20.toInt())
                if (state.partialText.isNotEmpty()) {
                    tvPartial.text = "\"${state.partialText}\""
                    tvPartial.visibility = VISIBLE
                } else {
                    tvPartial.text = ""
                    tvPartial.visibility = GONE
                }
                tvHeard.visibility = GONE
                startWave()
            }
            is VoiceSessionUiState.Processing -> {
                tvStatus.text = context.getString(R.string.voice_processing)
                if (state.partialText.isNotEmpty()) {
                    tvPartial.text = "\"${state.partialText}\""
                    tvPartial.visibility = VISIBLE
                } else {
                    tvPartial.visibility = GONE
                }
                tvHeard.visibility = GONE
                stopWave()
            }
            is VoiceSessionUiState.Error -> {
                tvStatus.text = state.message
                tvPartial.visibility = GONE
                if (state.heardText.isNotEmpty()) {
                    tvHeard.text = "Bạn vừa nói: \"${state.heardText}\""
                    tvHeard.visibility = VISIBLE
                } else {
                    tvHeard.visibility = GONE
                }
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
