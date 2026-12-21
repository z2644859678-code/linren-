package com.lingren.app.engine.fusion

import com.lingren.app.engine.GestureExecutor

/**
 * Smart-AutoClicker-engine 执行层的接入点。
 *
 * linren 主工程不直接依赖 Smart 的 Gradle 模块（那是独立后端工程，权重低于 linren），
 * 因此这里只声明一个返回 [GestureExecutor] 的工厂；真正的实现由后续接入方提供，
 * 在内部用 Smart 的 AndroidActionExecutor / AndroidGestureBuilder 完成派发。
 *
 * 默认实现 [SmartGestureAdapter.Unavailable] 返回 null，表示尚未接入，
 * Smart 后端此时 isAvailable() == false，永远不会被选中。
 */
fun interface SmartGestureAdapter {
    fun createExecutor(): GestureExecutor?

    companion object {
        /** 尚未接入时的占位实现。 */
        val Unavailable: SmartGestureAdapter = SmartGestureAdapter { null }
    }
}
