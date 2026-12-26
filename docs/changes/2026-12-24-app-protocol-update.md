# 2026-12 App 协议更新开发说明

需求原文：`docs/requirements/26.12.22_app_update_guide.md`，正文日期 2026-12-18，原文保留不改写。

2026-12-26 已完成 P0–P3 软件实现及本轮模拟验收，Debug/Test 新包已上线，Cloud 配套和 MQTT ACL 已部署。
当前开发分支 `feature/2026-12-26-app-update`；main/develop 同步交付成果。

- MQTT version 保持 1.0；replan 使用 start/taskKind，不含 startInGarage。
- 任务 ACK 仅表示已受理，终态由 status 决定；根任务控制使用 rootMissionId。
- 回充不指定站点；参数重试复用原请求 ID 和完整请求。
- 地图失配时隐藏旧位姿，校验新地图；遥控保留 ACK、状态与安全门禁。
- 原文逐条证据见 [验收台账](2026-12-24-protocol-acceptance.md)，版本和测试结果见当日 history。
- 实际机器人动作、规划缓存与参数持久化效果按约定留待现场联合验收。
