package com.example.bbsolver

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View

/**
 * Bước kiểm tra: vẽ ĐÚNG CHỖ trên màn hình game những gì app đọc được
 * (ô bảng = khung xanh lá, 3 mảnh = khối màu trên khay), nên so sánh bằng mắt rất dễ.
 * Sai thì chạm ô trên bảng để bật/tắt, hoặc sửa mảnh ở dải dưới (⟳ xoay · ⇆ lật · ▸ hình tiếp theo).
 */
class ConfirmView(ctx: Context, private val sc: Scan,
                  private val onSolve: (IntArray, List<List<IntArray>>) -> Unit,
                  private val onCancel: () -> Unit, private val onDebug: () -> Unit) : View(ctx) {
    private val g = sc.geo
    private val b = Array(8) { r -> BooleanArray(8) { k -> ((sc.board[r] shr k) and 1) == 1 } }
    private val pg = Array(3) { i -> Array(5) { BooleanArray(5) }.also { grid -> sc.pieces[i].forEach { if (it[0] < 5 && it[1] < 5) grid[it[0]][it[1]] = true } } }
    private val idx = IntArray(3)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pc = intArrayOf(0xFF3B8CFF.toInt(), 0xFF2ECC71.toInt(), 0xFFFF7A2F.toInt())
    private val bSolve = RectF(); private val bCancel = RectF(); private val bDebug = RectF()
    private val tb = Array(3) { Array(3) { RectF() } }
    private val labels = arrayOf("⟳", "⇆", "▸")
    private var qc = 0f; private var gridTop = 0f; private var backTop = 0f
    private val gx = FloatArray(3)

    private fun layout() {
        val W = width.toFloat(); val H = height.toFloat()
        val ah = H * 0.048f; val aTop = H * 0.968f - ah
        bCancel.set(W * 0.04f, aTop, W * 0.30f, aTop + ah); bDebug.set(W * 0.32f, aTop, W * 0.58f, aTop + ah); bSolve.set(W * 0.60f, aTop, W * 0.96f, aTop + ah)
        val th = H * 0.032f; val toolTop = aTop - 12 - th
        qc = W / 3 * 0.6f / 5; val gridBottom = toolTop - 10; gridTop = gridBottom - 5 * qc; backTop = gridTop - H * 0.03f
        for (i in 0 until 3) {
            gx[i] = W * (i + .5f) / 3 - 2.5f * qc
            val bw = qc * 1.6f
            for (j in 0 until 3) tb[i][j].set(gx[i] + j * (bw + qc * 0.1f), toolTop, gx[i] + j * (bw + qc * 0.1f) + bw, toolTop + th)
        }
    }

    private fun cellsOf(gr: Array<BooleanArray>): List<IntArray> {
        val a = ArrayList<IntArray>(); for (r in 0 until 5) for (k in 0 until 5) if (gr[r][k]) a.add(intArrayOf(r, k))
        if (a.isEmpty()) return a
        val mr = a.minOf { it[0] }; val mk = a.minOf { it[1] }
        return a.map { intArrayOf(it[0] - mr, it[1] - mk) }
    }
    private fun setGrid(i: Int, cs: List<IntArray>) { pg[i].forEach { it.fill(false) }; cs.forEach { if (it[0] < 5 && it[1] < 5) pg[i][it[0]][it[1]] = true } }

    private fun tool(i: Int, j: Int) {
        val cs = cellsOf(pg[i])
        when (j) {
            0 -> if (cs.isNotEmpty()) { val h = cs.maxOf { it[0] } + 1; setGrid(i, cs.map { intArrayOf(it[1], h - 1 - it[0]) }) }
            1 -> if (cs.isNotEmpty()) { val w = cs.maxOf { it[1] } + 1; setGrid(i, cs.map { intArrayOf(it[0], w - 1 - it[1]) }) }
            else -> { idx[i] = (idx[i] + 1) % Solver.SHAPES.size; setGrid(i, Solver.SHAPES[idx[i]]) }
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.action != MotionEvent.ACTION_DOWN) return true
        layout()
        val x = e.x; val y = e.y; val W = width.toFloat(); val H = height.toFloat()
        if (bSolve.contains(x, y)) { onSolve(IntArray(8) { r -> var m = 0; for (k in 0 until 8) if (b[r][k]) m = m or (1 shl k); m }, pg.map { cellsOf(it) }); return true }
        if (bCancel.contains(x, y)) { onCancel(); return true }
        if (bDebug.contains(x, y)) { onDebug(); return true }
        for (i in 0 until 3) for (j in 0 until 3) if (tb[i][j].contains(x, y)) { tool(i, j); invalidate(); return true }
        val cell = g["bs"]!! * W / 8; val x0 = g["bx"]!! * W; val y0 = g["by"]!! * H
        val c = Math.floor(((x - x0) / cell).toDouble()).toInt(); val r = Math.floor(((y - y0) / cell).toDouble()).toInt()
        if (c in 0..7 && r in 0..7) { b[r][c] = !b[r][c]; invalidate(); return true }
        for (i in 0 until 3) {
            val k = Math.floor(((x - gx[i]) / qc).toDouble()).toInt(); val rr = Math.floor(((y - gridTop) / qc).toDouble()).toInt()
            if (k in 0..4 && rr in 0..4) { pg[i][rr][k] = !pg[i][rr][k]; invalidate(); return true }
        }
        return true
    }

    override fun onDraw(cv: Canvas) {
        layout(); val W = width.toFloat(); val H = height.toFloat()
        val cell = g["bs"]!! * W / 8; val x0 = g["bx"]!! * W; val y0 = g["by"]!! * H
        // ô bảng app đọc là CÓ KHỐI
        for (r in 0 until 8) for (k in 0 until 8) if (b[r][k]) {
            p.style = Paint.Style.FILL; p.color = 0xFF39E36E.toInt(); p.alpha = 70
            cv.drawRoundRect(x0 + k * cell + 4, y0 + r * cell + 4, x0 + (k + 1) * cell - 4, y0 + (r + 1) * cell - 4, cell * 0.16f, cell * 0.16f, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 5f; p.alpha = 235
            cv.drawRoundRect(x0 + k * cell + 4, y0 + r * cell + 4, x0 + (k + 1) * cell - 4, y0 + (r + 1) * cell - 4, cell * 0.16f, cell * 0.16f, p)
        }
        // 3 mảnh app đọc: vẽ chồng đúng vị trí mảnh thật trên khay
        val tc = if (sc.cell > 0f) sc.cell else cell * g["ts"]!!
        val sp = 0.328f * g["bs"]!! * W
        for (i in 0 until 3) {
            val cs = cellsOf(pg[i]); if (cs.isEmpty()) continue
            val bx = sc.boxes.getOrNull(i)
            val w = cs.maxOf { it[1] } + 1; val h = cs.maxOf { it[0] } + 1
            val ax = bx?.get(0) ?: ((g["bx"]!! + g["bs"]!! / 2) * W + (i - 1) * sp - w * tc / 2)
            val ay = bx?.get(1) ?: ((g["ty"]!! + g["th"]!! * 0.3f) * H - h * tc / 2)
            for (q in cs) {
                p.style = Paint.Style.FILL; p.color = pc[i]; p.alpha = 130
                cv.drawRect(ax + q[1] * tc + 2, ay + q[0] * tc + 2, ax + (q[1] + 1) * tc - 2, ay + (q[0] + 1) * tc - 2, p)
                p.style = Paint.Style.STROKE; p.strokeWidth = 4f; p.color = Color.WHITE; p.alpha = 255
                cv.drawRect(ax + q[1] * tc + 2, ay + q[0] * tc + 2, ax + (q[1] + 1) * tc - 2, ay + (q[0] + 1) * tc - 2, p)
            }
            p.style = Paint.Style.FILL; p.color = pc[i]; p.alpha = 255; p.textAlign = Paint.Align.CENTER; p.textSize = cell * 0.36f; p.typeface = Typeface.DEFAULT_BOLD
            cv.drawText("${i + 1}", ax + w * tc / 2, ay - 14, p)
        }
        // dải sửa phía dưới
        p.style = Paint.Style.FILL; p.color = 0xF0121218.toInt(); p.alpha = 240
        cv.drawRoundRect(0f, backTop, W, H, 36f, 36f, p)
        p.textAlign = Paint.Align.CENTER; p.color = Color.WHITE; p.typeface = Typeface.DEFAULT; p.textSize = cell * 0.27f
        cv.drawText("So khung xanh lá và khối màu với game. Sai thì chạm ô trên bảng, hoặc sửa mảnh ở dưới.", W / 2, backTop + cell * 0.3f, p)
        for (i in 0 until 3) {
            p.color = pc[i]; p.textSize = qc * 0.8f; p.typeface = Typeface.DEFAULT_BOLD; cv.drawText("Mảnh ${i + 1}", W * (i + .5f) / 3, gridTop - 10f, p)
            for (r in 0 until 5) for (k in 0 until 5) {
                p.color = if (pg[i][r][k]) pc[i] else 0xFF2A2A34.toInt()
                cv.drawRoundRect(gx[i] + k * qc + 1.5f, gridTop + r * qc + 1.5f, gx[i] + (k + 1) * qc - 1.5f, gridTop + (r + 1) * qc - 1.5f, 6f, 6f, p)
            }
            for (j in 0 until 3) {
                p.color = 0xFF3A3A46.toInt(); cv.drawRoundRect(tb[i][j], 16f, 16f, p)
                p.color = Color.WHITE; p.typeface = Typeface.DEFAULT; p.textSize = qc * 0.9f; cv.drawText(labels[j], tb[i][j].centerX(), tb[i][j].centerY() + p.textSize / 3, p)
            }
        }
        p.color = 0xFF3A3A46.toInt(); cv.drawRoundRect(bCancel, 30f, 30f, p); cv.drawRoundRect(bDebug, 30f, 30f, p)
        p.color = 0xFFFF7A2F.toInt(); cv.drawRoundRect(bSolve, 30f, 30f, p)
        p.color = Color.WHITE; p.typeface = Typeface.DEFAULT_BOLD; p.textSize = bSolve.height() * 0.36f
        cv.drawText("Hủy", bCancel.centerX(), bCancel.centerY() + p.textSize / 3, p)
        cv.drawText("Lưu ảnh", bDebug.centerX(), bDebug.centerY() + p.textSize / 3, p)
        cv.drawText("GIẢI", bSolve.centerX(), bSolve.centerY() + p.textSize / 3, p)
    }
}
