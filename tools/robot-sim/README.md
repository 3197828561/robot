# Robot MQTT 测试脚本

## 2026-12-22 参数协议模拟与回归

新增 `parameter_simulator.py` 与 `parameter-schema.json`，覆盖指南中的 27 个受管参数。
模拟值是测试初值，不代表真实机器人的配置。模拟器仅接受 `<productType>_sim_` 开头的设备 ID（例如 `crawler_sim_parameters`）。

```powershell
python -m unittest discover -s tools/robot-sim -p "test_parameter*.py" -v
```

8 项模型测试覆盖严格类型、范围、即时/重启生效、未知参数、错误状态和请求幂等；
1 项 MQTT 测试自动启动临时端口、仅监听本机的 Mosquitto Broker，验证 QoS 1、retain=false、
丢失 ACK 后完整请求重试和设备身份不匹配。测试结束会关闭自己启动的进程。
缺少 Mosquitto 时 MQTT 测试会明确 skip，不能记为全链路通过。
通过 `MOSQUITTO_DIR` 指定 Mosquitto 安装目录；默认使用 `C:/Program Files/Mosquitto`。

交互式参数模拟（先启动隔离 Broker，并在忽略目录中准备显式配置）：

```powershell
python tools/robot-sim/parameter_simulator.py --mqtt-config .local-tools/config/sim-mqtt.json --seconds 300 --drop-first-set-ack
```

配置格式为 `{"mqtt":{"host":"127.0.0.1","port":18884,"deviceId":"crawler_sim_parameters","productType":"crawler"}}`；
需要鉴权时添加 `username`、`password`，不要提交真实配置。该模拟器还使用隔离设备下的
`_sim_ready` 主题确认订阅就绪；不要为此扩大生产 Robot/App 账号权限。
不传 `--mqtt-config` 时，逐行读取标准输入 JSON 并输出 `param_ack` JSON。
可用 `--state` 指定本地模拟配置文件以验证持久化；它不操作 Robot 的 `active.yaml`。

当前模拟器仅覆盖参数协议；任务/车库工作流、Android 页面和云端 ACL 仍需分别验收。

### Android 任务状态与根任务控制检查

`MissionWorkflowInstrumentedTest` 在测试进程中创建 MQTT Robot 对端，设备为
`crawler_sim_mission`。它驱动 App 的实际状态解析、页面展示和根任务控制消息；
不模拟真实路径规划、机械出入库或充电，也不验证规划缓存命中。

在本机准备隔离 Mosquitto 配置并启动 Broker：

```text
listener 18884 127.0.0.1
allow_anonymous true
persistence false
```

在另一个终端启动合成地图 HTTP 服务（仅监听本机，最长运行 30 分钟）：

```powershell
python tools/robot-sim/http_map_fixture.py --seconds 1800
```

启动独立 Android 模拟器后，在 robot 根目录执行：

```powershell
./tools/run-gradle.ps1 connectedDebugAndroidTest '-Pandroid.testInstrumentationRunnerArguments.class=com.robot.solar.MissionWorkflowInstrumentedTest' '-Papi.base.url=http://10.0.2.2:18080/api/' '-Pmqtt.host=10.0.2.2' '-Pmqtt.port=18884' '-Pmqtt.username=sim_app' '-Pmqtt.password=simulation-only'
```

本测试不需要运行参数 Python 模拟器，HTTP 使用本地合成地图服务以隔离生产服务。
表单测试验证重规划与普通清扫的输入一致性，以及车库清扫、点到点和回充报文；
输入一致性仅证明符合复用条件，不代表已在真实 Robot 上执行规划缓存命中。
测试包使用本地端点，不能作为发布包；交付前必须使用正常配置重新构建。

本目录保留三个单一职责的测试入口。它们默认读取仓库内被忽略的
`.local-tools/config/robot-device-secrets.json`，并通过 `MOSQUITTO_DIR`、PATH
或 `-MosquittoDir` 定位 Mosquitto 客户端。

## 1. 主页：机器人在线

持续发布在线心跳，让App主页显示机器人在线：

```powershell
powershell -ExecutionPolicy Bypass -File tools\robot-sim\robot-online.ps1
```

脚本只发布 `heartbeat`，不回复命令。按 `Ctrl+C` 停止。

## 2. 仅监听App命令

以机器人身份监听并格式化显示App发布的 `cmd` 和 `remote`：

```powershell
powershell -ExecutionPolicy Bypass -File tools\robot-sim\robot-command-listener.ps1
```

该脚本严格只监听，不发布心跳、状态或ACK，适合检查App实际发送的命令和参数。

## 3. 手动控制页面

发布在线心跳和空闲状态，监听App命令，并对以下命令返回ACK与状态：

```text
manual auto estop clear_estop
```

启动：

```powershell
powershell -ExecutionPolicy Bypass -File tools\robot-sim\robot-manual-mode.ps1
```

测试流程：

1. App进入手动控制页并点击进入手动模式。
2. 脚本收到 `cmd=manual`，返回成功ACK和 `operationalMode=manual`。
3. 长按方向键，终端显示方向、线速度、角速度和保留的 `durationMs`。
4. 松开后应看到 `STOP` 零速消息。
5. 点击切回自动模式，脚本返回 `operationalMode=auto`。

脚本同时支持急停、解除急停，以及开始、停止、暂停、恢复、重新规划。开始后状态变为运行中，停止后任务结束。未识别命令仍返回 `SIM_MANUAL_MODE_ONLY`。

## 配置

默认设备配置文件格式如下，脚本不会打印密码：

```json
{
  "mqtt": {
    "host": "your-broker",
    "port": 1883,
    "username": "robot-account",
    "password": "robot-password",
    "productType": "crawler",
    "deviceId": "crawler_00000001"
  }
}
```

可用 `-DeviceConfig` 指向其他 JSON 文件。命令行的 `*Override` 参数优先级最高。

启动后显示的设备类型和设备ID必须与App当前选中的设备一致。

## 有限次数运行

用于快速检查或自动验证：

```powershell
# 只发一次心跳
powershell -ExecutionPolicy Bypass -File tools\robot-sim\robot-online.ps1 -Count 1

# 收到一条消息后退出
powershell -ExecutionPolicy Bypass -File tools\robot-sim\robot-command-listener.ps1 -MaxMessages 1

# 运行10秒后退出
powershell -ExecutionPolicy Bypass -File tools\robot-sim\robot-manual-mode.ps1 -RunSeconds 10
```
