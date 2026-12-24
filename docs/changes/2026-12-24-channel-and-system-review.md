# Debug/Test 渠道修正与系统审查

核验日期：2026-12-24。范围为 App、Cloud 源码、Integration 合约、私密测试交接文档相关段落及线上只读状态；不代表逐个页面真机验收。本轮按负责人选择，不实现新版指南 P0–P3，不部署、不发布。

## 渠道与版本规则

| 用途 | 构建 | 包名 | 更新渠道 | 控制门禁 |
| --- | --- | --- | --- | --- |
| 机器人联调 | debug | com.robot.solar.debug | 固定 debug | 放宽任务按钮，保留在线、权限和遥控安全要求 |
| 验收测试 | release | com.robot.solar | test（默认） | 现有完整状态门禁 |
| 正式交付 | release | com.robot.solar | stable（显式指定） | 与 Test 同一套门禁 |

Test 是发布渠道，不是 Gradle 的独立 buildType。Debug/Test 可以同时安装；Test/Stable 使用同一包名，不能并存。切换 Test/Stable 需要明确安装对应渠道包，自动更新不跨渠道。

本轮修正：
- 原来 defaultConfig 的渠道默认 test，导致本地 Debug 也检查 test。现在 debug 固定 debug，release 仅允许 test/stable；CI 同时运行 Debug 单元测试并构建 Test 时，两个产物仍各自取正确渠道。
- 客户端比较版本前及下载前验证渠道；跨渠道响应即使标为强制更新也不接受。
- 关于页手动检查可再次提示之前选择“稍后”的版本；无更新或检查失败均提供反馈。自动检查保持静默失败，不妨碍设备操作。
- 更新仍须版本号更大，并校验大小、SHA-256、包名、版本号和签名。普通本机 debug key 与固定分发签名不一致时，不能覆盖安装；应给测试人员固定签名的分发包。

现有自动检查在登录后进入设备列表时执行，不是在每次切换页面时执行。本地编译和 GitHub 构建产物不会自动成为线上更新；必须成功上传相应渠道。

## 线上证据

通过 aliyun-robot 对 /opt/cloud-server 只读检查：HEAD=9d592bb，工作区干净。API/PostgreSQL healthy，Nginx/EMQX running，HTTPS /health 返回 ok。

| 渠道 | 数据库最新 READY | 源码提交 | 公共下载 |
| --- | --- | --- | --- |
| debug | 100018 / 1.3.18-debug+3ebc02cd | 3ebc02cd3fc62ad37740eb23d07777ca14e163fa | HEAD 200，7,914,611 字节 |
| test | 100017 / 1.3.17-test+3ebc02cd | 同上 | HEAD 200，6,280,470 字节 |
| stable | 无 | 无 | HEAD 404 |

以上为当前服务实际返回，不把 develop 推送当作发布成功。本轮没有下载重验线上 APK 内部 BuildConfig，也没有安装或升级真机；旧分发包的渠道说明与交接文档一致，APK 内容仍需发布验收核对。

## 系统链路和责任

1. App 通过 HTTPS 登录取得会话，查询用户绑定设备、权限、作业记录及 Map V2；Cloud 保存用户、绑定、地图和 App 发布记录。
2. App 通过 MQTT 发 cmd/remote，接收 heartbeat/status/cmd_ack/pose；Robot 执行并上报。Cloud API 健康或 ACK 成功均不能证明机器人完成动作。
3. 地图通过 HTTP 鉴权下载并校验、按设备缓存；pose 引用地图版本，App 检测差异并同步，渲染航向及轨迹。
4. GitHub 发布流程测试并签名 APK，上传指定渠道；Cloud 按 channel、READY、versionCode 降序选择，App 只查询自身渠道。
5. robot-integration 提供接口和联调交接、地图规划参考，当前不是完整 Robot 固件。import-message 为私密测试/凭据交接，保持本地，不推送。

## 页面、按钮与新版指南差距

