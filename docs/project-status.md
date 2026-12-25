# Android App 当前状态

更新日期：2026-12-24（更新渠道修正与系统审查）

## 更新渠道与审查

- Debug 固定检查 debug；Release 默认 test，仅允许 test/stable；客户端拒绝跨渠道更新。
- 手动检查支持重新提示已跳过版本，并反馈无更新/失败；自动检查不妨碍设备操作。
- 新指南 P0–P3 本轮仍不实现，详细缺口、线上版本和验收方案见 [系统审查](changes/2026-12-24-channel-and-system-review.md)。
- 修正尚未发布，线上 Debug/Test 仍为 100018/100017（旧提交 3ebc02cd）；Stable 无版本。

## 登录提示修正

- 2026-12-24 模拟器登录返回 HTTP 422，用户已确认账号和密码填写错误；阿里云 HTTPS health 返回 200，服务无需变更。
- 本地增加 HTTP 422 登录参数提示，401/403 和服务异常仍保留各自文案，并补充回归测试。
- `testDebugUnitTest lintDebug assembleDebug` 已全部通过；本轮未安装 APK 或手动发布。
- 实际部署在阿里云 `47.103.157.213:/opt/cloud-server`，日常通过 `aliyun-robot`（robot 用户）访问；`aliyun-root` 为 root 入口。本地 cloud-server 是源码副本。

## IDE 配置管理

- `.idea/` 与 `*.iml` 属于本地 IDE 配置，不纳入版本控制；通过 Gradle 导入项目生成。
- 团队构建与检查规则通过仓库内 Gradle、Lint 和 CI 配置共享；工具环境要求遵循根目录 `README.md` 与 `AGENTS.md`。
- 如需共享格式或运行配置，应另行约定可移植的项目配置，避免提交本机路径、设备选择及个人偏好。
- IDE 文件保留在本地，团队构建不依赖其版本控制记录。

## 开发基线

- 当前新功能分支：`feature/2026-12-24-app-cloud-protocol-update`，源自 `develop@3fbc7ff`；`main` 与 `develop` 同步基线均为 `3fbc7ff`。
- 新需求为 `docs/requirements/26.12.22_app_update_guide.md`，本轮仅纳入原文及范围说明，未实现新功能。
- 长期分支：`develop` 与 `main`；本轮按负责人要求将既有最新实现同步至两条主线；
- 整理前 App 基线：`91c865f`；本轮包含已验证的登录 422 提示修正；
- 当前唯一有效联调设备：`crawler_00000001`；
- 无效旧设备 `rk3588` 已由 App 拒绝，并已从当前测试账号的云端绑定中移除；
- 上次记录的下载版本：test `1.3.17-test+3ebc02cd`、debug `1.3.18-debug+3ebc02cd`；推送 develop 后的自动发布结果以 Actions 为准；
- 本轮主线同步是仓库基线整理，不代表三方实机验收通过或 stable 发布；实机证据仍待补齐。

## 当前可用功能

- 登录、退出和 Token 会话；登录页支持显示/隐藏密码，并使用 Android Keystore 加密记住登录信息；
- 设备列表仅允许符合正式 MQTT 身份格式的设备进入主界面；
- MQTT 连接、心跳在线状态、状态、命令回执和地图位姿；
- Map V2 鉴权下载、checksum/大小/设备/版本校验、分设备缓存和离线缓存；
- 首页设备状态、覆盖任务开始、停止、暂停、恢复、重新规划、急停和解除急停；
- 地图页缩放、显示全部、居中机器人、航向和最近 10 秒轨迹；
- 手动模式、自动模式、长按方向控制、速度预设与松手零速；
- V6 GPS、温度、电流和姿态遥测；更多页用户文案显示「主控温度」，不再显示 RK3588；
- 从登录到每个按钮的前提、接口、取值、展示和操作后反应见 [app-readme/README.md](app-readme/README.md)；
- 本地结构化日志、作业记录、关于与版本页面；
- Wi-Fi 配置和固件升级入口保持禁用，等待 Robot 执行闭环；
- `debug`/`test`/`stable` App 更新渠道、固定签名、HTTPS 下载和安装前校验。

## 当前验证结果

最近一次本地代码验证：

```text
2026-12-24 testDebugUnitTest：通过
2026-12-24 lintDebug：通过
2026-12-24 assembleDebug：通过
2026-12-24 generateReleaseBuildConfig：通过；Debug=debug，Release=test
```

可安装调试包：`app/build/outputs/apk/debug/app-debug.apk`。Debug 包供机器人联调并放宽任务门禁；验收人员安装 `test` 渠道 Release 包。两个渠道都保留遥控安全门禁。

历史界面验证记录（本轮未重新验收）：

- 手机模拟器 `1080 × 2400`：已登录进入 `crawler_00000001`，总览、地图、控制、记录、更多均可打开；离线文案为中文；用户页面没有 MQTT、RK3588、runState；
- 平板模拟器 `2560 × 1600`：登录页显示邮箱、密码、记住登录信息，不显示自动登录；
- 当时机器人离线，没有实机动作证据；
- 平板仍只代表模拟器，不代表甲方平板真机。

## 正式发布前待完成

- 在手机真机完成登录、设备、地图、任务、手动控制、日志和更新流程；
- 完成 `crawler_00000001` 的 Robot/Cloud/App 三方实机联调；
- 保存地图上传与激活、任务 ACK/status、20 Hz 遥控、松手零速、ESTOP 和 V6 真实遥测证据；
- 甲方提供平板后补做平板真机布局、触摸、软键盘和长时间运行验收；
- 后续功能经 PR 集成；完成联调和发布验收后才能发布 `stable`。

## 交接入口

- 功能、页面和验收责任：[app-handoff.md](app-handoff.md)
- 需求文档：`docs/requirements/`
- App 构建与测试：仓库根目录 `README.md`
- Cloud 责任边界：提供本文记录的 HTTPS API、认证、Map V2 和 App 发布接口，并给出可用环境与回退点
- Robot 责任边界：实现本文记录的 MQTT/Map 合约并提交真实硬件动作、遥测和安全证据

## 回退

- 本轮正式化代码提交为 `a16e51d`，变更前回退点为 `5ee999f`；
- 已发布 App 回退时，使用旧代码重新构建，并设置更大的 `versionCode`；
- JKS 和真实凭据不进入 Git。

本轮已获授权开始 P0–P3 协同实现，当前进度以 [逐条验收台账](changes/2026-12-24-protocol-acceptance.md) 为准；此前“暂不实现”为上一轮范围。
