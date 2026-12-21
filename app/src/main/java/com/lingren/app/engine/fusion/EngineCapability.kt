package com.lingren.app.engine.fusion

import com.lingren.app.engine.model.LingRenAction
import com.lingren.app.engine.model.LingRenScript

/**
 * 执行后端能力标签。
 *
 * CLICK / LONG_PRESS / SWIPE / WAIT 是 LingRen 原生后端已具备的基础手势能力；
 * IMAGE_DETECTION / OCR / SCREEN_CAPTURE 由原生视觉后端（无障碍截图 + 模板匹配 + ML Kit）提供；
 * MULTI_TOUCH / RANDOMIZATION / CONDITION 目前只是 Smart-AutoClicker-engine 侧的路标，尚未打通。
 */
enum class EngineCapability(val label: String) {
    CLICK("点击"),
    LONG_PRESS("长按"),
    SWIPE("滑动"),
    WAIT("等待"),

    MULTI_TOUCH("多点触控"),
    RANDOMIZATION("随机偏移"),
    IMAGE_DETECTION("图像识别"),
    OCR("文字识别"),
    SCREEN_CAPTURE("屏幕捕获"),
    CONDITION("条件触发"),
}

/** 一个动作需要后端具备的能力。 */
fun LingRenAction.requiredCapability(): EngineCapability = when (this) {
    is LingRenAction.Click -> EngineCapability.CLICK
    is LingRenAction.LongPress -> EngineCapability.LONG_PRESS
    is LingRenAction.Swipe -> EngineCapability.SWIPE
    is LingRenAction.Wait -> EngineCapability.WAIT
    is LingRenAction.FindImage -> EngineCapability.IMAGE_DETECTION
    is LingRenAction.FindText -> EngineCapability.OCR
}

/** 一份脚本整体需要的能力集合。 */
fun LingRenScript.requiredCapabilities(): Set<EngineCapability> =
    actions.map { it.requiredCapability() }.toSet()
