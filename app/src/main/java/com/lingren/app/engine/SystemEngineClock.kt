package com.lingren.app.engine

import android.os.SystemClock

/** 默认时钟：真机上走 SystemClock.elapsedRealtime()，单元测试里换成 FakeClock。 */
class SystemEngineClock : EngineClock {
    override fun elapsedRealtime(): Long = SystemClock.elapsedRealtime()
}
