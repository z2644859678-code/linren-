package com.lingren.app.engine.fusion

import com.lingren.app.engine.vision.VisionExecutor

/**
 * Smart-AutoClicker-engine 视觉能力（图像识别 / OCR）的接入点。
 *
 * 与 [SmartGestureAdapter] 一样，linren 主工程不依赖 Smart 的 Gradle 模块；
 * 后续接入方在内部用 Smart 的 ImageDetector / ncnn 模型实现 [VisionExecutor] 后从这里返回。
 * 默认实现 [Unavailable] 返回 null，表示 Smart 侧视觉尚未接入，此时原生视觉后端仍然优先。
 */
fun interface SmartVisionAdapter {
    fun createVision(): VisionExecutor?

    companion object {
        /** 尚未接入时的占位实现。 */
        val Unavailable: SmartVisionAdapter = SmartVisionAdapter { null }
    }
}
