# 2026-12-26 App / Cloud 协议更新

- 参数保存按钮固定在页面底部，长表单编辑时无需滚到最后才能提交。
- 参数编辑控件提供可区分的无障碍标签；模拟设备标识改为 `crawler_sim_parameters`，兼容设备身份校验。
- Android 参数页通过真实本地 MQTT 完成读取、修改、丢失 ACK、超时禁用保存、原请求重试、切换节点清空旧表单测试。
- Android 页面巡检更新为当前日志入口、诊断弹窗和 debug 包名；隔离模拟器共 4 项测试通过，无跳过。
- 参数模型及本地 Mosquitto 测试 9 项通过，无跳过；测试不连接真实机器人。
- 正常配置 `testDebugUnitTest lintDebug assembleDebug` 通过（2m02s），87 项单测无失败。
  已确认构建端点恢复为生产 HTTPS API / MQTT 地址及 debug 更新渠道；未发布到下载渠道。
- 云端已启用 param/param_ack 方向与设备隔离 ACL；46 项模拟通信/拒绝检查和 26 项真实设备订阅检查通过。
- 当前修改尚未发布 APK。任务/车库/回充、地图/航向及完整手动控制生命周期仍需补充模拟验收。
- 回退 App 基线：`cde43eb`。模拟测试 APK 使用本地端点，禁止作为对外交付包。

## 任务状态与根任务控制模拟验收

- 新增 MissionWorkflowInstrumentedTest，独立于 Python 参数模拟器，使用本地 Broker 与 `crawler_sim_mission` Robot 对端。
- 2 项 Android 场景测试通过（无跳过）：八种流程步骤、错误码 8–11、未知字段兼容、底盘断连/故障高亮、主动回充与重规划完成提示。
- 实际点击暂停/继续/停止，核验 QoS 1、非 retain、version=1.0、24 字符毫秒 UTC 和 targetMissionId 始终为根任务。
- 成功 ACK 弹窗为“已受理”，不会修改任务终态；后续 status=canceled 才显示任务取消。
- 验收范围是 Debug 模拟器中的消息/展示/根任务控制；任务表单下发、缓存复用、Test 渠道严格门禁及机械动作仍未由本组测试证明。
- 本次只新增测试和文档，App 生产代码未改变；测试包编译/安装通过。运行方式已写入 tools/robot-sim/README.md。
