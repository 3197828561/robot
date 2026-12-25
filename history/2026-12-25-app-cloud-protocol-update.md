# 2026-12-25 新协议实现与验证（进行中）

- 开发分支：`feature/2026-12-24-app-cloud-protocol-update`；当前修改尚未交付到主线。
- 新增参数协议单元测试：覆盖八种类型、整数不可被小数/指数/布尔值替代、int64 边界、非有限浮点数拒绝、请求字段、回执完整身份匹配。
- 本次 `testDebugUnitTest` 报告：80 项，0 失败，0 错误；`assembleDebug` 已执行完成。首轮 lintDebug 亦通过，完整构建 BUILD SUCCESSFUL（2m46s）。
- 现有功能包含新版任务表单、参数页面及 MQTT 参数请求/回执接入，仍需模拟机器人端到端验证。
- 已补普通清扫提交时状态复核和未配置车库的回充错误提示，新增上下文隔离测试；第二轮 testDebugUnitTest（81 项、0 失败）、lintDebug、assembleDebug 全部通过，BUILD SUCCESSFUL（1m28s）。退出手动页面已接入 auto 请求；关闭页面时由 MQTT 管理器独立执行零速、auto、断开顺序，避免 ViewModel 销毁取消收尾。新增发送顺序及失败分支测试；最新 83 项测试、lintDebug、assembleDebug 均通过（1m15s）。完整生命周期仍需模拟器联调验证。
- 本轮以代码、自动化与模拟机器人验收为交付范围；现场动作、车库与充电测试由后续联合测试验证。
- 登录截图邮箱/密码填反已在工作区交接文档中勘误，不作为服务不可用证据。
- 尚未发布本轮 App，尚未完成全需求验收；回退基线为 `bf58d89`。

## 参数模拟测试
- 新增独立 Python 参数模拟器、27 项测试参数 schema、可选本地持久化与 MQTT 接入。
- 仅允许 sim_ 设备 ID；MQTT 自动化使用临时端口、回环地址与匿名隔离 Broker，不连接生产设备。
- 执行 `python -m unittest discover -s tools/robot-sim -p "test_parameter*.py" -v`：9 项通过，无跳过。
- 真实 Mosquitto 回环测试验证 QoS 1、非 retain、丢失 set ACK 后原请求重放、缓存回执一致性和设备身份拒绝。
- 模型测试验证八类型、27 项参数查询、范围/枚举拒绝、即时/重启生效、部分失败、持久化失败与恢复。
- 首次回环测试暴露订阅启动竞态；已增加隔离 _sim_ready 往返探测，确认订阅就绪后才发送在线心跳。
- 以上不替代 Android 参数页操作验收、生产 ACL 验收或 Robot 固件验证；这些仍在待办范围。
- 修复 Windows 下测试结束只终止 Python 父进程、残留 MQTT 子进程的问题；测试按进程树清理，并给订阅增加最长运行时间。复测 9 项通过，测试结束残留订阅进程为 0。
