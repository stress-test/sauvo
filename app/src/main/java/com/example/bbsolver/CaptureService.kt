package com.example.bbsolver

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.*
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import android.provider.Settings
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class CaptureService : Service() {
    private lateinit var wm: WindowManager
    private var projection: MediaProjection? = null
    private var reader: ImageReader? = null
    private var vd: VirtualDisplay? = null
    private var overlay: OverlayView? = null
    private var bar: LinearLayout? = null
    private var calib: CalibView? = null
    private var confirm: ConfirmView? = null
    private lateinit var goBtn: TextView
    private lateinit var prevBtn: TextView
    private lateinit var nextBtn: TextView
    private lateinit var stepLbl: TextView
    private val type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
    private val barLp = WindowManager.LayoutParams(-2, -2, type, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT)
    private val h = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val busy = AtomicBoolean(false)
    private val playing = AtomicBoolean(false)
    @Volatile private var sessionOk = false
    private val rnd = java.util.Random()
    private lateinit var modeBtn: TextView
    private var row1v: LinearLayout? = null
    private var row2v: LinearLayout? = null
    private var W = 0; private var H = 0
    private var lastFrame: Frame? = null
    private var lastScan: Scan? = null
    private val lock = Any()
    private var held: android.media.Image? = null
    private val seq = java.util.concurrent.atomic.AtomicLong()
    private val frameThread = HandlerThread("bb-frames").apply { start() }

    override fun onBind(i: Intent?): IBinder? = null

    private fun fullLp(touch: Boolean) = WindowManager.LayoutParams(-1, -1, type,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or (if (touch) 0 else WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE),
        PixelFormat.TRANSLUCENT).apply {
        if (Build.VERSION.SDK_INT >= 28) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
    }

    @Suppress("DEPRECATION")
    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("bb", "BB Solver", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, "bb").setContentTitle("Block Blast Solver đang chạy").setContentText("Mở game và bấm GIẢI").setSmallIcon(android.R.drawable.ic_menu_search).build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION) else startForeground(1, n)
        val data = i?.getParcelableExtra<Intent>("data")
        if (data == null) { stopSelf(); return START_NOT_STICKY }
        projection = (getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager).getMediaProjection(i!!.getIntExtra("code", 0), data)
        projection!!.registerCallback(object : MediaProjection.Callback() { override fun onStop() { stopSelf() } }, h)
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val dm = DisplayMetrics(); wm.defaultDisplay.getRealMetrics(dm)
        W = dm.widthPixels; H = dm.heightPixels
        reader = ImageReader.newInstance(W, H, PixelFormat.RGBA_8888, 3)
        reader!!.setOnImageAvailableListener({ r ->
            val img = try { r.acquireLatestImage() } catch (e: Exception) { null }
            if (img != null) synchronized(lock) { held?.close(); held = img; seq.incrementAndGet() }
        }, Handler(frameThread.looper))
        vd = projection!!.createVirtualDisplay("bb", W, H, dm.densityDpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader!!.surface, null, null)
        overlay = OverlayView(this).also { wm.addView(it, fullLp(false)) }
        buildBar()
        getSharedPreferences("cfg", 0).edit().putBoolean("running", true).apply()
        toast("Sẵn sàng · mở game và bấm GIẢI")
        return START_NOT_STICKY
    }

    private fun pill(c: Int, r: Float) = GradientDrawable().apply { setColor(c); cornerRadius = r }

    private fun btn(t: String, col: Int, act: () -> Unit) = TextView(this).apply {
        text = t; textSize = 15f; setTextColor(Color.WHITE); setPadding(28, 16, 28, 16); background = pill(col, 60f)
        layoutParams = LinearLayout.LayoutParams(-2, -2).apply { setMargins(5, 4, 5, 4) }; setOnClickListener { act() }
    }

    private fun buildBar() {
        val b = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; background = pill(0xE0181820.toInt(), 90f); setPadding(10, 8, 10, 8) }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val row1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val row2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; visibility = View.GONE }
        goBtn = btn("▶ GIẢI", 0xFFFF6B2C.toInt()) { onGo() }
        modeBtn = btn(modeLabel(), 0xFF3A3A46.toInt()) { cycleMode() }
        prevBtn = btn("‹", 0xFF3A3A46.toInt()) { moveStep(-1) }
        nextBtn = btn("›", 0xFF3A3A46.toInt()) { moveStep(1) }
        stepLbl = TextView(this).apply { setTextColor(Color.WHITE); textSize = 14f; setPadding(8, 0, 8, 0) }
        listOf(prevBtn, stepLbl, nextBtn).forEach { it.visibility = View.GONE }
        row1.addView(goBtn); row1.addView(prevBtn); row1.addView(stepLbl); row1.addView(nextBtn); row1.addView(modeBtn)
        row1.addView(btn("⋯", 0xFF3A3A46.toInt()) { row2.visibility = if (row2.visibility == View.GONE) View.VISIBLE else View.GONE })
        row1.addView(btn("✕", 0xFF3A3A46.toInt()) { stopSelf() })
        row2.addView(btn("≡ Cả 3", 0xFF3A3A46.toInt()) { overlay?.let { it.showAll = !it.showAll; it.invalidate(); updateStepper() } })
        row2.addView(btn("✎ Sửa", 0xFF3A3A46.toInt()) { edit() })
        row2.addView(btn("⌖", 0xFF3A3A46.toInt()) { calibrate() })
        row2.addView(btn("🐞", 0xFF3A3A46.toInt()) { saveDebug() })
        col.addView(row1); col.addView(row2)
        row1v = row1; row2v = row2
        val handle = TextView(this).apply { text = "BB"; textSize = 14f; setTextColor(0xFFFF6B2C.toInt()); setTypeface(typeface, android.graphics.Typeface.BOLD); setPadding(22, 12, 22, 12) }
        handle.setOnTouchListener(object : View.OnTouchListener {
            var sx = 0f; var sy = 0f; var ox = 0; var oy = 0; var moved = false
            override fun onTouch(v: View, e: MotionEvent): Boolean {
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> { sx = e.rawX; sy = e.rawY; ox = barLp.x; oy = barLp.y; moved = false }
                    MotionEvent.ACTION_MOVE -> {
                        if (Math.abs(e.rawX - sx) + Math.abs(e.rawY - sy) > 14) moved = true
                        if (moved) { barLp.x = ox + (e.rawX - sx).toInt(); barLp.y = oy + (e.rawY - sy).toInt(); wm.updateViewLayout(b, barLp) }
                    }
                    MotionEvent.ACTION_UP -> if (!moved) col.visibility = if (col.visibility == View.VISIBLE) View.GONE else View.VISIBLE
                }
                return true
            }
        })
        b.addView(handle); b.addView(col)
        barLp.gravity = Gravity.TOP or Gravity.START; barLp.x = 16; barLp.y = H / 2
        bar = b; wm.addView(b, barLp)
    }

    private fun moveStep(d: Int) {
        val ov = overlay ?: return; val n = ov.moves?.size ?: return
        if (ov.showAll) { ov.showAll = false; ov.step = if (d > 0) 0 else n - 1 } else ov.step = (ov.step + d).coerceIn(0, n - 1)
        ov.invalidate(); updateStepper()
    }

    private fun updateStepper() {
        val ov = overlay; val n = ov?.moves?.size ?: 0
        val v = if (n > 0) View.VISIBLE else View.GONE
        prevBtn.visibility = v; nextBtn.visibility = v; stepLbl.visibility = v
        if (n > 0) { stepLbl.text = if (ov!!.showAll) "Cả $n" else "${ov.step + 1}/$n"; prevBtn.alpha = if (!ov.showAll && ov.step == 0) 0.35f else 1f; nextBtn.alpha = if (!ov.showAll && ov.step == n - 1) 0.35f else 1f }
    }

    private fun idle() { busy.set(false); goBtn.text = "▶ GIẢI"; overlay?.visibility = View.VISIBLE; bar?.visibility = View.VISIBLE }

    private fun grabFrame(): Frame? = synchronized(lock) {
        val img = held ?: return@synchronized lastFrame
        val pl = img.planes[0]; val stride = pl.rowStride; val bb = pl.buffer.duplicate()
        val arr = ByteArray(stride * H); bb.rewind(); bb.get(arr, 0, minOf(bb.remaining(), arr.size))
        Frame(arr, stride, W, H).also { lastFrame = it }
    }

    /** Chờ khung hình MỚI sau khi ẩn lớp phủ; quét tối đa 3 lần, chỉ chốt khi hai lần liên tiếp giống hệt nhau. */
    private fun capture(cfg: Map<String, Float>, s0: Long): Scan? {
        val end = SystemClock.elapsedRealtime() + 700
        while (seq.get() <= s0 && SystemClock.elapsedRealtime() < end) Thread.sleep(20)
        Thread.sleep(100)
        var prev: Scan? = null
        repeat(3) {
            val f = grabFrame()
            if (f != null) {
                val g = Detector.geometry(f, cfg)
                val pr = Detector.pieces(f, g)
                val cur = Scan(Detector.board(f, g), pr.pieces, g, pr.boxes, pr.cell)
                if (prev != null && prev!!.key() == cur.key()) return cur
                prev = cur
            }
            Thread.sleep(130)
        }
        return prev
    }

    private fun scan() {
        if (!busy.compareAndSet(false, true)) return
        val s0 = seq.get()
        goBtn.text = "…"; overlay?.visibility = View.INVISIBLE; bar?.visibility = View.INVISIBLE
        val cfg = Cfg.load(this)
        worker.execute {
            try {
                val sc = capture(cfg, s0)
                if (sc == null) { h.post { toast("Chưa chụp được màn hình, thử lại"); idle() }; return@execute }
                h.post {
                    lastScan = sc
                    if (cfg["confirm"]!! >= 0.5f && !(mode() == 2 && sessionOk)) openConfirm(sc) else startSolve(sc)
                }
            } catch (e: Throwable) { h.post { toast("Lỗi: ${e.message}"); idle() } }
        }
    }

    /** Hiện những gì đọc được ngay trên game để bạn kiểm tra / sửa trước khi giải. */
    private fun openConfirm(sc: Scan) {
        if (confirm != null) return
        overlay?.visibility = View.INVISIBLE; bar?.visibility = View.GONE
        val v = ConfirmView(this, sc, { rows, ps ->
            h.post { sessionOk = true; closeConfirm(); startSolve(Scan(rows, ps, sc.geo, sc.boxes, sc.cell)) }
        }, { h.post { closeConfirm(); idle() } }, { saveDebug() })
        confirm = v; wm.addView(v, fullLp(true))
    }

    private fun closeConfirm() { confirm?.let { runCatching { wm.removeView(it) } }; confirm = null }

    /** Tính XONG toàn bộ (AI + kiểm tra lại luật) rồi mới hiển thị. */
    private fun startSolve(sc: Scan) {
        busy.set(true); lastScan = sc
        bar?.visibility = View.VISIBLE; overlay?.visibility = View.INVISIBLE
        goBtn.text = "AI 0%"
        val budget = (Cfg.load(this)["think"]!! * 1000).toLong()
        worker.execute {
            try {
                val t0 = SystemClock.elapsedRealtime()
                var sol = if (budget > 0) Solver.solveAI(sc.board, sc.pieces, budget) { p -> h.post { goBtn.text = "AI ${(p * 100).toInt()}%" } } else Solver.solve(sc.board, sc.pieces)
                if (sol != null && !Solver.verify(sc.board, sc.pieces, sol)) sol = Solver.solve(sc.board, sc.pieces)
                if (sol != null && !Solver.verify(sc.board, sc.pieces, sol)) sol = null
                if (mode() >= 1 && sol != null) {      // chế độ tự chơi: kéo mảnh thay bạn
                    playing.set(true); h.post { enterPlayUi() }
                    playLoop(sc, sol, mode() == 2)
                    h.post { exitPlayUi(); idle() }
                    return@execute
                }
                val sec = (SystemClock.elapsedRealtime() - t0) / 1000.0
                h.post { show(sc, sol, "AI tối ưu · %.1fs · đã kiểm tra luật".format(sec)); idle() }
            } catch (e: Throwable) { h.post { toast("Lỗi: ${e.message}"); idle() } }
        }
    }

    private fun show(sc: Scan, s: Solution?, note: String) {
        val ov = overlay ?: return
        val seen = sc.pieces.count { it.isNotEmpty() }
        ov.cfg = sc.geo; ov.boxes = sc.boxes; ov.moves = s?.moves; ov.step = 0; ov.showAll = true
        ov.title = when {
            s == null -> "Không có nước đi"
            !s.complete -> "Chỉ đặt được ${s.moves.size}/${s.total} mảnh"
            else -> "Thứ tự: " + s.moves.joinToString(" → ") { "mảnh ${it.pi + 1}" }
        }
        ov.sub = if (s == null) "Hết chỗ đặt hoặc chưa đọc được mảnh · bấm ⋯ rồi ✎ để kiểm tra" else (if (seen < 3) "Thấy $seen/3 mảnh · " else "") + note
        ov.refresh(); updateStepper()
        ov.visibility = View.VISIBLE
    }

    private fun edit() {
        val s = lastScan
        if (s == null) { toast("Hãy bấm GIẢI trước"); return }
        if (busy.get() || confirm != null) return
        busy.set(true); openConfirm(s)
    }

    private fun calibrate() {
        if (busy.get() || calib != null) return
        bar?.visibility = View.GONE; overlay?.visibility = View.INVISIBLE
        val v = CalibView(this) { pts ->
            h.post {
                calib?.let { runCatching { wm.removeView(it) } }; calib = null; idle()
                val a = pts[0]; val b = pts[1]; val c = pts[2]; val d = pts[3]
                if (b.x <= a.x || b.y <= a.y || d.y <= c.y) toast("Căn chỉnh sai thứ tự, thử lại")
                else {
                    getSharedPreferences("cfg", 0).edit().putFloat("bx", a.x / W).putFloat("by", a.y / H).putFloat("bs", (b.x - a.x) / W)
                        .putFloat("auto", 0f).putFloat("ty", c.y / H).putFloat("th", (d.y - c.y) / H).putBoolean("calib", true).apply()
                    toast("Đã lưu căn chỉnh tay ✓ (tắt tự dò bảng)")
                }
            }
        }
        calib = v; wm.addView(v, fullLp(true))
    }

    private fun saveDebug() {
        val f = lastFrame; val sc = lastScan
        if (f == null || sc == null) { toast("Hãy bấm GIẢI trước"); return }
        worker.execute {
            try { val n = Debug.save(this, f, sc); h.post { toast("Đã lưu ảnh: $n") } }
            catch (e: Throwable) { h.post { toast("Lỗi lưu ảnh: ${e.message}") } }
        }
    }

    // ======================= TỰ CHƠI =======================
    private fun mode() = getSharedPreferences("cfg", 0).getFloat("mode", 0f).toInt()
    private fun modeLabel() = when (mode()) { 1 -> "①"; 2 -> "∞"; else -> "💡" }
    private fun cycleMode() {
        val n = (mode() + 1) % 3
        getSharedPreferences("cfg", 0).edit().putFloat("mode", n.toFloat()).apply(); modeBtn.text = modeLabel()
        toast(when (n) { 0 -> "Chế độ: chỉ gợi ý"; 1 -> "Chế độ: tự kéo 1 lượt rồi dừng"; else -> "Chế độ: tự chơi liên tục" })
    }
    private fun onGo() { if (playing.get()) { playing.set(false); toast("Đang dừng…") } else scan() }
    private fun openA11y() { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }

    /** Khi tự chơi: thu thanh điều khiển về góc trên bên phải (không nằm trên đường kéo), chỉ còn nút DỪNG. */
    private fun enterPlayUi() {
        row2v?.visibility = View.GONE; prevBtn.visibility = View.GONE; nextBtn.visibility = View.GONE; stepLbl.visibility = View.GONE
        overlay?.visibility = View.INVISIBLE; bar?.visibility = View.VISIBLE; goBtn.text = "■ DỪNG"
        bar?.let { barLp.gravity = Gravity.TOP or Gravity.END; barLp.x = 16; barLp.y = (H * 0.02f).toInt(); wm.updateViewLayout(it, barLp) }
    }
    private fun exitPlayUi() {
        playing.set(false)
        overlay?.let { it.moves = null; it.title = ""; it.sub = ""; it.invalidate() }
        bar?.let { barLp.gravity = Gravity.TOP or Gravity.START; barLp.x = 16; barLp.y = H / 2; wm.updateViewLayout(it, barLp) }
        goBtn.text = "▶ GIẢI"; updateStepper()
    }
    private fun status(t: String) { h.post { goBtn.text = "■ DỪNG · $t" } }

    /** Đọc màn hình hiện tại (không ẩn lớp phủ vì lúc này không có lớp phủ); chốt khi hai lần liên tiếp giống nhau. */
    private fun scanStable(cfg: Map<String, Float>, tries: Int = 4): Scan? {
        var prev: Scan? = null
        repeat(tries) {
            val f = grabFrame()
            if (f != null) {
                val g = Detector.geometry(f, cfg); val pr = Detector.pieces(f, g)
                val cur = Scan(Detector.board(f, g), pr.pieces, g, pr.boxes, pr.cell)
                if (prev != null && prev!!.key() == cur.key()) return cur
                prev = cur
            }
            Thread.sleep(140)
        }
        return prev
    }

    private fun solveVerified(sc: Scan, budget: Long): Solution? {
        var s = if (budget > 0) Solver.solveAI(sc.board, sc.pieces, budget) { } else Solver.solve(sc.board, sc.pieces)
        if (s != null && !Solver.verify(sc.board, sc.pieces, s)) s = Solver.solve(sc.board, sc.pieces)
        if (s != null && !Solver.verify(sc.board, sc.pieces, s)) s = null
        return s
    }

    private fun sameShape(a: List<IntArray>, b: List<IntArray>) = a.map { it[0] * 8 + it[1] }.sorted() == b.map { it[0] * 8 + it[1] }.sorted()
    private fun waitMs(cfg: Map<String, Float>) = (550 + 700 * cfg["speed"]!!).toLong()

    private fun dragMove(svc: GestureService, cur: Scan, m: Move, cfg: Map<String, Float>): Boolean {
        val g = cur.geo; val cell = g["bs"]!! * W / 8; val x0 = g["bx"]!! * W; val y0 = g["by"]!! * H
        val bx = cur.boxes.getOrNull(m.pi)
        val gx = if (bx != null) (bx[0] + bx[2]) / 2 else (g["bx"]!! + g["bs"]!! / 2) * W + (m.pi - 1) * 0.328f * g["bs"]!! * W
        val gy = if (bx != null) (bx[1] + bx[3]) / 2 else (g["ty"]!! + g["th"]!! * 0.3f) * H
        val pw = m.cells.maxOf { it[1] } + 1; val ph = m.cells.maxOf { it[0] } + 1
        val sp = getSharedPreferences("cfg", 0); val offR = sp.getFloat("offR", 0f); val offC = sp.getFloat("offC", 0f)
        val jit = cfg["jitter"]!! >= 0.5f
        fun j(a: Float) = if (jit) (rnd.nextFloat() * 2 - 1) * a else 0f
        val tx = (x0 + (m.c + pw / 2f - offC) * cell + j(cell * 0.12f)).coerceIn(2f, W - 2f)
        val ty = (y0 + (m.r + ph / 2f - offR) * cell + j(cell * 0.12f)).coerceIn(2f, H - 2f)
        val dur = ((220 + 480 * cfg["speed"]!!) * (if (jit) 0.85f + rnd.nextFloat() * 0.3f else 1f)).toLong()
        return svc.drag(gx + j(6f), gy + j(6f), tx, ty, dur)
    }

    private class Out(val kind: Int, val scan: Scan?, val msg: String = "")   // 0 xong · 1 lập kế hoạch lại · 2 dừng

    /** Thực hiện các nước của một lượt; sau MỖI nước đọc lại bảng và so với kết quả dự kiến. */
    private fun runMoves(svc: GestureService, start: Scan, s: Solution, cfg: Map<String, Float>): Out {
        var cur = start; var i = 0; var retries = 0
        while (i < s.moves.size) {
            if (!playing.get()) return Out(2, null, "Đã dừng")
            val m = s.moves[i]; val prevBoard = cur.board
            if (!dragMove(svc, cur, m, cfg)) return Out(2, null, "Cử chỉ bị hệ thống hủy")
            Thread.sleep(waitMs(cfg))
            val obs = scanStable(cfg) ?: return Out(2, null, "Không đọc được màn hình")
            if (obs.board.contentEquals(m.after)) {
                retries = 0
                if (i == s.moves.size - 1) return Out(0, obs)
                val ok = (i + 1 until s.moves.size).all { k -> sameShape(obs.pieces[s.moves[k].pi], s.moves[k].cells) }
                if (!ok) return Out(1, obs)
                cur = obs; i++; continue
            }
            if (obs.board.contentEquals(prevBoard)) {      // game không nhận cú kéo → thử lại
                retries++
                if (retries > 2) return Out(2, null, "Game không nhận thao tác kéo")
                continue
            }
            val loc = Solver.locate(prevBoard, m.cells, obs.board)
            if (loc != null) {                              // mảnh rơi lệch chỗ → học độ lệch rồi tính lại từ bảng thật
                val sp = getSharedPreferences("cfg", 0)
                sp.edit().putFloat("offR", sp.getFloat("offR", 0f) + (loc[0] - m.r)).putFloat("offC", sp.getFloat("offC", 0f) + (loc[1] - m.c)).apply()
                return Out(1, obs, "Đã tự hiệu chỉnh độ lệch kéo")
            }
            return Out(2, null, "Kết quả không khớp, dừng để an toàn")
        }
        return Out(0, cur)
    }

    private fun waitTray(cfg: Map<String, Float>): Scan? {
        val end = SystemClock.elapsedRealtime() + 7000; var last: Scan? = null
        while (playing.get() && SystemClock.elapsedRealtime() < end) {
            val s = scanStable(cfg, 3)
            if (s != null) { last = s; if (s.pieces.count { it.isNotEmpty() } >= 3) return s }
            Thread.sleep(250)
        }
        return last?.takeIf { it.pieces.any { p -> p.isNotEmpty() } }
    }

    private fun playLoop(sc0: Scan, sol0: Solution, loop: Boolean) {
        val svc = GestureService.instance
        if (svc == null) { h.post { toast("Hãy bật dịch vụ Trợ năng “BB Solver – tự chơi”"); openA11y() }; return }
        var cfg = Cfg.load(this)
        var sc = sc0; var sol: Solution? = sol0; var turn = 0; var replans = 0; var msg = "Đã dừng"
        while (playing.get()) {
            cfg = Cfg.load(this)
            if (sc.geo["found"]!! < 0.5f) { msg = "Không thấy bảng game · tạm dừng"; break }
            var s = sol; sol = null
            if (s == null) s = solveVerified(sc, (cfg["think"]!! * 1000).toLong())
            if (s == null) { msg = "Hết nước đi (có thể đã thua)"; break }
            status("lượt ${turn + 1}")
            val out = runMoves(svc, sc, s, cfg)
            if (out.kind == 2) { msg = out.msg; break }
            if (out.kind == 1) { if (++replans > 6) { msg = "Phải lập kế hoạch lại quá nhiều lần"; break }; sc = out.scan!!; continue }
            replans = 0; turn++
            if (!s.complete) { msg = "Hết chỗ đặt — ván có thể đã kết thúc"; break }
            if (!loop) { msg = "Xong 1 lượt"; break }
            val maxT = cfg["maxTurns"]!!.toInt()
            if (maxT > 0 && turn >= maxT) { msg = "Đủ $maxT lượt"; break }
            val nxt = waitTray(cfg)
            if (nxt == null) { msg = "Không thấy mảnh mới — ván có thể đã kết thúc"; break }
            sc = nxt
        }
        val done = turn
        h.post { toast("$msg · đã chơi $done lượt") }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    override fun onDestroy() {
        getSharedPreferences("cfg", 0).edit().putBoolean("running", false).apply()
        playing.set(false); worker.shutdownNow(); synchronized(lock) { held?.close(); held = null }; frameThread.quitSafely()
        listOfNotNull(overlay, bar, calib, confirm).forEach { runCatching { wm.removeView(it) } }
        vd?.release(); reader?.close(); projection?.stop()
        super.onDestroy()
    }
}
