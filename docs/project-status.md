# Android App 当前状态

更新日期：2026-12-28。

本次已修复平板“更多”中更新入口被挤占、部分页面标题不显示的问题。手机和平板页面各 3 项、手机任务 5 项（含失败项修正后定向重验）通过；参数测试及正常双渠道构建验证见 [本次验收记录](../history/2026-12-28-ui-acceptance.md)。本次 UI 修复已发布，双渠道下载、签名及覆盖升级核验通过。

- 最新需求：`requirements/26.12.22_app_update_guide.md`，本轮软件实现及模拟验收完成。
- 发布源码：`dca26af4349b797cc2697e4b1f2c8f4d4cbb6797`；main/develop 包含实现及交付文档。
- Debug `1.3.25-debug+dca26af4`（100025）、Test `1.3.24-test+dca26af4`（100024）已上线，下载、固定签名和覆盖升级验证通过。
- 验证：Debug/Release 各 88 项单测、手机 10 项及平板 10 项仪器测试（包含定向重验）、参数模拟器 9 项、双渠道 lint 和构建通过。
- Debug 放宽任务调试门禁，Test 执行严格门禁；两个渠道的遥控均需成功 ACK、manual 状态和正常安全状态。
- 任务终态以 status 为准；地图不匹配时隐藏旧位姿并重新获取、校验地图。参数区分已生效、重启后生效和拒绝。
- 当前现场设备 `crawler_00000001`；自动化只使用隔离模拟设备，不向实际机器人发送控制指令。
- 云端 `47.103.157.213:/opt/cloud-server`，通过 `aliyun-robot` SSH 命令行维护。
- Wi-Fi 配置与固件升级执行链路不属于本次需求，入口保持禁用。
- 实际移动、急停、车库、充电、规划缓存和参数持久化留待现场验收；本轮不发布 stable。
- `.idea/`、本机工具、凭证和 JKS 不提交，构建方法见根目录 README。

验收：[逐条台账](changes/2026-12-24-protocol-acceptance.md)。
交付：[当日记录](../history/2026-12-28-ui-acceptance.md)。
上次发布源码 `13e2ab0d`，回退 APK 必须增加 versionCode。

本地 Debug/Test 默认版本已按 app-versions.properties 对齐当前发布版本；CI 显式版本参数优先。仅版本配置修改，云端 APK 不重新发布。
