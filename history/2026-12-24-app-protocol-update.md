# 2026-12-24 新需求开发分支

## 范围

- 从 develop@3fbc7ff 创建 feature/2026-12-24-app-protocol-update。
- 纳入用户提供的 26.12.22_app_update_guide.md 原文，更新 README、文档索引和项目状态。
- 新增 P0–P3 开发范围与验收说明；本轮未实现功能。

## 验证与交接

- 基线登录修正已通过单元测试、Lint 和 Debug 构建。
- 初始提交仅纳入需求文档；后续本轮按负责人选择修正渠道并审查，不实现 P0–P3。
- main/develop 保留在 3fbc7ff；需求文档及本轮范围记录仅在新功能分支。
- 旧分支通过 archive/2026-12-24/ 标签追溯，本地和远程清理后不再继续使用旧名称。
- 未变更阿里云部署、Cloud/Integration 分支或私密材料；未发布 stable。

## 回退

- 本轮起点为 3fbc7ff；如撤销需求纳入，可回退本分支文档提交或从该基线另建分支，不改写共享主线。

## 本轮渠道修正与审查

- 回退点：4595018；渠道修正已完成测试，按后续四仓同步任务提交并纳入主线；发布结果另行核验。
- 固定 Debug=debug，Release 仅 test/stable；更新决策及下载拒绝跨渠道。
- 关于页手动检查可重新提示跳过版本，补充无更新/失败反馈。
- 新增三渠道交叉强制更新和不降级回归测试。
- 审查报告：docs/changes/2026-12-24-channel-and-system-review.md，包含按钮差距、服务链路、线上版本和分阶段验收方案。
- 线上只读检查：Cloud HEAD 9d592bb 干净，API/Postgres healthy，Nginx/EMQX running；debug=100018、test=100017、stable 无版本。
- 未修改 Cloud/Integration/私密材料、线上配置或数据库；未执行机器人动作。
- Cloud 本地测试未能启动：旧 .venv 引用了不存在的 Python，系统 Python 缺依赖；不是测试通过。
- Android 首次构建命令因 PowerShell 拆分未加引号的 -P 参数失败；修正引号后 testDebugUnitTest、lintDebug、assembleDebug、generateReleaseBuildConfig 全部通过（BUILD SUCCESSFUL，2m18s）。
- 生成配置核对：Debug=debug/旁路 true；Release=test/旁路 false。单元测试统计：{'tests': 71, 'failures': 0, 'errors': 0, 'skipped': 0}。
- git diff --check 通过；未进行真机安装升级或 Robot 实机验收。
