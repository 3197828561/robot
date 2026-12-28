# 26.12.22 最新需求逐条验收

2026-12-28：本轮软件实现、模拟验收、云端配套部署及 Debug/Test 发布完成。真实机器人现场验收按用户约定另行开展。

| 指南 | 实现与验收证据 | 结果 |
| --- | --- | --- |
| 1.1 / P0 重规划 | start + taskKind=replan，无 startInGarage；Android 表单实发，succeeded 显示完成；随后 coverage 地图/起点/目标顺序/globalPlan 一致 | 软件通过，真实缓存命中留待现场 |
| 1.2 状态 | 模型兼容六字段及未知字段；Android MQTT 展示 8–11 错误和底盘异常 | 通过 |
| 1.3 严格参数 | MissionTaskContract 单测验证 uint32、非空唯一目标、六字段位姿和合法键；实际表单报文验证 | 通过 |
| 2.1 车库启动 | Android 勾选 startInGarage=true、useCurrentPose=false、无 start；出库/定位/清扫步骤展示 | 通过 |
| 2.2 点到点 | 实际表单覆盖 goal 六字段、requireGoalHeading、allowedBlockIds、车库启动；非法值与显式起点单测 | 通过 |
| 2.3 回充 | 仅 taskKind，无站点；MISSION_INVALID_REQUEST 提示车库未配置；区分主动回充与根任务挂起的子任务 | 通过 |
| 2.4 流程与异常 | 八种步骤、garageError、底盘断连和故障高亮；暂停/继续/停止定位根任务 | 通过 |
| 3.1 ACL | 已部署 param/param_ack 双向规则；46 项隔离模拟正负检查及 26 项真实设备只订阅检查；临时模拟权限已清除 | 通过 |
| 3.2 参数查询 | get/readRuntimeValues=true；Android 读取配置、编辑、切换节点清旧值；模型覆盖不可用/未知值 | 通过 |
| 3.3 参数修改 | 严格类型、原 reqId/完整请求重试；Android 实际 MQTT 验证 APPLIED、PENDING_RESTART、REJECTED | 通过 |
| 3.4 参数 UI | 27 个受管参数，显示范围/生效策略/配置和运行值，保留拒绝提交值；保存按钮固定；不暴露运维端点 | 通过 |
| 4.1 航向 | Android manual 模式四种航向显示与画布定位 | 通过 |
| 4.2 地图切换 | Android 不匹配时两处画布及摘要隐藏，恢复匹配后显示；单测覆盖换版本、摘要/长度失败及恢复、有效缓存不重复下载；代码使用在途任务和 5 秒节流合并位姿刷新 | 通过 |
| 5.1 协议版本 | 命令、遥控、参数使用 version=1.0，模型/模拟器/实发报文验证 | 通过 |
| 5.2 根任务与终态 | Android 实际暂停/继续/停止使用 rootMissionId；ACK 只显示已受理；终态等待 status | 通过 |
| 5.3 遥控 | Android ACK 单独不能移动，manual 状态后启用；速度边界、松手/后台零速、离开页面 auto；Release 严格门禁策略测试 | 通过 |
| 5.4 地图入口 | 无旧 map Topic 订阅；进入页面经 HTTP 获取并校验地图，按设备与版本缓存 | 通过 |
| 5.5 时间戳 | 命令/参数格式测试及遥控实发验证 24 字符毫秒 UTC | 通过 |
| 云端 | API/MQTT 48 项测试，线上健康/上传限制回归，容器源码与仓库一致；回退记录保留 | 通过 |
| 发布 | Test 100024 / Debug 100025；真实 latest/content、摘要/包名/版本/签名与旧包覆盖升级；渠道隔离单测 | 通过 |

最新补充：平板更新入口与页面标题已修复；Debug/Release 各 88 项单测、手机与平板各 10 项仪器测试（包含定向重验）、9 项参数模拟器测试、双渠道 lint 和构建通过。双渠道覆盖升级与启动成功，详见 history/2026-12-28-ui-acceptance.md。

软件模拟只证明 App/Cloud 协议、逻辑与展示。实际运动、急停、车库、充电、规划缓存和固件持久化效果留待现场，不视为实机验收通过。
