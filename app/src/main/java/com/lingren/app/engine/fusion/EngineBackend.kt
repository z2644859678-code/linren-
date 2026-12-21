package com.lingren.app.engine.fusion

import com.lingren.app.engine.GestureExecutor
import com.lingren.app.engine.model.LingRenAction
import com.lingren.app.engine.vision.VisionExecutor

/**
 * 一个可执行的引擎后端。
 *
 * 权重约定：[priority] 数值越小权重越高。LingRen 原生后端为 0，Smart-AutoClicker-engine 从 100 起，
 * 所以只要原生后端能执行，Smart 后端不会被选中；Smart 只做后备/扩展能力提供者。
 */
interface EngineBackend {

    val id: String
    val displayName: String
    val priority: Int
    val capabilities: Set<EngineCapability>

    /** 后端此刻是否可用（能拿到执行器）。与优先级无关。 */
    fun isAvailable(): Boolean

    /** 该后端的手势执行器；不可用或尚未接入时返回 null。实现应缓存实例。 */
    fun executor(): GestureExecutor?

    /** 该后端的视觉执行器（图像识别 / OCR）；不具备或尚未接入时返回 null。 */
    fun vision(): VisionExecutor? = null

    /** 该后端能否执行这个动作。 */
    fun supports(action: LingRenAction): Boolean =
        capabilities.contains(action.requiredCapability())
}
