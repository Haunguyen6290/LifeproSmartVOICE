package com.lifepro.smartvoice.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatTextView

/**
 * V2.6.6: chữ có viền đặc ôm sát ký tự (kiểu chữ sticker), không phải quầng mờ.
 * Vẽ 2 lớp: lớp dưới là nét viền màu [strokeColor], lớp trên là ruột chữ (textColor gốc, do TextView vẽ).
 * Nét Android vẽ đều cả trong lẫn ngoài đường chữ, nên đặt nét = 2 × [strokeWidthPx]
 * rồi vẽ ruột đè lên -> viền lộ ra ngoài đúng [strokeWidthPx], ruột chữ không bị gầy.
 * Dùng cho chữ 1 dòng, wrap_content (logo trên voice card).
 */
class OutlinedTextView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = android.R.attr.textViewStyle
) : AppCompatTextView(context, attrs, defStyleAttr) {

    var strokeColor: Int = Color.WHITE
        set(value) { field = value; invalidate() }

    // Ông chủ chốt 1dp (02/10/2026)
    var strokeWidthPx: Float = 1f * resources.displayMetrics.density
        set(value) { field = value; invalidate() }

    init {
        // Viền tràn ra ngoài khung chữ, chừa chỗ để không bị cắt mép
        val pad = kotlin.math.ceil(strokeWidthPx).toInt()
        setPadding(paddingLeft + pad, paddingTop + pad, paddingRight + pad, paddingBottom + pad)
    }

    override fun onDraw(canvas: Canvas) {
        val l = layout
        if (l != null) {
            val p = paint
            val oldColor = p.color
            val oldStyle = p.style
            val oldWidth = p.strokeWidth
            val oldJoin = p.strokeJoin
            // Lớp 1: viền — vẽ thẳng bằng layout, không gọi setTextColor() (nó invalidate -> vẽ lặp vô tận)
            p.style = Paint.Style.STROKE
            p.strokeWidth = strokeWidthPx * 2
            p.strokeJoin = Paint.Join.ROUND
            p.color = strokeColor
            canvas.save()
            canvas.translate(compoundPaddingLeft.toFloat() - scrollX, extendedPaddingTop.toFloat() - scrollY)
            l.draw(canvas)
            canvas.restore()
            p.style = oldStyle
            p.strokeWidth = oldWidth
            p.strokeJoin = oldJoin
            p.color = oldColor
        }
        // Lớp 2: ruột chữ, TextView tự vẽ như bình thường
        super.onDraw(canvas)
    }
}
