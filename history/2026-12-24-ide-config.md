# 2026-12-24 IDE 配置管理

## 范围

- 将 `.gitignore` 中逐项忽略 `.idea` 文件的规则替换为 `/.idea/`。
- 将已跟踪的 `.idea` 文件从 Git 索引移除，保留本地文件及已有修改。
- 更新 `docs/project-status.md` 的团队配置管理规范。

## 验证

- 使用 `git check-ignore` 验证 IDE 配置被整体忽略。
- 使用 `git ls-files .idea` 确认索引不再跟踪 IDE 配置，并确认本地文件仍存在。
- 使用 `git diff --check` 检查修改格式。
- 仅修改忽略规则、索引与文档，无业务代码变更，不运行 Android 构建。

## 部署与交接

- 本次按用户要求提交并同步至 `origin/feature/app-update-channel`，具体提交及同步状态以 Git 记录为准；未执行应用发布，原有业务验证结果不因本次修改而更新。
- 团队通过 Gradle 导入项目，构建与检查规范继续由项目配置和 CI 共享。
- 本次不修改 `cloud-server`，不处理已有需求文档改动。

## 回退

- 修改前 HEAD：`bdb4431`。
- 如需撤销，恢复本次 `.gitignore` 与文档变更，并从上述基线恢复 `.idea` 的索引记录；保留本地 IDE 文件，避免覆盖个人配置。
