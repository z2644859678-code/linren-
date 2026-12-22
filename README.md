# 灵人 LingRen

Android 自动化引擎，原生优先（`AccessibilityService.dispatchGesture` + 无障碍截图），Smart-AutoClicker-engine 作为低权重后备。

## 已实现

- 状态机控制器：开始 / 暂停 / 继续 / 停止 / 重置，`runToken` 隔离旧协程，失败即 ERROR，统计（elapsed / loop / action / failed）。
- 动作模型：`Click`、`LongPress`、`Swipe`、`Wait`、`FindImage`、`FindText`，全部为 LingRen 自有类型，不依赖 Smart-AutoClicker。
- 手势接口拆分：`click(point)`、`longPress(point, durationMs)`、`swipe(start, end, durationMs)`。
- 可测试化时钟：`EngineClock` 接口 + `SystemEngineClock` 默认实现，控制器通过构造注入。
- 融合层：`EngineBackendRegistry`（priority 0 原生 / 100 Smart）、`BackendRouterExecutor`、`SmartGestureAdapter`、`SmartVisionAdapter`、`SmartInterop` 只读快照。
- 视觉能力：`AccessibilityScreenCaptureSource`（API 30+ `takeScreenshot`）、`TemplateMatcher`（纯 Kotlin 模板匹配）、`MlKitOcrEngine`（中文 / 拉丁，模型随 APK 打包，离线）。
- 无障碍服务：只保存静态引用，不承载悬浮窗 / 通知 / 后台服务。

## 尚未完成

- 编译、单元测试（`FakeClock`、`FakeGestureExecutor`、暂停语义用例）、真机验证均未做。
- Smart-AutoClicker 执行器 / 视觉适配器均为 `Unavailable` 占位。
- 多点触控、随机偏移、条件触发仅作为能力路标，未实现。
- 编辑器 UI 暂未接入 `FindImage` / `FindText` 动作（引擎可执行，示例脚本里没有）。

## GitHub Actions 构建 Debug APK

1. 把本目录（`linren--main`）里的全部内容作为仓库根目录推送，确保 `.github/workflows/build-debug-apk.yml`、`gradlew`、`settings.gradle.kts` 在根下。
2. 推送到 `main` 分支或手动触发 `Build Debug APK`。
3. 工作流使用 JDK 17、Android SDK platform 36 / build-tools 36.0.0，执行 `./gradlew assembleDebug`。
4. 在 Actions 页面下载 `LingRen-Debug-2.2.2` Artifact，解压得 `app-debug.apk`。

## 闪退诊断

2.2.2 会在最早的 Application 生命周期阶段注册未捕获异常处理器。发生崩溃后，下一次启动会优先显示完整错误报告；可复制错误信息反馈，或清除记录后进入应用。日志优先保存到 `filesDir/crash.log`，不可写时尝试应用外部缓存目录。

首次构建高概率需要修的编译点见 `documentation/build-risks.md`。

## 真机验证

1. 安装 APK，进入系统「无障碍」开启 LingRen 服务（Android 11+ 才有截图权限位）。
2. 首页放行脚本后点开始，观察状态、统计和后端选择提示。
3. 依次验证暂停 / 继续 / 停止 / 重置，以及制造失败后进入 ERROR 且按钮恢复可点。

## 文档

- `documentation/engine-integration.md`：引擎集成与各轮改动说明。
- `documentation/smart-engine-fusion.md`：linren ↔ Smart-AutoClicker-engine 融合架构与权重规则。
- `documentation/build-risks.md`：未编译前的已知风险点清单。
