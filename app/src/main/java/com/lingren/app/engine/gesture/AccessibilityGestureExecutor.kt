package com.lingren.app.engine.gesture

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import com.lingren.app.engine.GestureExecutor
import com.lingren.app.engine.GestureResult
import com.lingren.app.engine.LingRenAccessibilityService
import com.lingren.app.engine.model.LingRenPoint
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * LingRen 自己的手势执行器，直接用系统 dispatchGesture。
 *
 * click / longPress / swipe 三个接口各自明确，不通过点击时长隐式区分语义。
 * 以后换成 Smart-AutoClicker 的手势层时，替换 fusion 包里的路由器实现即可，控制器与 UI 不动。
 */
class AccessibilityGestureExecutor(
    private val serviceProvider: () -> AccessibilityService? = { LingRenAccessibilityService.instance },
) : GestureExecutor {

    override fun isReady(): Boolean = serviceProvider() != null

    override suspend fun click(point: LingRenPoint): GestureResult {
        val service = serviceProvider() ?: return GestureResult.ServiceUnavailable
        if (!point.isValid()) return GestureResult.Failure("坐标无效: ${point.x}, ${point.y}")

        val path = Path().apply { moveTo(point.x.toFloat(), point.y.toFloat()) }
        return dispatch(service, path, CLICK_DURATION_MS)
    }

    override suspend fun longPress(point: LingRenPoint, durationMs: Long): GestureResult {
        val service = serviceProvider() ?: return GestureResult.ServiceUnavailable
        if (!point.isValid()) return GestureResult.Failure("坐标无效: ${point.x}, ${point.y}")

        val duration = durationMs.coerceIn(MIN_STROKE_DURATION_MS, MAX_STROKE_DURATION_MS)
        val path = Path().apply { moveTo(point.x.toFloat(), point.y.toFloat()) }
        return dispatch(service, path, duration)
    }

    override suspend fun swipe(
        start: LingRenPoint,
        end: LingRenPoint,
        durationMs: Long,
    ): GestureResult {
        val service = serviceProvider() ?: return GestureResult.ServiceUnavailable
        if (!start.isValid() || !end.isValid()) {
            return GestureResult.Failure("滑动坐标无效: $start -> $end")
        }

        val duration = durationMs.coerceIn(MIN_STROKE_DURATION_MS, MAX_STROKE_DURATION_MS)
        val path = Path().apply {
            moveTo(start.x.toFloat(), start.y.toFloat())
            lineTo(end.x.toFloat(), end.y.toFloat())
        }
        return dispatch(service, path, duration)
    }

    private suspend fun dispatch(
        service: AccessibilityService,
        path: Path,
        durationMs: Long,
    ): GestureResult {
        // 系统回调可能永远不回来（服务被强杀、系统忙），必须给一个上限，否则控制器会一直卡在 RUNNING。
        val timeoutMs = durationMs + CALLBACK_TIMEOUT_BUFFER_MS
        val result = withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine { cont ->
                val gesture = GestureDescription.Builder()
                    .addStroke(GestureDescription.StrokeDescription(path, 0L, durationMs))
                    .build()

                val callback = object : AccessibilityService.GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(GestureResult.Success)
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(GestureResult.Failure("手势被系统取消"))
                    }
                }

                val dispatched = try {
                    service.dispatchGesture(gesture, callback, null)
                } catch (t: Throwable) {
                    if (cont.isActive) cont.resume(GestureResult.Failure("手势派发异常: ${t.message}"))
                    false
                }

                if (!dispatched && cont.isActive) {
                    cont.resume(GestureResult.Failure("系统拒绝派发手势"))
                }
            }
        }
        return result ?: GestureResult.Failure("手势回调超时")
    }

    private companion object {
        const val MIN_STROKE_DURATION_MS = 1L
        const val MAX_STROKE_DURATION_MS = 59_999L
        const val CALLBACK_TIMEOUT_BUFFER_MS = 2_000L
        const val CLICK_DURATION_MS = 50L
    }
}
