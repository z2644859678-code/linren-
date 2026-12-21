package com.lingren.app.engine.fusion

import com.lingren.app.engine.GestureExecutor
import com.lingren.app.engine.vision.VisionExecutor

/**
 * Smart-AutoClicker-engine 后端。
 *
 * priority = 100，低于 LingRen 原生（0）：
 * - 原生能执行的脚本仍由原生执行；
 * - 原生不具备的能力（多点触控、随机偏移、条件触发）以后可以由它兜底；
 * - 默认 adapter 未接入（SmartGestureAdapter.Unavailable），[isAvailable] 为 false，不会被选中；
 * - 视觉能力通过 [SmartVisionAdapter] 提供，默认 Unavailable（vision() 返回 null）。
 */
class SmartAutoClickerBackend(
    private val adapter: SmartGestureAdapter = SmartGestureAdapter.Unavailable,
    private val visionAdapter: SmartVisionAdapter = SmartVisionAdapter.Unavailable,
) : EngineBackend {

    override val id: String = ID
    override val displayName: String = "Smart-AutoClicker 引擎"
    override val priority: Int = PRIORITY
    override val capabilities: Set<EngineCapability> = setOf(
        EngineCapability.CLICK,
        EngineCapability.LONG_PRESS,
        EngineCapability.SWIPE,
        EngineCapability.WAIT,
        EngineCapability.MULTI_TOUCH,
        EngineCapability.RANDOMIZATION,
        EngineCapability.IMAGE_DETECTION,
        EngineCapability.OCR,
        EngineCapability.SCREEN_CAPTURE,
        EngineCapability.CONDITION,
    )

    private val cached: GestureExecutor? by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { adapter.createExecutor() }

    override fun isAvailable(): Boolean = cached != null

    override fun executor(): GestureExecutor? = cached

    private val cachedVision: VisionExecutor? by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        visionAdapter.createVision()
    }

    override fun vision(): VisionExecutor? = cachedVision

    companion object {
        const val ID = "smart-autoclicker-engine"
        const val PRIORITY = 100
    }
}
