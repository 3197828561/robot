# 2026-12 App 协议更新开发说明

## 需求与分支

- 原文：`docs/requirements/26.12.22_app_update_guide.md`，正文日期 2026-12-18，保留用户提供内容不改写。
- 分支：`feature/2026-12-24-app-cloud-protocol-update`。
- 起点：`develop@3fbc7ff`，与本轮同步后的 `main` 一致。
- 本轮仅完成分支整理和需求纳入，不实现 P0–P3 功能。

## 后续范围

| 优先级 | 功能与验收重点 | 当前状态 |
| --- | --- | --- |
| P0 | 独立 replan 迁移为 start + taskKind=replan；空闲门禁、规划缓存与终态展示 | 待开发 |
| P0 | 解析真实 rootTaskKind、fcuConnected、fcuFaultCode、workflowStep、interruptible、garageError 和错误码 8–11 | 待开发 |
| P0 | coverage 的范围、目标去重和严格字段白名单 | 现有校验需按新契约回归 |
| P1 | startInGarage、point_to_point、return_to_charge，车库流程及底盘异常展示 | 待开发 |
| P2 | param/param_ack 参数查询与修改、幂等请求、即时/重启生效状态 | 待开发；需确认 Broker ACL |
| P3 | pose 航向显示、地图切换自愈及五项旧基线自查 | 已有部分实现，需回归 |

## 实现边界

- MQTT payload version 保持 `1.0`。
- replan 不带 startInGarage，成功 ACK 仅表示受理；完成以任务状态为准。
- return_to_charge 不指定站点，recharge 若出现必须为空对象。
- 重试复用请求 ID 和完整原请求；状态展示区分根任务与内部子任务。
- 当前 MissionState 在有 rootMissionId 时推断根任务为 coverage，必须在新功能中改为读取真实类型。
- Robot 整机实现不在本仓库。指南引用的 app_replan_migration.md 等配套资料当前缺失，后续联调需取得对应版本及硬件证据。
- Cloud 部署位置为阿里云 `/opt/cloud-server`；本次不调整 Cloud 仓库、线上服务或 MQTT ACL。

## 验证计划

- 新模型、消息生成、重试和状态门禁补充单元测试。
- 执行 testDebugUnitTest、lintDebug、assembleDebug。
- 按原文第 6 节完成 P0/P1/P2 联调检查，保存 App、MQTT、Cloud、Robot 对应证据。
- 当前基线已通过本地三项检查，不代表新增功能或实机验收通过。

本轮已获授权开始 P0–P3 协同实现，当前进度以 [逐条验收台账](2026-12-24-protocol-acceptance.md) 为准；此前“暂不实现”为上一轮范围。
