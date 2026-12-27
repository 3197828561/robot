# App 文档索引

更新日期：2026-12-26。最新版需求已完成软件实现、模拟验收和 Debug/Test 发布；实机验收尚待现场开展。

- [当前状态](project-status.md)：版本、部署及验收边界。
- [最新需求原文](requirements/26.12.22_app_update_guide.md)：当前协议依据，覆盖旧版冲突定义，payload version 仍为 1.0。
- [逐条验收](changes/2026-12-24-protocol-acceptance.md)：需求与实现、测试证据对应。
- [操作说明](app-readme/README.md)及[字段映射](app-readme/field-mapping.md)：当前按钮、参数和反馈。
- [开发交接](app-handoff.md)、[交付清单](app-delivery-checklist.md)：构建和交付边界。
- [最终交付记录](../history/2026-12-26-app-cloud-protocol-update.md)：测试、APK 摘要及回退。

main/develop 同步交付，工作分支为 `feature/2026-12-26-app-update`。需求目录保留 V1–V6 与产品需求原文作为来源；冲突处以最新指南为准。原文引用的 Robot 专项附件未随本仓库提供，不能视为本地已有文件。

中间过程和重复审查说明已清理，可从 Git 历史追溯。App 测试地图位于 `app/src/test/resources/maps/`；Robot 规划器参考源码由 robot-integration 保管，不属于 APK 构建。
