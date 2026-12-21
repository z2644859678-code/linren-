package com.lingren.app.engine.vision

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityService.TakeScreenshotCallback
import android.accessibilityservice.AccessibilityService.ScreenshotResult
import android.graphics.Bitmap
import android.os.Build
import android.view.Display
import androidx.annotation.RequiresApi
import com.lingren.app.engine.EngineClock
import com.lingren.app.engine.LingRenAccessibilityService
import com.lingren.app.engine.SystemEngineClock
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * 用 AccessibilityService.takeScreenshot（API 30+）截屏。
 * 不引入 MediaProjection，不需要额外的录屏授权弹窗。
 *
 * 注意：截图结果拿到的是 HardwareBuffer，必须先 copy 成 ARGB_8888 软件位图再关闭 buffer，
 * 否则后续模板匹配 / OCR 读不到像素或泄漏原生内存。
 */
class AccessibilityScreenCaptureSource(
    private val serviceProvider: () -> AccessibilityService? = { LingRenAccessibilityService.instance },
    private val clock: EngineClock = SystemEngineClock(),
) : ScreenCaptureSource {

    override fun isAvailable(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && serviceProvider() != null

    override suspend fun capture(): ScreenFrame? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val service = serviceProvider() ?: return null
        return captureWith(service)
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private suspend fun captureWith(service: AccessibilityService): ScreenFrame? =
        withTimeoutOrNull(CAPTURE_TIMEOUT_MS) {
            suspendCancellableCoroutine<ScreenFrame?> { cont ->
                val callback = object : TakeScreenshotCallback {
                    override fun onSuccess(result: ScreenshotResult) {
                        var frame: ScreenFrame? = null
                        try {
                            val hardware = Bitmap.wrapHardwareBuffer(result.hardwareBuffer, result.colorSpace)
                            if (hardware != null) {
                                val software = hardware.copy(Bitmap.Config.ARGB_8888, false)
                                if (software != null) {
                                    frame = ScreenFrame(software, clock.elapsedRealtime())
                                }
                                hardware.recycle()
                            }
                        } catch (_: Throwable) {
                            frame = null
                        } finally {
                            result.hardwareBuffer.close()
                        }
                        if (cont.isActive) cont.resume(frame)
                    }

                    override fun onFailure(errorCode: Int) {
                        if (cont.isActive) cont.resume(null)
                    }
                }

                try {
                    service.takeScreenshot(Display.DEFAULT_DISPLAY, service.mainExecutor, callback)
                } catch (_: Throwable) {
                    if (cont.isActive) cont.resume(null)
                }
            }
        }

    private companion object {
        const val CAPTURE_TIMEOUT_MS = 2_000L
    }
}
