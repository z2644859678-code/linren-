package com.lingren.app.engine.fusion

import com.lingren.app.engine.model.LingRenAction
import com.lingren.app.engine.model.LingRenPoint
import com.lingren.app.engine.model.LingRenScript

/**
 * LinRen 模型到 Smart-AutoClicker 概念的中间表示（只读快照）。
 *
 * 注意：这里不 import Smart-AutoClicker-engine 的任何类型，也不假装与它的类同名。
 * 真正的转换由未来的 [SmartGestureAdapter] 实现完成：它拿着这份描述，
 * 映射到 Smart 侧的 DumbAction / DumbScenario（Click / LongPress / Swipe / Pause 四类）。
 * 这样 linren 主工程与 Smart 后端保持零编译依赖，权重也永远由 EngineBackendRegistry 决定。
 */
data class SmartActionDescriptor(
    /** 语义类型，对应 LingRen 的动作种类，不是 Smart 的类名。 */
    val kind: Kind,
    val points: List<LingRenPoint>,
    val durationMs: Long,
    val repeatCount: Int,
    val repeatInfinite: Boolean,
    val repeatIntervalMs: Long,
) {
    enum class Kind { CLICK, LONG_PRESS, SWIPE, WAIT, FIND_IMAGE, FIND_TEXT }
}

data class SmartScenarioDescriptor(
    val id: String,
    val name: String,
    val actions: List<SmartActionDescriptor>,
    val loopCount: Int,
    val loopInfinite: Boolean,
    val loopIntervalMs: Long,
    val maxDurationMs: Long,
)

/** 把一份 LingRen 脚本压成可交给 Smart 适配器的描述。 */
fun LingRenScript.toSmartDescriptor(): SmartScenarioDescriptor = SmartScenarioDescriptor(
    id = id,
    name = name,
    actions = actions.map { it.toSmartDescriptor() },
    loopCount = loop.count,
    loopInfinite = loop.infinite,
    loopIntervalMs = loop.intervalMs,
    maxDurationMs = loop.maxDurationMs,
)

fun LingRenAction.toSmartDescriptor(): SmartActionDescriptor = when (this) {
    is LingRenAction.Click -> SmartActionDescriptor(
        kind = SmartActionDescriptor.Kind.CLICK,
        points = listOf(point),
        durationMs = pressDurationMs,
        repeatCount = repeat.count,
        repeatInfinite = repeat.infinite,
        repeatIntervalMs = repeat.intervalMs,
    )
    is LingRenAction.LongPress -> SmartActionDescriptor(
        kind = SmartActionDescriptor.Kind.LONG_PRESS,
        points = listOf(point),
        durationMs = pressDurationMs,
        repeatCount = repeat.count,
        repeatInfinite = repeat.infinite,
        repeatIntervalMs = repeat.intervalMs,
    )
    is LingRenAction.Swipe -> SmartActionDescriptor(
        kind = SmartActionDescriptor.Kind.SWIPE,
        points = listOf(from, to),
        durationMs = durationMs,
        repeatCount = repeat.count,
        repeatInfinite = repeat.infinite,
        repeatIntervalMs = repeat.intervalMs,
    )
    is LingRenAction.FindImage -> SmartActionDescriptor(
        kind = SmartActionDescriptor.Kind.FIND_IMAGE,
        points = listOfNotNull(region?.center),
        durationMs = timeoutMs,
        repeatCount = repeat.count,
        repeatInfinite = repeat.infinite,
        repeatIntervalMs = repeat.intervalMs,
    )
    is LingRenAction.FindText -> SmartActionDescriptor(
        kind = SmartActionDescriptor.Kind.FIND_TEXT,
        points = listOfNotNull(region?.center),
        durationMs = timeoutMs,
        repeatCount = repeat.count,
        repeatInfinite = repeat.infinite,
        repeatIntervalMs = repeat.intervalMs,
    )
    is LingRenAction.Wait -> SmartActionDescriptor(
        kind = SmartActionDescriptor.Kind.WAIT,
        points = emptyList(),
        durationMs = durationMs,
        repeatCount = repeat.count,
        repeatInfinite = repeat.infinite,
        repeatIntervalMs = repeat.intervalMs,
    )
}
