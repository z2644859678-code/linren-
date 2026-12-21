package com.lingren.app.engine

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent

/**
 * LingRen 唯一需要的无障碍服务。
 * 只做一件事：把系统连接保存成静态引用，供 GestureExecutor 派发手势。
 * 不承载 Smart-AutoClicker 的 LocalService / 通知 / 悬浮窗逻辑。
 */
class LingRenAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        if (instance === this) instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    companion object {
        @Volatile
        var instance: LingRenAccessibilityService? = null
            private set

        val isConnected: Boolean get() = instance != null
    }
}
