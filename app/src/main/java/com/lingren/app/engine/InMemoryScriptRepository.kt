package com.lingren.app.engine

import com.lingren.app.engine.model.LingRenAction
import com.lingren.app.engine.model.LingRenLoopConfig
import com.lingren.app.engine.model.LingRenPoint
import com.lingren.app.engine.model.LingRenRepeat
import com.lingren.app.engine.model.LingRenScript
import java.util.concurrent.ConcurrentHashMap

/**
 * 第一阶段的内存仓库：不落库，不改 LingRen 的数据层设计。
 * 默认装载三条示例脚本，供首页列表与最小运行闭环使用。
 * TODO: 后续在 LingRen 自己的数据层里实现 ScriptRepository，不要接入 Smart-AutoClicker 的 Room 表。
 */
class InMemoryScriptRepository(
    initial: List<LingRenScript> = sampleScripts(),
) : ScriptRepository {

    private val scripts = ConcurrentHashMap<String, LingRenScript>().apply {
        initial.forEach { put(it.id, it) }
    }

    override fun list(): List<LingRenScript> = scripts.values.sortedBy { it.name }

    override fun get(id: String): LingRenScript? = scripts[id]

    override fun save(script: LingRenScript) {
        scripts[script.id] = script
    }

    override fun delete(id: String) {
        scripts.remove(id)
    }

    companion object {
        /** 示例脚本：坐标是 px，按 1080x2400 屏幕写的占位点位，真机上按需替换。 */
        fun sampleScripts(): List<LingRenScript> = listOf(
            LingRenScript(
                id = "demo_game_click",
                name = "游戏连点脚本",
                actions = listOf(
                    LingRenAction.Click(
                        id = "demo_game_click_1",
                        point = LingRenPoint(540, 1200),
                        name = "点击屏幕中央",
                    ),
                    LingRenAction.Wait(
                        id = "demo_game_click_wait",
                        durationMs = 300L,
                        name = "等待 300ms",
                    ),
                    LingRenAction.Click(
                        id = "demo_game_click_2",
                        point = LingRenPoint(540, 1800),
                        name = "点击下方按钮",
                    ),
                ),
                loop = LingRenLoopConfig(count = 5),
            ),
            LingRenScript(
                id = "demo_sign_in_swipe",
                name = "签到滑动脚本",
                actions = listOf(
                    LingRenAction.Wait(
                        id = "demo_swipe_wait",
                        durationMs = 300L,
                        name = "等待 300ms",
                    ),
                    LingRenAction.Swipe(
                        id = "demo_swipe_up",
                        from = LingRenPoint(540, 1800),
                        to = LingRenPoint(540, 600),
                        durationMs = 400L,
                        name = "向上滑动",
                    ),
                ),
                loop = LingRenLoopConfig(count = 1),
            ),
            LingRenScript(
                id = "demo_repeat_click",
                name = "重复点击脚本",
                actions = listOf(
                    LingRenAction.Click(
                        id = "demo_repeat_click_1",
                        point = LingRenPoint(540, 1200),
                        name = "单点重复",
                        repeat = LingRenRepeat(count = 3, intervalMs = 150L),
                    ),
                ),
                loop = LingRenLoopConfig(count = 999, intervalMs = 1000L, maxDurationMs = 60_000L),
            ),
        )
    }
}
