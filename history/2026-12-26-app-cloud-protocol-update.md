# 2026-12-26 App / Cloud 协议交付

- 按 `docs/requirements/26.12.22_app_update_guide.md` 完成重规划、车库启动、点到点、回充、状态展示、远程参数和地图位姿功能。
- 修复地图不匹配或离线时摘要仍显示旧坐标/航向的问题；消除 Debug 发布版本名重复后缀。
- 参数保存入口固定、请求重试保持幂等；命令 ACK 只表示已受理，任务终态由 status 决定。
- 验证通过：88 项 Debug 单测、13 项 Release 严格门禁测试、7 项 Android 仪器测试（114.803 秒）、8 项参数模拟器测试、Debug/Release Lint 和 Debug 构建。
- Android 验收使用隔离 MQTT/HTTP 模拟机器人，覆盖任务表单、流程/错误状态、根任务控制、地图航向与隐藏、参数三类结果、遥控 ACK+状态及退出停止。
- Cloud API/MQTT 48 项测试通过，线上健康和上传限制回归通过；API 容器 6 个源码文件与仓库一致。

## 已发布版本

| 渠道 | 版本 | versionCode | APK SHA-256 |
| --- | --- | --- | --- |
| debug | 1.3.23-debug+13e2ab0d | 100023 | `8a24fe9473b55bfb5dce78bdc89f33f1c8d9333aa770b5546693c49beb267269` |
| test | 1.3.22-test+13e2ab0d | 100022 | `8b7561ab67d8892db5f8d7356708006f4b800df493d0bd399f7f9393d9574430` |

- 两个包均来自源码 `13e2ab0dbb38b693ea4883698c38d69a9a0ff8e5`。
- Test Actions 51965408566、Debug Actions 51965448714 均成功。
- 真实账号访问各渠道 latest/content API，核验渠道、版本、提交、长度、SHA-256；公开下载正常。
- 固定签名与旧包一致；模拟器 Test 100021→100022、Debug 100018→100023 覆盖升级及启动成功。
- AppUpdatePolicy 验证拒绝跨渠道及同版/旧版更新；客户端按固定渠道请求并检查包名、版本号、签名。
- main/develop 同步交付内容，后续分支 `feature/2026-12-26-app-update` 从 develop 创建；旧功能分支已合并，历史保留在 Git 中。
- 云端使用 main，只经 SSH 同步 `/opt/cloud-server`；最终提交见跨仓 current-baseline。本轮无迁移或容器重建。
- 回退 App 源码基线 `bf58d89`，回退包须使用更高 versionCode。凭证和 JKS 不进入 Git。
- 真实机器人移动、急停、车库、充电、规划缓存和参数落盘效果，按约定留待现场联合测试；本轮不发布 stable。
