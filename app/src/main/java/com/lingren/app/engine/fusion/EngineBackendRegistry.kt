package com.lingren.app.engine.fusion

import com.lingren.app.engine.model.LingRenAction
import com.lingren.app.engine.model.LingRenScript

/**
 * 后端注册表与选择规则。
 *
 * 选择顺序固定为 priority 升序（数值小者优先），因此 LingRen 原生（0）永远排在
 * Smart-AutoClicker-engine（100）之前；Smart 只在原生不具备能力时兜底。
 */
class EngineBackendRegistry(backends: List<EngineBackend>) {

    /** 全部后端，按权重从高到低。 */
    val all: List<EngineBackend> = backends.sortedBy { it.priority }

    /** 当前可用的后端，顺序不变。 */
    fun available(): List<EngineBackend> = all.filter { it.isAvailable() }

    fun find(id: String): EngineBackend? = all.firstOrNull { it.id == id }

    /** 单个动作选后端：第一个可用的、支持该动作的后端。 */
    fun backendFor(action: LingRenAction): EngineBackend? =
        available().firstOrNull { it.supports(action) }

    /** 按能力集合选后端：priority 最小的可用后端，且能力覆盖所需集合。 */
    fun select(required: Set<EngineCapability>): EngineBackend? =
        available().firstOrNull { it.capabilities.containsAll(required) }

    /** 整份脚本选后端：第一个可用的、能力覆盖全部动作的后端。 */
    fun backendFor(script: LingRenScript): EngineBackend? =
        select(script.requiredCapabilities())

    /** 缺失能力报告：用于给 UI 或日志一个明确的原因。 */
    fun missingCapabilities(script: LingRenScript): Set<EngineCapability> {
        val needed = script.requiredCapabilities()
        val union = available().flatMap { it.capabilities }.toSet()
        return needed - union
    }

    fun report(activeBackendId: String? = null): EngineFusionReport = EngineFusionReport(
        backends = all.map { backend ->
            BackendStatus(
                id = backend.id,
                displayName = backend.displayName,
                priority = backend.priority,
                available = backend.isAvailable(),
                capabilities = backend.capabilities,
            )
        },
        activeBackendId = activeBackendId,
    )
}

/** 某个后端在某一刻的状态快照。 */
data class BackendStatus(
    val id: String,
    val displayName: String,
    val priority: Int,
    val available: Boolean,
    val capabilities: Set<EngineCapability>,
)

/** 融合层整体诊断信息。只做展示与日志，不参与调度。 */
data class EngineFusionReport(
    val backends: List<BackendStatus>,
    val activeBackendId: String?,
)
