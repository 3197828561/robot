# App 文档索引

当前文档核验日期：2026-12-24。既有实现归并至 `develop` 和 `main`，整理前实现
基线为 `91c865f`。`requirements/` 中的版本文档是需求演进原文，不因当前状态同步而改写。

本文档目录完整覆盖 App 需求、实现、HTTP/MQTT 合约、构建、发布和 App 侧验收，不依赖相邻仓库的说明文件。

## `requirements/`

新一轮需求是 [26.12.22_app_update_guide.md](requirements/26.12.22_app_update_guide.md)，正文更新日期为 2026-12-18；本轮只归档原文，未实现新增功能。
对应分支为 `feature/2026-12-24-app-cloud-protocol-update`，范围和验收入口见 [开发说明](changes/2026-12-24-app-protocol-update.md)。

保存 V1–V6 需求原文，不直接改写历史版本。冲突时按最新专项文档解释：

- V3：未被后续文档覆盖的基础 App 契约；
- V4.3：当前任务命令、根任务和内部子任务契约；
- V5：当前 Map V2 契约，覆盖旧 MQTT `map`/匿名 URL 方案；
- V6：当前设备遥测契约。

`map_planner` 和大型地图样例不属于 APK，也不属于本仓库复现范围。App 单元测试所需的最小地图样例完整保存在 `app/src/test/resources/maps/`。

## `changes/`

每次按新需求修改 App 时记录：输入文档、基线提交、实现范围、测试结果、未联调项和回退点。

## 当前状态

当前 App 状态、需求版本解释、外部系统输入和 App 验收边界均见 [project-status.md](project-status.md)。

## App 正式化

- [正式化产品需求](requirements/app-formalization-product-requirements.md)：页面、交互、安全、手机和平板验收口径；
- [App 正式交付清单](app-delivery-checklist.md)：App、Cloud、Robot、测试人员每次需要提供的交付物。
- [App 操作说明](app-readme/README.md)：从登录到每个按钮的前提、接口、字段值、展示和操作后反应。

既有实现遵循 V1–V6 当前有效定义；新功能以 2026-12 指南覆盖的专项契约为准，MQTT payload version 仍为 `1.0`。

## 渠道与全链路审查

见 [2026-12-24 渠道与系统审查](changes/2026-12-24-channel-and-system-review.md)：本轮修正 Debug/Test 更新隔离，新版指南 P0–P3 保持待开发。

本轮已获授权开始 P0–P3 协同实现，当前进度以 [逐条验收台账](changes/2026-12-24-protocol-acceptance.md) 为准；此前“暂不实现”为上一轮范围。
