package com.lingren.app.engine

import com.lingren.app.engine.fusion.BackendRouterExecutor
import com.lingren.app.engine.fusion.EngineBackendRegistry
import com.lingren.app.engine.fusion.EngineFusionReport
import com.lingren.app.engine.fusion.LinRenNativeBackend
import com.lingren.app.engine.fusion.SmartAutoClickerBackend
import com.lingren.app.engine.vision.VisionExecutor

/**
 * LingRen 引擎的唯一入口。UI 只从这里拿控制器，不碰底层实现。
 *
 * 融合结构：
 * UI → LingRenEngine.controller → ClickEngineControllerImpl
 *     → BackendRouterExecutor（统一 GestureExecutor 门面）
 *     → EngineBackendRegistry 按 priority 选后端：
 *          0  LinRen 原生 AccessibilityGestureExecutor（永远优先）
 *        100  SmartAutoClickerBackend（独立后端工程，权重低于 linren，尚未接入执行器）
 *
 * Smart 侧的接入方式是给它注册一个实现 [com.lingren.app.engine.fusion.SmartGestureAdapter] 的适配器，
 * 不需要改控制器、UI 或这里的注册规则。
 */
object LingRenEngine {

    val backendRegistry: EngineBackendRegistry by lazy {
        EngineBackendRegistry(
            listOf(
                LinRenNativeBackend(),
                SmartAutoClickerBackend(),
            ),
        )
    }

    private val executor: BackendRouterExecutor by lazy { BackendRouterExecutor(backendRegistry) }

    val controller: ClickEngineController by lazy { ClickEngineControllerImpl(executor) }

    /** 视觉能力入口（图像识别 / OCR）；控制器内部默认复用同一个路由器，UI 不直接调用。 */
    val vision: VisionExecutor get() = executor

    val scripts: ScriptRepository by lazy { InMemoryScriptRepository() }

    /** 当前后端与能力快照，给诊断页/日志用；不参与运行流程。 */
    fun fusionReport(): EngineFusionReport = executor.report()

    /** 最近一次运行选择后端的原因，UI 可显示在运行面板下方。 */
    fun lastSelectionReason(): String? = executor.selectionReason
}
