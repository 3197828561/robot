# 2026-12-24 登录参数错误提示

## 范围与原因

- 模拟器请求正确的阿里云 API 地址，但登录返回 HTTP 422；用户确认账号密码填写错误。
- 登录错误映射增加 422 文案，避免误报服务器不可用；新增 422、401、403、500 文案回归用例。
- 更新项目状态中的诊断与部署位置说明。

## 验证

- HTTPS `/health` 返回 200；阿里云 API 和数据库容器 healthy。
- 非法邮箱诊断请求返回 422；合法邮箱配错误密码返回 401。
- `testDebugUnitTest lintDebug assembleDebug` 全部通过，BUILD SUCCESSFUL，耗时 7m 11s。

## 部署与交接

- 未修改服务器；部署 HEAD 为 `9d592bb9844b1d1b60fbc26e6437e253d126e9d2`。
- App 修正纳入本次主线同步；未安装 APK 或手动发布，远程自动发布结果以 Actions 为准。
- 用户使用正确账号密码重试；未记录密码或 Token。

## 回退

- App 修改前基线 `91c865f`。仅撤销本次 LoginViewModel、LoginErrorMessageTest 和相关文档修改即可。
