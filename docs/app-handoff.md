# Android App 开发交接

当前交付：2026-12-26 最新指南的软件实现、模拟验收及 Debug/Test 发布完成，实机联合验收待开展。

- [根 README](../README.md)：独立克隆、工具、配置、构建及发布步骤。
- [当前状态](project-status.md)：当前版本与边界。
- [操作说明](app-readme/README.md)：页面、按钮和渠道规则。
- [逐条验收](changes/2026-12-24-protocol-acceptance.md)：最新版需求测试对应。
- [最终交付记录](../history/2026-12-26-app-cloud-protocol-update.md)：APK 源码、摘要、测试与回退。

后续开发从 develop 创建日期与功能命名分支。main/develop 已同步本轮交付；软件集成不代表真实机器人验收完成。凭据与签名通过受控渠道交付，开发机使用忽略的 `.local-tools/config/` 和 `.local-tools/signing/`，不进入公共仓库。

App 负责交互、协议校验和状态展示；Cloud 负责账号、设备授权、地图存储、MQTT ACL 与渠道发布；Robot 负责实际运动、安全保护、规划、参数持久化和状态回报。现场测试须记录三端版本、操作、ACK/status/param_ack 与实际动作，失败时保留时间戳和去密日志。Wi-Fi/Robot OTA 未形成闭环，入口保持禁用。
