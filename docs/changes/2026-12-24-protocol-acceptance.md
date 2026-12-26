# 新协议逐条实现与验收台账

当前阶段：开发中。输入为 26.12.22_app_update_guide.md，以下各项必须分别有代码、自动化和模拟机器人测试证据；实机测试按用户确认留待后续现场联合验证；不以一个构建成功替代整体验收。

| 指南 | 验收项 | 当前状态 |
| --- | --- | --- |
| 1.1 / 6 P0 | start/taskKind=replan，无 startInGarage，空闲门禁，完成状态与缓存复用 | 报文/门禁单测通过；Android 表单实际下发 replan 无 startInGarage，succeeded 文案通过；随后 coverage 的地图/起点/目标顺序/globalPlan 与重规划一致，真实 Robot 缓存命中留待现场验证 |
| 1.2 | 六字段、未知字段兼容、错误码 8–11 | 单元测试及真实本地 MQTT 驱动的 Android 状态展示通过，兼容未知字段并展示错误码 8–11 |
| 1.3 | map uint32、唯一目标、完整位姿、白名单 | MissionTaskContract 单元测试通过；Android 使用经 HTTP 大小/摘要校验的合成地图完成任务表单下发 |
| 2.1 | coverage 从车库启动与流程显示 | Android 实际勾选车库启动后报文 startInGarage=true、useCurrentPose=false、无 start；出库/定位/清扫步骤经 MQTT 展示通过 |
| 2.2 | point_to_point 全字段及交互 | Android 实际填写六项目标位姿、目标朝向、通行区域和车库起点后报文验证通过；显式起点/非法值由契约单测覆盖 |
| 2.3 | return_to_charge，无站点；根任务与低电子任务区分 | Android 回充确认后仅发送 taskKind，无站点；MISSION_INVALID_REQUEST 显示车库配置提示；主动回充根任务与挂起根任务下的回充子任务场景已分别验证 |
| 2.4 | 八种流程步骤、底盘异常高亮、车库错误 | Debug Android 模拟器经真实 MQTT 验证八种步骤、主动回充根任务、断连/故障高亮和车库错误提示；现场行为后续验证 |
| 3.1 | App/Robot param/param_ack QoS1 非retain ACL及负向隔离 | 已部署，46 项云端隔离模拟发布订阅/负向检查、26 项真实设备订阅权限检查通过；临时模拟规则已移除 |
| 3.2 | 参数 get、runtime 回读、未知参数和状态 | 模型及真实 MQTT 测试通过；Android 参数页读取/切换节点通过；真实固件回读后续现场验证 |
| 3.3 | 八类严格类型、set、完整请求幂等重试、逐项/整单状态 | 单元/模型/MQTT 测试通过；Android 已验证即时参数 set、ACK 丢失后超时与原请求重试；重启/拒绝状态的 UI 场景仍待补齐 |
| 3.4 | 常用参数用户界面、生效/重启/拒绝提示、运维参数隔离 | 27 项受管参数表单已实现；Android 读取/编辑/重试/节点切换通过；更多类型及错误状态 UI 待补测 |
| 4.1 | 手动/空闲航向实时渲染 | 待回归 |
| 4.2 | 地图变化隐藏旧坐标、去重获取、大小摘要校验 | 待回归 |
| 5.1 | 所有 MQTT version=1.0 | 待回归 |
| 5.2 | rootMissionId 控制与 orchestration 终态 | Android 实际按钮 pause/resume/stop 下发根任务 ID 通过；成功 ACK 仅显示已受理，状态保持至 Robot status 更新；canceled 和 replan succeeded 文案通过 |
| 5.3 | manual ACK+状态、限速、松手/后台/退出零速与 auto | 待回归 |
| 5.4 | 无旧 map topic、HTTP 地图发现 | 待回归 |
| 5.5 | 24字符毫秒UTC时间戳 | 待回归 |
| 部署 | Cloud 备份、上线、新功能检查、授权与旧功能回归、失败回退重试 | 待执行 |
| 交付 | Debug/Test 固定签名及同渠道升级、四仓文档与版本一致 | 待执行 |

真实机器人规划缓存、停车、出入库、充电和参数持久化/重启效果必须用机器人侧证据验证；云端与 App 模拟测试只能覆盖对应的软件链路。

?????88 ? Debug ???13 ? Release ?????7 ? Android ?????8 ?????????Debug/Release Lint ??????????? history?
