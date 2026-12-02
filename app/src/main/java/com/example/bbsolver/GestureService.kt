package com.example.bbsolver

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.view.accessibility.AccessibilityEvent
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Dịch vụ Trợ năng: chỉ dùng để thực hiện thao tác kéo (không đọc nội dung màn hình). */
class GestureService : AccessibilityService() {
    companion object { @Volatile var instance: GestureService? = null }

    override fun onServiceConnected() { super.onServiceConnected(); instance = this }
    override fun onUnbind(intent: Intent?): Boolean { instance = null; return super.onUnbind(intent) }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    /** Kéo từ (x1,y1) đến (x2,y2) trong dur ms theo đường cong nhẹ. Chặn luồng gọi đến khi xong; true nếu hệ thống hoàn tất. */
    fun drag(x1: Float, y1: Float, x2: Float, y2: Float, dur: Long): Boolean {
        val path = Path().apply {
            moveTo(x1, y1)
            quadTo((x1 + x2) / 2f + (y1 - y2) * 0.06f, (y1 + y2) / 2f + (x2 - x1) * 0.06f, x2, y2)
        }
        val g = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, maxOf(1L, dur))).build()
        val latch = CountDownLatch(1); var ok = false
        val posted = dispatchGesture(g, object : AccessibilityService.GestureResultCallback() {
            override fun onCompleted(d: GestureDescription?) { ok = true; latch.countDown() }
            override fun onCancelled(d: GestureDescription?) { latch.countDown() }
        }, null)
        if (!posted) return false
        latch.await(dur + 2500, TimeUnit.MILLISECONDS)
        return ok
    }
}
