# 2026-12-24 主线同步与分支归档

## 范围

- 仅整理 robot；Cloud、Integration 与私密材料仓库不纳入本次分支变更。
- 将 feature/app-update-channel 最新实现及登录提示修正快进同步到 develop，再将 develop 快进同步到 main。
- 旧功能分支保留为归档标签，再删除本地和远程分支；不改写提交历史。
- 从 develop 创建 feature/2026-12-24-app-protocol-update，新需求仅在新分支纳入，本轮不实现。

## 归档与回退

| 标签 | 保存内容 |
| --- | --- |
| archive/2026-12-24/pre-sync-main | 整理前 main：6f9b652 |
| archive/2026-12-24/pre-sync-develop | 整理前 develop：3dbd499 |
| archive/2026-12-24/feature-app-map-v2 | 旧地图分支：bfc8958 |
| archive/2026-12-24/feature-app-update-channel | 旧更新渠道分支含本轮已验证修正的最终基线 |

回看旧功能使用归档标签；恢复开发时从对应标签新建分支，不强制回退共享主线。

## 验证与交接

- 登录提示修正已通过 testDebugUnitTest、lintDebug、assembleDebug。
- 已核对旧 main、develop、地图分支均为最新更新渠道分支祖先，可无冲突快进。
- 主线归并由负责人明确要求，不视为三方实机验收完成。
- 推送 develop 可能触发既有 test 发布工作流；未创建 v* 标签，不触发 stable 标签发布。
- 阿里云部署未变更；新需求仍需后续实现和实机验证。
