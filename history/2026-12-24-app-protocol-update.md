# 2026-12-24 新需求开发分支

## 范围

- 从 develop@3fbc7ff 创建 feature/2026-12-24-app-protocol-update。
- 纳入用户提供的 26.12.22_app_update_guide.md 原文，更新 README、文档索引和项目状态。
- 新增 P0–P3 开发范围与验收说明；本轮未实现功能。

## 验证与交接

- 基线登录修正已通过单元测试、Lint 和 Debug 构建。
- 本分支仅文档变更，执行 git diff --check；不重复构建。
- main/develop 保留在 3fbc7ff；需求文档及本轮范围记录仅在新功能分支。
- 旧分支通过 archive/2026-12-24/ 标签追溯，本地和远程清理后不再继续使用旧名称。
- 未变更阿里云部署、Cloud/Integration 分支或私密材料；未发布 stable。

## 回退

- 本轮起点为 3fbc7ff；如撤销需求纳入，可回退本分支文档提交或从该基线另建分支，不改写共享主线。
