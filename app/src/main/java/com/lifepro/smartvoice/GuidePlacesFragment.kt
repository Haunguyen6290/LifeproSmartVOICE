package com.lifepro.smartvoice

import android.app.AlertDialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.lifepro.smartvoice.databinding.FragmentGuidePlacesBinding
import com.lifepro.smartvoice.places.PlaceCategories
import com.lifepro.smartvoice.settings.SmartVoiceSettings
import kotlinx.coroutines.launch

/**
 * Tab 2 — Hướng dẫn câu lệnh mẫu & Tùy chỉnh danh mục địa điểm tìm quanh xe.
 */
class GuidePlacesFragment : Fragment() {

    private var _binding: FragmentGuidePlacesBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentGuidePlacesBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val settings = SmartVoiceSettings(requireContext())
        renderPlaceCategories(settings)
        binding.btnPlaceReset.setOnClickListener {
            lifecycleScope.launch {
                PlaceCategories.resetToDefaults()
                settings.setPlaceCategoriesJson(null)
                renderPlaceCategories(settings)
                Toast.makeText(requireContext(), "Đã khôi phục mặc định", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun renderPlaceCategories(settings: SmartVoiceSettings) {
        val container = binding.placeCategoriesContainer
        container.removeAllViews()
        for (cat in PlaceCategories.all) {
            val row = layoutInflater.inflate(android.R.layout.simple_list_item_2, container, false)
            val title = row.findViewById<TextView>(android.R.id.text1)
            val subtitle = row.findViewById<TextView>(android.R.id.text2)
            title.text = "${cat.query} (${cat.id})"
            title.textSize = 13f
            subtitle.text = cat.keywords.joinToString(", ")
            subtitle.textSize = 11f
            row.setOnClickListener { showEditPlaceCategoryDialog(cat, settings) }
            container.addView(row)
            val divider = View(requireContext()).apply {
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1)
                setBackgroundColor(0xFFE8EFEA.toInt())
            }
            container.addView(divider)
        }
    }

    private fun showEditPlaceCategoryDialog(cat: PlaceCategories.PlaceCategory, settings: SmartVoiceSettings) {
        val input = EditText(requireContext()).apply {
            setText(cat.keywords.joinToString(", "))
            hint = "Từ khóa, cách nhau bằng dấu phẩy (không dấu, chữ thường)"
        }
        val accInput = EditText(requireContext()).apply {
            setText(cat.keywordsAccented.joinToString(", "))
            hint = "Từ khóa có dấu (nếu có), cách nhau bằng dấu phẩy"
        }
        val queryInput = EditText(requireContext()).apply {
            setText(cat.query)
            hint = "Tên hiển thị / gửi sang bản đồ (có dấu)"
        }
        val layout = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 16, 32, 0)
            addView(TextView(context).apply { text = "Tên hiển thị"; textSize = 12f })
            addView(queryInput)
            addView(TextView(context).apply { text = "Từ khóa (không dấu)"; textSize = 12f })
            addView(input)
            addView(TextView(context).apply { text = "Từ khóa có dấu"; textSize = 12f })
            addView(accInput)
        }
        AlertDialog.Builder(requireContext())
            .setTitle("Sửa: ${cat.id}")
            .setView(layout)
            .setPositiveButton("Lưu") { _, _ ->
                val newQuery = queryInput.text.toString().trim().ifEmpty { cat.query }
                val newKws = input.text.toString().split(",").map { it.trim().lowercase() }.filter { it.isNotEmpty() }
                val newKwsAcc = accInput.text.toString().split(",").map { it.trim() }.filter { it.isNotEmpty() }
                if (newKws.isEmpty() && newKwsAcc.isEmpty()) {
                    Toast.makeText(requireContext(), "Phải có ít nhất một từ khóa", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val updated = PlaceCategories.PlaceCategory(cat.id, newQuery, newKws, newKwsAcc)
                PlaceCategories.setAll(PlaceCategories.all.map { if (it.id == cat.id) updated else it })
                lifecycleScope.launch {
                    settings.setPlaceCategoriesJson(PlaceCategories.toJson())
                    renderPlaceCategories(settings)
                }
            }
            .setNegativeButton("Hủy", null)
            .show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