| 功能/界面 | 当前证据与行为 | 差距或验收要求 |
| --- | --- | --- |
| 登录、设备列表 | HTTPS 会话、邮箱错误分类、设备身份与控制权限检查 | 真机验证失效会话、只读账号及切换账号；界面门禁不能替代服务端授权 |
| 开始覆盖 | 已有 coverage 参数校验和开始受理等待状态 | 按新指南回归 mapId、版本、唯一目标和严格字段白名单；补 startInGarage |
| 重新规划 | MainActivity 仍发 cmd=replan；Test 要求活动覆盖根任务 | **P0 不兼容**：改为 start/taskKind=replan，空闲门禁，规划不行车、缓存和终态展示 |
| 停止、暂停、恢复 | Test 根据任务/运行状态启用，Debug 放宽 | 新版 interruptible/workflowStep 尚未进入判定；需逐状态回执及终态验收 |
| 急停、解除急停 | 已有 safetyState 和解除等待反馈 | 必须验证硬件停车、断网和恢复；App 按钮不能充当硬件安全保证 |
| 根任务/内部任务 | rootTaskKind 由 rootMissionId 推断 coverage | **P0** 改为解析真实 rootTaskKind，区分主动回充与低电量子任务 |
| 主控/底盘/车库状态 | 已有 V6 温度、电流、电量、姿态等 | **P0/P1** 缺 fcuConnected、fcuFaultCode、workflowStep、interruptible、garageError 及错误码 8–11 展示 |
| 手动、自动、方向键、速度 | 在线+manual+normal+手动确认；长按约 500ms 后 20Hz，松开/离页发零速 | Debug 同样保留遥控门禁；实测失焦、掉线、超时停车及重连不自动运动 |
| 点到点、回充、出入库 | 尚未形成新版入口/请求/状态闭环 | **P1** point_to_point、return_to_charge、startInGarage；不得发送旧站点或中断位姿字段 |
| 参数页面 | 仅订阅 heartbeat/status/cmd_ack/pose | **P2** param/param_ack、查询/写入、幂等及即时/重启生效反馈；同步 Broker ACL |
| 地图缩放/居中/航向 | MapSyncManager 校验缓存，PvMapView 绘制航向 | **P3** 已有部分；补地图切换、坏缓存、断网、过期 pose 的联调证据 |
| 作业记录、本地日志 | 云端作业列表与本机日志分开 | 验证任务状态与记录一致、离线/空态；日志不等于硬件完成证据 |
| Wi-Fi、Robot 固件 | 入口禁用并说明未接入 | 保持禁用，待真实执行与回执闭环后开放；与 App 更新区分 |
| 关于、检查更新 | 本轮修正渠道和手动反馈 | 真机验证两个渠道分别升级、同版本、断网、取消、安装授权及签名不一致 |

最新指南优先于旧 V1–V6 被覆盖条目。Integration 的机器人检查表仍列独立 replan，须随 P0 同步。缺失的指南配套机器人文档和真实硬件证据不能由 App 源码推定。

## 发布与云服务待整改项

- `tools/publish-test-app.ps1` 默认旧分支 feature/app-update-channel，包含轮询/watch 及旧下载 Basic 认证；本轮未运行。后续改为显式分支/渠道、只触发一次并返回链接，发布完成后单独验包。
- publish-app.yml：develop 的代码推送自动发 test；手动可选 debug/test；v* 标签发 stable 并检查属于 main。当前 concurrency 仅按分支，同分支双渠道发布可能互相取消，后续按渠道隔离。
- 上传端校验令牌、ZIP 头、大小、摘要、渠道版本递增，但未解析 APK 包名/签名/内置渠道。应在发布验收核对实际 APK 与上传元数据，避免错误文件标成正确渠道。
- 源码 Nginx 单次请求上限 32MiB，API 上限 256MiB，需统一；当前两个 APK 小于 32MiB。
- HTTP 有用户/设备权限检查；App 当前使用构建期 MQTT 凭据，不能只依赖 App 的 canControl 防越权。需对 Broker 实际 ACL、用户撤权、设备隔离和 TLS 做专门验收；本轮未证明 MQTT 端到端用户授权隔离。
- 本地 Cloud `.venv` 引用已不存在的 C:/AAworkApp/anaconda3/python.exe，现有测试启动失败；当前系统 Python 也缺 FastAPI。应按依赖文件重建隔离环境后补跑，不能记为测试通过。

## 建议的开发/验收顺序

1. 本轮渠道修正通过检查后，分别发布固定签名的 Debug/Test；记录提交、渠道、versionCode、APK 摘要和签名摘要，两个包分别实机覆盖升级。
2. 下一轮 P0 先统一 App/Robot/Integration 契约，再补状态门禁和用户文案；按 P1、P2、P3 分批落地。
3. Test 验收同时覆盖在线/离线、只读/控制权限、自动/手动、空闲/运行/暂停、正常/故障/急停，每个按钮验证可点条件、发送内容、拒绝反馈与最终状态。
4. 普通页面用中文动作和状态，技术字段放诊断；禁用按钮说明原因，处理中避免重复提交，失败保留重试上下文；离线不把缓存数值展示成实时数值。
5. 只有接口测试、手机/平板实机、真实机器人停车/故障/恢复及更新验收齐备后，才从已验收 main 提交发 stable。Debug 只作联调工具，不作为验收门禁依据。

## 本轮验证

Android 单元测试、Lint、Debug APK 构建和 Test BuildConfig 核对结果见项目状态及当日 history。Cloud 无代码修改；线上仅做只读健康和发布元数据检查。本轮没有宣称所有页面、服务和硬件符合最新需求。
