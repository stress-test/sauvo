package com.example.bbsolver

import android.content.Context
import android.graphics.*
import android.view.View

/** Lớp phủ tĩnh (không hoạt ảnh): hiện cả 3 nước đi đã tính xong, có thể nhấn mạnh từng bước bằng ‹ ›. */
class OverlayView(ctx: Context) : View(ctx) {
    var moves: List<Move>? = null
    var cfg: Map<String, Float>? = null
    var boxes: List<FloatArray?> = List(3) { null }
    var title = ""
    var sub = ""
    var step = 0
    var showAll = true
    private var body: List<String> = emptyList()
    private var bodyPi: List<Int> = emptyList()
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cols = intArrayOf(0xFF3B8CFF.toInt(), 0xFF2ECC71.toInt(), 0xFFFF7A2F.toInt())

    fun refresh() {
        val mv = moves ?: emptyList()
        body = mv.mapIndexed { i, m -> "${i + 1}. Mảnh ${m.pi + 1} → hàng ${m.r + 1}, cột ${m.c + 1}" + (if (m.lines > 0) " · xóa ${m.lines} đường" else "") }
        bodyPi = mv.map { it.pi }
        invalidate()
    }

    override fun onDraw(cv: Canvas) {
        val c = cfg ?: return
        if (moves.isNullOrEmpty() && title.isEmpty()) return
        val W = width.toFloat(); val H = height.toFloat()
        val cell = c["bs"]!! * W / 8; val x0 = c["bx"]!! * W; val y0 = c["by"]!! * H
        p.pathEffect = null; p.textAlign = Paint.Align.CENTER; p.typeface = Typeface.DEFAULT
        // số 1,2,3 phía trên các mảnh trên khay
        for (i in 0 until 3) {
            val b = boxes.getOrNull(i) ?: continue
            p.style = Paint.Style.FILL; p.color = cols[i]; p.alpha = 255; p.textSize = cell * 0.36f; p.typeface = Typeface.DEFAULT_BOLD
            cv.drawText("${i + 1}", (b[0] + b[2]) / 2, b[1] - 16, p)
        }
        val mv = moves
        val focus = if (showAll) -1 else step
        mv?.forEachIndexed { i, m ->
            val on = focus < 0 || focus == i
            if (on && focus == i) {
                p.style = Paint.Style.FILL; p.color = Color.WHITE; p.alpha = 55
                for (r in 0 until 8) if (((m.rowsFull shr r) and 1) == 1) cv.drawRoundRect(x0, y0 + r * cell + 3, x0 + 8 * cell, y0 + (r + 1) * cell - 3, cell * 0.18f, cell * 0.18f, p)
                for (k in 0 until 8) if (((m.colsFull shr k) and 1) == 1) cv.drawRoundRect(x0 + k * cell + 3, y0, x0 + (k + 1) * cell - 3, y0 + 8 * cell, cell * 0.18f, cell * 0.18f, p)
            }
            val a = if (on) 225 else 70
            for (q in m.cells) {
                val l = x0 + (m.c + q[1]) * cell; val t = y0 + (m.r + q[0]) * cell; val rad = cell * 0.18f
                p.style = Paint.Style.FILL; p.color = cols[m.pi % 3]; p.alpha = a
                cv.drawRoundRect(l + 3, t + 3, l + cell - 3, t + cell - 3, rad, rad, p)
                p.style = Paint.Style.STROKE; p.strokeWidth = if (on && focus == i) 6f else 4f; p.color = Color.WHITE; p.alpha = minOf(255, a + 25)
                cv.drawRoundRect(l + 3, t + 3, l + cell - 3, t + cell - 3, rad, rad, p)
            }
            if (on) {
                p.style = Paint.Style.FILL; p.color = Color.WHITE; p.alpha = 255; p.textSize = cell * 0.55f; p.typeface = Typeface.DEFAULT_BOLD
                val f = m.cells[0]
                cv.drawText("${i + 1}", x0 + (m.c + f[1] + .5f) * cell, y0 + (m.r + f[0] + .5f) * cell + p.textSize / 3, p)
            }
        }
        drawPanel(cv, x0, y0, cell, focus)
    }

    private fun drawPanel(cv: Canvas, x0: Float, y0: Float, cell: Float, focus: Int) {
        val lh = cell * 0.38f
        val lines = body.size + (if (sub.isNotEmpty()) 1 else 0)
        val ph = cell * 0.3f + cell * 0.5f + lh * lines
        val top = (y0 - ph - 14f).coerceAtLeast(16f); val left = x0; val right = x0 + 8 * cell
        p.style = Paint.Style.FILL; p.color = 0xF2161620.toInt(); p.alpha = 242
        cv.drawRoundRect(left, top, right, top + ph, cell * 0.25f, cell * 0.25f, p)
        p.textAlign = Paint.Align.LEFT; p.color = Color.WHITE; p.alpha = 255; p.typeface = Typeface.DEFAULT_BOLD; p.textSize = cell * 0.4f
        var ty = top + cell * 0.30f + cell * 0.3f
        cv.drawText(title, left + cell * 0.35f, ty, p)
        p.textSize = cell * 0.3f
        body.forEachIndexed { i, s ->
            ty += lh
            p.color = cols[bodyPi.getOrElse(i) { 0 } % 3]; cv.drawCircle(left + cell * 0.5f, ty - p.textSize * 0.32f, cell * 0.09f, p)
            val on = focus < 0 || focus == i
            p.typeface = if (focus == i) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            p.color = if (on) 0xFFEDEDF2.toInt() else 0xFF8A8A98.toInt()
            cv.drawText(s, left + cell * 0.8f, ty, p)
        }
        if (sub.isNotEmpty()) { ty += lh; p.typeface = Typeface.DEFAULT; p.color = 0xFFA8A8B8.toInt(); p.textSize = cell * 0.27f; cv.drawText(sub, left + cell * 0.35f, ty, p) }
    }
}
