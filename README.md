# 灵人 LingRen

第一版只做静态 UI、页面跳转和占位内容，不包含真实自动化、截图、OCR、无障碍点击、数据库或后台服务。

## 已实现

- 深色首页，参考“自动连点器”界面。
- 新建脚本、运行、编辑、批量管理等入口可跳转。
- 所有占位页显示对应标题、数字 `12345` 和返回按钮。
- 设置页包含“应用名称与图标”。
- 名称和图标方案可在页面内选择并保存到本地状态。

## 关于“真实更换桌面名称和图标”

当前版本的名称输入和图标选择是应用内设置演示，不会在运行时直接改写 Android 桌面图标。

后续若要让系统桌面图标真正变化，需要：

1. 在 `AndroidManifest.xml` 中配置多个 `activity-alias`。
2. 为每个图标方案准备对应的 adaptive icon 资源。
3. 使用 `PackageManager.setComponentEnabledSetting()` 切换启用的别名。
4. 名称通常通过对应 alias 的 `android:label` 切换。

这部分属于下一阶段，不影响当前“点进去、能返回、能看到设置页”的链路验证。

## GitHub Actions 构建

1. 将整个 `LingRen` 文件夹压缩为 ZIP。
2. 在 GitHub 新建仓库。
3. 上传 ZIP 或使用 Git/GitHub Desktop 推送。
4. 等待 `Build Debug APK` 工作流完成。
5. 在 Actions 页面下载 `LingRen-Debug-APK` Artifact。
6. 解压得到 `app-debug.apk`，传到手机安装。
