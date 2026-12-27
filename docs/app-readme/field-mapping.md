# 当前字段与接口映射

更新日期：2026-12-26。完整字段类型、取值及 27 项受管参数见 [最新指南](../requirements/26.12.22_app_update_guide.md)，不再复制旧协议枚举。未被覆盖的 HTTP Map V2 和遥测定义沿用 V5/V6 原文。

| 业务 | 接口/主题 | 核心约束 |
| --- | --- | --- |
| 登录与会话 | HTTP /api/auth/login、refresh、logout | email/password、访问与刷新令牌；401/403 与网络故障区分 |
| 设备 | GET /api/devices | product_type/device_id、role/permissions |
| 地图 | /api/devices/{productType}/{deviceId}/maps/current 及版本 metadata/content | mapId/mapVersion、checksum、字节数；校验成功才缓存 |
| 更新 | /api/app-releases/{channel}/latest 及 content | channel 固定 debug 或 test；更高 versionCode、包名/签名匹配 |
| 任务 | .../cmd → .../cmd_ack | version=1.0，cmdId 幂等，毫秒 UTC 时间戳，严格白名单参数 |
| 重规划 | cmd=start，params.taskKind=replan | coverage 不得含 startInGarage；不再发送顶层 cmd=replan |
| 覆盖/点到点/回充 | cmd=start，taskKind=coverage/point_to_point/return_to_charge | coverage/pointToPoint 严格校验；回充不传 station |
| 根任务控制 | pause/resume/stop | params.targetMissionId 指向 rootMissionId（按兼容逻辑处理旧任务字段） |
| 状态 | .../status | rootTaskKind、流程、车库错误、底盘状态；ACK 不是任务终态 |
| 位姿 | .../pose | mapId/mapVersion 匹配才展示坐标与 heading/headingCode |
| 遥控 | .../remote | linearSpeedCms、angularSpeedRadps；manual ACK+状态、安全和在线门禁 |
| 参数 | .../param → .../param_ack | reqId 幂等；get 的 readRuntimeValues=true；set 使用 updates；逐项展示生效/重启/拒绝 |

MQTT 主题前缀为 `device/{productType}/{deviceId}`。App 发布 cmd/remote/param，订阅 heartbeat/status/cmd_ack/pose/param_ack；Robot 方向相反。具体负载、参数范围和错误枚举以最新需求原文及代码测试为准。
