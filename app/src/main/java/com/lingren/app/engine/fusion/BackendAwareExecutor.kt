package com.lingren.app.engine.fusion

import com.lingren.app.engine.model.LingRenScript

/**
 * 路由执行器对控制器暴露的额外入口：每次 start 前按脚本内容挑选一次后端。
 *
 * 控制器只依赖 GestureExecutor，只有需要选后端时才用 `is` 判断本接口，
 * 没有实现它的普通执行器（例如单元测试里的 FakeGestureExecutor）不受影响。
 */
interface BackendAwareExecutor {
    /** 最近一次 [prepareFor] 的选择说明，给 UI/日志展示；未选择时为 null。 */
    val selectionReason: String?

    /** 为这份脚本选定后端；返回 false 表示没有任何可用后端能完整支持它。 */
    fun prepareFor(script: LingRenScript): Boolean
}
