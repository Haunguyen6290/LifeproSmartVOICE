package com.lifepro.smartvoice

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.lifepro.smartvoice.databinding.ItemDiagBinding

class DiagAdapter(private val items: List<Pair<String, String>>) : RecyclerView.Adapter<DiagAdapter.Holder>() {
    class Holder(val binding: ItemDiagBinding) : RecyclerView.ViewHolder(binding.root)
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Holder(ItemDiagBinding.inflate(LayoutInflater.from(parent.context), parent, false))
    override fun getItemCount() = items.size
    override fun onBindViewHolder(h: Holder, position: Int) {
        val (label, value) = items[position]
        h.binding.tvLabel.text = label
        h.binding.tvValue.text = value
        val isAssistantRow = label == h.itemView.context.getString(R.string.diag_assistant)
        val isOk = if (isAssistantRow) {
            value == "Lifepro SmartVOICE"
        } else {
            value in setOf("CÓ", "OK", "SẴN SÀNG", "ONLINE", "ĐÃ CÀI")
        }
        h.binding.tvValue.setTextColor(
            h.itemView.context.getColor(if (isOk) R.color.lifepro_green_dark else android.R.color.holo_red_dark)
        )
    }
}
