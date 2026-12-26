package com.robot.solar.ui.main

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.activity.addCallback
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.robot.solar.BuildConfig
import com.robot.solar.databinding.ActivityMainBinding
import com.robot.solar.databinding.DialogCoverageTaskBinding
import com.robot.solar.entity.StructuredLogEntity
import com.robot.solar.map.MapPosition
import com.robot.solar.map.MapRepositoryState
import com.robot.solar.map.MapSyncSource
import com.robot.solar.map.PvMap
import com.robot.solar.map.PvMapParser
import com.robot.solar.network.mqtt.CmdAckMessage
import com.robot.solar.network.mqtt.CommandStatus
import com.robot.solar.network.mqtt.CommandUiState
import com.robot.solar.network.mqtt.CoverageStart
import com.robot.solar.network.mqtt.CoverageTaskSelection
import com.robot.solar.network.mqtt.PoseMessage
import com.robot.solar.network.mqtt.StatusMessage
import com.robot.solar.ui.common.ProtocolDisplayText
import com.robot.solar.ui.about.AboutActivity
import com.robot.solar.ui.device.DeviceListActivity
import com.robot.solar.ui.firmware.FirmwareActivity
import com.robot.solar.ui.job.JobListActivity
import com.robot.solar.ui.log.LogActivity
import com.robot.solar.ui.wifi.WifiActivity
import com.robot.solar.viewmodel.ControlAvailability
import com.robot.solar.viewmodel.MainViewModel
import com.robot.solar.viewmodel.ManualSpeedSettings
import com.robot.solar.viewmodel.MissionCommandErrorDisplay
import com.robot.solar.viewmodel.MissionWorkflowDisplay
import com.robot.solar.viewmodel.MissionStatusDisplay
import com.robot.solar.viewmodel.RemotePageLifecyclePolicy
import com.google.android.material.chip.Chip
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import org.json.JSONObject

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private val viewModel: MainViewModel by viewModels()
    private val clockHandler = Handler(Looper.getMainLooper())
    private val timeFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
    private var currentAvailability = ControlAvailability()
    private val mapParser = PvMapParser()
    private var currentMapState = MainDisplayedMapState()
    private var latestHttpMapV2State = MapRepositoryState()
    private var currentPose: PoseMessage? = null
    private val poseTrail = ArrayDeque<Pair<Long, MapPosition>>()
    private val pendingAckDialogs = ArrayDeque<CmdAckMessage>()
    private var ackDialogShowing = false
    private var currentPage = Page.HOME

    private val clockRunnable = object : Runnable {
        override fun run() {
            binding.tvToolbarTime.text = timeFormat.format(Date())
            clockHandler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applySystemBarInsets()

        binding.tvDeviceName.text = viewModel.deviceDisplayName ?: "--"
        binding.tvDeviceId.text = "设备编号：${viewModel.deviceId ?: "--"}"
        binding.tvProductType.text = "设备类型：${ProtocolDisplayText.productType(this, viewModel.productType)}"
        bindObservers()
        bindControls()
        onBackPressedDispatcher.addCallback(this) {
            returnToDeviceList()
        }
        binding.mapPreviewView.interactionEnabled = true
        binding.mapPreviewView.showLabels = true
        showPage(Page.HOME)
        bindCommandRows(emptyList())
    }

    override fun onStart() {
        super.onStart()
        viewModel.onScreenReady()
        clockHandler.post(clockRunnable)
    }

    override fun onPause() {
        if (RemotePageLifecyclePolicy.shouldStopOnPause(currentPage == Page.REMOTE)) {
            binding.directionPad.cancelInput(notifyRelease = false)
            viewModel.ordinaryRemoteStop()
        }
        super.onPause()
    }

    override fun onStop() {
        clockHandler.removeCallbacks(clockRunnable)
        super.onStop()
    }

    override fun onDestroy() {
        if (isFinishing) viewModel.shutdownMqtt()
        super.onDestroy()
    }

    private fun bindObservers() {
        viewModel.mqttConnected.observe(this) { connected ->
            binding.tvMqttStatus.text = "通信：${if (connected) "正常" else "断开"}"
            bindStatus(viewModel.status.value)
        }
        viewModel.deviceOnline.observe(this) { online ->
            binding.tvDeviceOnline.text = "在线状态：${when (online) {
                true -> "在线"
                false -> "离线"
                null -> "--"
            }}"
            bindStatus(viewModel.status.value)
        }
        viewModel.lastHeartbeatAt.observe(this) { time ->
            binding.tvLastHeartbeat.text = "最后在线时间：${time?.let { timeFormat.format(Date(it)) } ?: "--"}"
            bindStatus(viewModel.status.value)
        }
        viewModel.status.observe(this) { bindStatus(it) }
        viewModel.missionState.observe(this) { bindStatus(viewModel.status.value) }
        viewModel.batteryPercent.observe(this) { binding.batteryIndicator.setBatteryPercent(it) }
        viewModel.httpMapV2State.observe(this) {
            latestHttpMapV2State = it
            bindSelectedMap()
        }
        viewModel.pose.observe(this) { bindPose(it) }
        viewModel.manualSpeedSettings.observe(this) {
            binding.manualSpeedControl.setSettings(it)
            bindStatus(viewModel.status.value)
        }
        viewModel.commandState.observe(this) { bindCommandState(it) }
        viewModel.commandAckEvent.observe(this) { event ->
            event.consume()?.let(::enqueueCommandAckDialog)
        }
        viewModel.recentCommandLogs.observe(this) { bindCommandRows(it.orEmpty()) }
        viewModel.controlsEnabled.observe(this) { bindAvailability(it) }
        viewModel.awaitingStartStatus.observe(this) { bindStatus(viewModel.status.value) }
        viewModel.awaitingClearEstopStatus.observe(this) { bindStatus(viewModel.status.value) }
    }

    private fun applySystemBarInsets() {
        val initialLeft = binding.root.paddingLeft
        val initialTop = binding.root.paddingTop
        val initialRight = binding.root.paddingRight
        val initialBottom = binding.root.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.updatePadding(
                left = initialLeft + bars.left,
                top = initialTop + bars.top,
                right = initialRight + bars.right,
                bottom = initialBottom + bars.bottom
            )
            insets
        }
        ViewCompat.requestApplyInsets(binding.root)
    }

    private fun bindControls() {
        binding.manualSpeedControl.onSettingsChanged = viewModel::setManualSpeedSettings
        binding.btnParameters.setOnClickListener { startActivity(android.content.Intent(this, com.robot.solar.ui.parameters.ParameterActivity::class.java)) }
        binding.btnStart.setOnClickListener { showCoverageTaskDialog() }
        binding.btnStopRun.setOnClickListener { viewModel.sendMissionCommand("停止任务", "stop") }
        binding.btnPause.setOnClickListener { viewModel.sendMissionCommand("暂停任务", "pause") }
        binding.btnResume.setOnClickListener { viewModel.sendMissionCommand("恢复任务", "resume") }
        binding.btnPointToPoint.setOnClickListener {
            val map = currentMapState.pvMap
            if (map == null) Toast.makeText(this, "请先加载有效地图", Toast.LENGTH_SHORT).show()
            else PointTaskDialog.show(this, map.mapId, map.version, viewModel::startPointToPoint)
        }
        binding.btnReturnToCharge.setOnClickListener {
            MaterialAlertDialogBuilder(this).setTitle("返回车库充电")
                .setMessage("机器人将自动寻找充电站并返回车库，请确认路线安全。")
                .setNegativeButton("取消", null)
                .setPositiveButton("开始回充") { _, _ -> viewModel.returnToCharge() }.show()
        }
        binding.btnReplan.setOnClickListener { showCoverageTaskDialog(replan = true) }
        binding.btnEmergency.setOnClickListener { viewModel.sendCmd("紧急停止", "estop") }
        binding.btnClearEstop.setOnClickListener { confirmClearEstop() }
        binding.btnRemoteEmergency.setOnClickListener {
            binding.directionPad.cancelInput(notifyRelease = false)
            viewModel.stopRemote(sendZero = false)
            viewModel.sendCmd("紧急停止", "estop")
        }
        binding.btnRemoteStop.setOnClickListener {
            binding.directionPad.cancelInput()
            viewModel.ordinaryRemoteStop()
        }
        binding.btnEnterManualMode.setOnClickListener { viewModel.enterRemoteMode() }
        binding.btnReturnAutoMode.setOnClickListener { viewModel.exitRemoteMode() }
        binding.btnRetryCommand.setOnClickListener { viewModel.retryLastCommand() }
        binding.btnReloadMap.setOnClickListener { viewModel.onScreenReady() }
        binding.btnCenterRobot.setOnClickListener {
            if (!binding.mapPreviewView.centerRobot()) {
                binding.mapPreviewView.resetViewport()
                Toast.makeText(this, "暂无有效机器人位置，已显示全部地图", Toast.LENGTH_SHORT).show()
            }
        }
        binding.btnMapReset.setOnClickListener { binding.mapPageView.resetViewport() }
        binding.btnMapCenter.setOnClickListener { centerMapOnRobot() }
        binding.btnMapZoomIn.setOnClickListener { binding.mapPageView.zoomIn() }
        binding.btnMapZoomOut.setOnClickListener { binding.mapPageView.zoomOut() }
        binding.btnMapLocate.setOnClickListener { centerMapOnRobot() }
        binding.recordsPage.btnViewLogs.setOnClickListener {
            startActivity(Intent(this, LogActivity::class.java))
        }
        binding.recordsPage.btnFaultLogs.setOnClickListener {
            startActivity(
                Intent(this, LogActivity::class.java)
                    .putExtra(LogActivity.EXTRA_INITIAL_FILTER, LogActivity.FILTER_ERRORS)
            )
        }
        binding.recordsPage.btnJobs.setOnClickListener {
            startActivity(Intent(this, JobListActivity::class.java))
        }
        binding.btnWifi.setOnClickListener {
            startActivity(Intent(this, WifiActivity::class.java))
        }
        binding.btnFirmware.setOnClickListener {
            startActivity(Intent(this, FirmwareActivity::class.java))
        }
        binding.btnAbout.setOnClickListener {
            startActivity(Intent(this, AboutActivity::class.java))
        }
        binding.btnAccount.setOnClickListener { returnToDeviceList() }
        binding.btnStatusDiagnostics.setOnClickListener {
            MaterialAlertDialogBuilder(this)
                .setTitle("完整诊断信息")
                .setMessage(buildStatusDetails(viewModel.status.value))
                .setPositiveButton("关闭", null)
                .show()
        }

        binding.directionPad.listener = object : DirectionPadView.Listener {
            override fun onPress(direction: ManualDirection) {
                if (currentAvailability.canRemote) viewModel.startRemote(direction)
            }

            override fun onRelease() {
                viewModel.stopRemote(sendZero = true)
            }

            override fun onConflict() {
                viewModel.ordinaryRemoteStop()
                Toast.makeText(this@MainActivity, "请勿同时按多个方向按钮", Toast.LENGTH_SHORT).show()
            }
        }

        binding.btnDeviceList.setOnClickListener {
            returnToDeviceList()
        }
        binding.navHome.setOnClickListener { showPage(Page.HOME) }
        binding.navMap.setOnClickListener { showPage(Page.MAP) }
        binding.navRemote.setOnClickListener { showPage(Page.REMOTE) }
        binding.navRecords.setOnClickListener { showPage(Page.RECORDS) }
        binding.navStatus.setOnClickListener { showPage(Page.MORE) }

        binding.btnWifi.isEnabled = false
        binding.btnFirmware.isEnabled = false
        binding.tvMaintenanceHint.text = when {
            viewModel.canConfigureDevice || viewModel.canUpgradeDevice ->
                "Robot执行链路尚未接入，Wi-Fi配置和固件升级暂不可用。"
            else -> "当前账号没有设备维护权限。"
        }
    }

    private fun confirmClearEstop() {
        MaterialAlertDialogBuilder(this)
            .setTitle("确认解除急停")
            .setMessage("请先确认机器人周围安全、人员已远离运动区域。解除后机器人仍需等待后续控制指令。")
            .setNegativeButton("取消", null)
            .setPositiveButton("确认解除") { _, _ ->
                viewModel.sendCmd("解除急停", "clear_estop")
            }
            .show()
    }

    private fun returnToDeviceList() {
        if (currentPage == Page.REMOTE) {
            binding.directionPad.cancelInput(notifyRelease = false)
        }

        viewModel.shutdownMqtt()

        startActivity(
            Intent(this, DeviceListActivity::class.java).apply {
                flags =
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
        )

        finish()
    }

    private fun showCoverageTaskDialog(replan: Boolean = false) {
        val map = currentMapState.pvMap
        if (map == null) {
            Toast.makeText(this, "请先加载有效地图", Toast.LENGTH_SHORT).show()
            return
        }
        val dialogBinding = DialogCoverageTaskBinding.inflate(layoutInflater)
        dialogBinding.tvCoverageMap.text = "地图：${map.mapId}  版本：${map.version}"
        val targetBlocks = map.blocks
            .filter { it.cleanable && it.blockId > 0 }
            .sortedBy { it.blockId }
        var updatingTargetSelection = false
        targetBlocks.forEach { block ->
            dialogBinding.chipGroupTargetBlocks.addView(
                Chip(this).apply {
                    text = "区域 ${block.blockId}"
                    isCheckable = true
                    isChecked = true
                    tag = block.blockId
                    setOnCheckedChangeListener { _, _ ->
                        if (updatingTargetSelection) return@setOnCheckedChangeListener
                        val allChecked = (0 until dialogBinding.chipGroupTargetBlocks.childCount)
                            .map { dialogBinding.chipGroupTargetBlocks.getChildAt(it) as Chip }
                            .all(Chip::isChecked)
                        if (dialogBinding.cbSelectAllBlocks.isChecked != allChecked) {
                            updatingTargetSelection = true
                            dialogBinding.cbSelectAllBlocks.isChecked = allChecked
                            updatingTargetSelection = false
                        }
                    }
                }
            )
        }
        dialogBinding.cbSelectAllBlocks.setOnCheckedChangeListener { _, checked ->
            if (updatingTargetSelection) return@setOnCheckedChangeListener
            updatingTargetSelection = true
            (0 until dialogBinding.chipGroupTargetBlocks.childCount)
                .map { dialogBinding.chipGroupTargetBlocks.getChildAt(it) as Chip }
                .forEach { it.isChecked = checked }
            updatingTargetSelection = false
        }
        currentPose?.let { pose ->
            dialogBinding.etStartBlockId.setText(pose.blockId?.toString().orEmpty())
            dialogBinding.etStartCellRow.setText(pose.cellRow?.toString().orEmpty())
            dialogBinding.etStartCellCol.setText(pose.cellCol?.toString().orEmpty())
            dialogBinding.etStartInnerRow.setText(pose.innerRow?.toString().orEmpty())
            dialogBinding.etStartInnerCol.setText(pose.innerCol?.toString().orEmpty())
            dialogBinding.etStartHeading.setText(pose.headingCode?.toString().orEmpty())
        }
        dialogBinding.cbStartInGarage.visibility = if (replan) View.GONE else View.VISIBLE
        fun updateStartFields() {
            dialogBinding.groupCoverageStart.visibility =
                if (dialogBinding.cbUseCurrentPose.isChecked || dialogBinding.cbStartInGarage.isChecked) View.GONE else View.VISIBLE
        }
        dialogBinding.cbUseCurrentPose.setOnCheckedChangeListener { _, checked ->
            if (checked) dialogBinding.cbStartInGarage.isChecked = false
            updateStartFields()
        }
        dialogBinding.cbStartInGarage.setOnCheckedChangeListener { _, checked ->
            if (checked) dialogBinding.cbUseCurrentPose.isChecked = false
            updateStartFields()
        }
        updateStartFields()

        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(if (replan) "重新规划（不移动车辆）" else "配置覆盖任务")
            .setView(dialogBinding.root)
            .setNegativeButton("取消", null)
            .setPositiveButton(if (replan) "开始规划" else "开始任务", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener {
                val targets = (0 until dialogBinding.chipGroupTargetBlocks.childCount)
                    .map { dialogBinding.chipGroupTargetBlocks.getChildAt(it) as Chip }
                    .filter(Chip::isChecked)
                    .map { it.tag as Long }
                if (targets.isEmpty()) {
                    Toast.makeText(this, "至少选择一个目标区域", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }

                val useCurrentPose = dialogBinding.cbUseCurrentPose.isChecked
                val startInGarage = !replan && dialogBinding.cbStartInGarage.isChecked
                val start = if (useCurrentPose || startInGarage) {
                    null
                } else {
                    val blockId = dialogBinding.etStartBlockId.text?.toString()?.toLongOrNull()
                    val cellRow = dialogBinding.etStartCellRow.text?.toString()?.toIntOrNull()
                    val cellCol = dialogBinding.etStartCellCol.text?.toString()?.toIntOrNull()
                    val innerRow = dialogBinding.etStartInnerRow.text?.toString()?.toIntOrNull()
                    val innerCol = dialogBinding.etStartInnerCol.text?.toString()?.toIntOrNull()
                    val heading = dialogBinding.etStartHeading.text?.toString()?.toIntOrNull()
                    if (
                        blockId == null ||
                        cellRow == null ||
                        cellCol == null ||
                        innerRow == null ||
                        innerCol == null ||
                        heading == null
                    ) {
                        Toast.makeText(this, "请完整填写起点的六个字段", Toast.LENGTH_SHORT).show()
                        return@setOnClickListener
                    }
                    CoverageStart(
                        blockId = blockId,
                        cellRow = cellRow,
                        cellCol = cellCol,
                        innerRow = innerRow,
                        innerCol = innerCol,
                        heading = heading
                    )
                }
                viewModel.startCoverage(
                    CoverageTaskSelection(
                        useCurrentPose = useCurrentPose,
                        start = start,
                        targetBlockIds = targets,
                        globalPlan = dialogBinding.cbGlobalPlan.isChecked,
                        startInGarage = startInGarage
                    ),
                    replan = replan
                )
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun bindStatus(status: StatusMessage?) {
        val details = buildStatusDetails(status)
        val mission = viewModel.missionState.value
        val speed = viewModel.manualSpeedSettings.value ?: ManualSpeedSettings()
        val remoteDetails = listOf(
            "连接状态：通信${if (viewModel.mqttConnected.value == true) "正常" else "断开"} · " +
                "机器人${when (viewModel.deviceOnline.value) {
                true -> "在线"
                false -> "离线"
                null -> "--"
            }}",
            "控制条件：模式 ${ProtocolDisplayText.controlMode(
                this,
                status?.operationalMode ?: mission?.operationalMode
            )} · 安全 ${ProtocolDisplayText.safetyState(
                status?.safetyState ?: mission?.safetyState
            )}",
            "手动控制：${manualControlStateText()} · 速度 ${speed.linearSpeedCms.toInt()} cm/s / " +
                String.format(Locale.getDefault(), "%.1f rad/s", speed.angularSpeedRadps)
        ).joinToString("\n")
        binding.tvStatusDetails.text = details
        binding.tvRemoteStatus.text = remoteDetails
        binding.tvRemoteModeState.text =
            "运行模式：${ProtocolDisplayText.controlMode(
                this,
                status?.operationalMode ?: mission?.operationalMode
            )} · 安全状态：${ProtocolDisplayText.safetyState(
                status?.safetyState ?: mission?.safetyState
            )}"
        bindHomeStatusCard(status)
        bindStatusSummary(status)
    }

    private fun bindStatusSummary(status: StatusMessage?) {
        val deviceOnline = viewModel.deviceOnline.value == true
        val mqttConnected = viewModel.mqttConnected.value == true
        val telemetry = onlineTelemetry(status)
        binding.tvStatusConnectionSummary.text = listOf(
            "通信服务：${if (mqttConnected) "连接正常" else "连接中断"}",
            "机器人状态：${when (viewModel.deviceOnline.value) {
                true -> "在线"
                false -> "离线"
                null -> "等待状态"
            }}",
            when {
                mqttConnected && !deviceOnline -> "未收到机器人心跳，请检查机器人电源和网络"
                !mqttConnected -> "正在尝试重新连接通信服务"
                else -> "实时数据接收正常"
            }
        ).joinToString("\n")

        binding.tvStatusDeviceSummary.text = if (!deviceOnline) {
            "机器人离线，暂无实时电量、运行状态和设备遥测。"
        } else {
            listOf(
                "电量：${status?.batteryPercent?.let { "${it.toInt().coerceIn(0, 100)}%" } ?: "暂无数据"}",
                "工作状态：${ProtocolDisplayText.workStatus(this, status?.workStatus)}",
                "运行模式：${ProtocolDisplayText.controlMode(this, status?.controlMode)}",
                "设备状态：${ProtocolDisplayText.deviceStatus(this, status?.deviceStatus)}",
                "运动状态：${ProtocolDisplayText.movementStatus(this, status?.movementStatus)}",
                "GPS 定位：${gpsSummary(telemetry)}",
                "主控温度：${formatTelemetry(telemetry?.rk3588CpuTemperatureCelsius, 1, "°C")}",
                "整机电流：${formatTelemetry(telemetry?.totalCurrentAmpere, 2, "A")}",
                "板面倾角：${formatTelemetry(telemetry?.panelTiltDeg, 1, "°")}"
            ).joinToString("\n")
        }

        binding.tvStatusMissionSummary.text = if (!deviceOnline) {
            "机器人离线，暂无当前任务信息。"
        } else {
            listOf(
                "任务状态：${MissionStatusDisplay.text(
                    runState = status?.runState,
                    safetyState = status?.safetyState,
                    awaitingStart = viewModel.awaitingStartStatus.value == true,
                    awaitingClearEstop = viewModel.awaitingClearEstopStatus.value == true,
                    orchestrationState = status?.orchestrationState,
                    taskStackDepth = status?.taskStackDepth,
                    interruptionReason = status?.interruptionReason,
                    rootTaskKind = status?.rootTaskKind,
                    workflowStep = status?.workflowStep
                )}",
                "根任务：${MissionWorkflowDisplay.task(status?.rootTaskKind)}",
                "当前阶段：${MissionWorkflowDisplay.step(status?.workflowStep) ?: ProtocolDisplayText.missionPhase(status?.phase)}",
                "当前动作：${ProtocolDisplayText.activeAction(status?.activeAction)}",
                "任务进度：${if (status?.waypointIndex != null && status.waypointCount != null) {
                    "${status.waypointIndex} / ${status.waypointCount}"
                } else {
                    "暂无数据"
                }}",
                "任务编号：${status?.missionId?.let(::compactId) ?: "暂无任务"}"
            ).joinToString("\n")
        }

        binding.tvStatusSafetySummary.text = if (!deviceOnline) {
            "机器人离线，无法确认实时安全状态。恢复连接前请勿进行远程操作。"
        } else {
            val hasError = status?.missionErrorCode?.let { it != 0 } == true ||
                !status?.errorMessage.isNullOrBlank() || !status?.garageError.isNullOrBlank()
            buildList {
                add("安全状态：${ProtocolDisplayText.safetyState(status?.safetyState)}")
                add(MissionWorkflowDisplay.chassis(status?.fcuConnected, status?.fcuFaultCode))
                add(
                    if (hasError) {
                        "当前故障：${MissionWorkflowDisplay.error(status?.missionErrorCode, status?.garageError) ?: status?.errorMessage?.takeIf { it.isNotBlank() }
                            ?: "故障代码 ${status?.missionErrorCode}"}"
                    } else {
                        "当前故障：无"
                    }
                )
                if (hasError) {
                    add("可否重试：${if (status?.errorRetryable == true) "可以重试" else "请检查设备后处理"}")
                }
            }.joinToString("\n")
        }

        binding.tvStatusSafetySummary.setTextColor(getColor(
            if (deviceOnline && (status?.fcuConnected == false || (status?.fcuFaultCode ?: 0) != 0))
                android.R.color.holo_red_dark else com.robot.solar.R.color.control_nav_inactive
        ))

        val visiblePose = currentPose?.takeIf { pose ->
            deviceOnline && currentMapState.pvMap?.let { mapParser.resolvePose(it, pose) } != null
        }
        binding.tvStatusMapSummary.text = listOf(
            if (currentMapState.mapId != null) {
                "当前地图：编号 ${currentMapState.mapId} · 版本 ${currentMapState.mapVersion ?: "未知"}"
            } else {
                "当前地图：尚未同步"
            },
            if (visiblePose != null) {
                "机器人位置：区域 ${visiblePose.blockId ?: "未知"} · 单元 ${visiblePose.cellId ?: "未知"}"
            } else {
                "机器人位置：暂无实时定位"
            },
            "机器人朝向：${visiblePose?.let {
                ProtocolDisplayText.mapHeading(it.headingCode, it.heading)
            } ?: "暂无数据"}"
        ).joinToString("\n")

        binding.tvStatusHeartbeatSummary.text =
            "最后收到机器人心跳：${binding.tvLastHeartbeat.text.removePrefix("最后在线时间：")}"
    }

    private fun compactId(value: String): String =
        if (value.length <= 18) value else "${value.take(8)}…${value.takeLast(6)}"

    /**
     * 状态详情只展示真实数据源：
     * - 设备基础信息来自设备列表 HTTP API；
     * - 机器人、任务字段来自 MQTT status；
     * - 地图来自鉴权 HTTP Map V2，定位来自 MQTT pose；
     * - APP 信息来自 BuildConfig，心跳时间为 APP 实际接收时间。
     */
    private fun buildStatusDetails(status: StatusMessage?): String {
        val telemetry = onlineTelemetry(status)
        val gpsCoordinates = validGpsCoordinates(telemetry)
        return listOf(
        "【设备列表 API】",
        "设备名称 display_name：${viewModel.deviceDisplayName ?: "--"}",
        "设备编号 device_id：${viewModel.deviceId ?: "--"}",
        "设备类型 product_type：${viewModel.productType?.let {
            ProtocolDisplayText.productType(this, it)
        } ?: "--"}",
        "",
        "【APP 本地构建配置】",
        "APP版本：${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
        "任务接口能力：${BuildConfig.MISSION_COMMAND_API_CAPABILITY}",
        "",
        "【MQTT status】",
        "状态消息时间 timestamp：${status?.timestamp ?: "--"}",
        "工作状态 workStatus：${status?.let {
            ProtocolDisplayText.workStatus(this, it.workStatus)
        } ?: "--"}",
        "控制模式 controlMode：${status?.let {
            ProtocolDisplayText.controlMode(this, it.controlMode)
        } ?: "--"}",
        "电量 batteryPercent：${status?.batteryPercent?.let {
            "${it.toInt().coerceIn(0, 100)}%"
        } ?: "--"}",
        "线速度 linearSpeedCms：${status?.linearSpeedCms?.let {
            String.format(Locale.getDefault(), "%.1f cm/s", it)
        } ?: "--"}",
        "角速度 angularSpeedRadps：${status?.angularSpeedRadps?.let {
            String.format(Locale.getDefault(), "%.2f rad/s", it)
        } ?: "--"}",
        "设备状态 deviceStatus：${status?.let {
            ProtocolDisplayText.deviceStatus(this, it.deviceStatus)
        } ?: "--"}",
        "运动状态 movementStatus：${status?.let {
            ProtocolDisplayText.movementStatus(this, it.movementStatus)
        } ?: "--"}",
        "根任务编号 rootMissionId：${status?.rootMissionId ?: "--"}",
        "当前任务编号 missionId：${status?.missionId ?: "--"}",
        "当前任务类型 taskKind：${ProtocolDisplayText.taskKind(status?.taskKind)}",
        "整体任务状态 orchestrationState：${ProtocolDisplayText.orchestrationState(status?.orchestrationState)}",
        "任务栈深度 taskStackDepth：${status?.taskStackDepth ?: "--"}",
        "中断原因 interruptionReason：${ProtocolDisplayText.interruptionReason(status?.interruptionReason)}",
        "任务状态（安全状态优先，其次根任务状态）：${status?.let {
            MissionStatusDisplay.text(
                runState = it.runState,
                safetyState = it.safetyState,
                awaitingStart = viewModel.awaitingStartStatus.value == true,
                awaitingClearEstop = viewModel.awaitingClearEstopStatus.value == true,
                orchestrationState = it.orchestrationState,
                taskStackDepth = it.taskStackDepth,
                interruptionReason = it.interruptionReason,
                rootTaskKind = it.rootTaskKind,
                workflowStep = it.workflowStep
            )
        } ?: "--"}",
        "当前任务状态 runState：${status?.runState ?: "--"}",
        "运行模式 operationalMode：${status?.operationalMode ?: "--"}",
        "安全状态 safetyState：${status?.safetyState ?: "--"}",
        "任务阶段 phase：${status?.phase ?: "--"}",
        "当前动作 activeAction：${status?.activeAction?.takeIf { it.isNotBlank() } ?: "--"}",
        "航点索引 waypointIndex：${status?.waypointIndex ?: "--"}",
        "航点总数 waypointCount：${status?.waypointCount ?: "--"}",
        "根任务类型 rootTaskKind：${status?.rootTaskKind ?: "--"}",
        "底盘在线 fcuConnected：${status?.fcuConnected ?: "--"}",
        "底盘故障 fcuFaultCode：${status?.fcuFaultCode ?: "--"}",
        "流程 workflowStep：${status?.workflowStep ?: "--"}",
        "可内部打断 interruptible：${status?.interruptible ?: "--"}",
        "车库错误 garageError：${status?.garageError ?: "--"}",
        "错误码 errorCode：${status?.missionErrorCode ?: "--"}",
        "错误可重试 errorRetryable：${status?.errorRetryable ?: "--"}",
        "错误来源 errorSource：${status?.errorSource?.takeIf { it.isNotBlank() } ?: "--"}",
        "错误信息 errorMessage：${status?.errorMessage?.takeIf { it.isNotBlank() } ?: "--"}",
        "",
        "【MQTT status · V6 设备遥测】",
        "遥测状态：${if (viewModel.deviceOnline.value == true) "实时" else "离线/陈旧，已隐藏"}",
        "GPS状态 gpsStatus：${gpsStatusText(telemetry?.gpsStatus)}",
        "纬度 latitudeDeg：${gpsCoordinates?.first?.let { String.format(Locale.getDefault(), "%.6f", it) } ?: "--"}",
        "经度 longitudeDeg：${gpsCoordinates?.second?.let { String.format(Locale.getDefault(), "%.6f", it) } ?: "--"}",
        "机身内部温度 internalTemperatureCelsius：${formatTelemetry(telemetry?.internalTemperatureCelsius, 1, "°C")}",
        "H7 CPU温度 h7CpuTemperatureCelsius：${formatTelemetry(telemetry?.h7CpuTemperatureCelsius, 1, "°C")}",
        "RK3588 CPU温度 rk3588CpuTemperatureCelsius：${formatTelemetry(telemetry?.rk3588CpuTemperatureCelsius, 1, "°C")}",
        "整机总电流 totalCurrentAmpere：${formatTelemetry(telemetry?.totalCurrentAmpere, 2, "A")}",
        "横滚角 rollDeg：${formatTelemetry(telemetry?.rollDeg, 1, "°")}",
        "俯仰角 pitchDeg：${formatTelemetry(telemetry?.pitchDeg, 1, "°")}",
        "航向角 yawDeg：${formatTelemetry(telemetry?.yawDeg, 1, "°")}",
        "板面倾角估算 panelTiltDeg：${formatTelemetry(telemetry?.panelTiltDeg, 1, "°")}",
        "",
        "【HTTP Map V2 / MQTT pose】",
        "地图编号 mapId：${currentMapState.mapId ?: "--"}",
        "地图版本 mapVersion：${currentMapState.mapVersion ?: "--"}",
        "当前区域 blockId：${currentPose?.blockId ?: "--"}",
        "当前单元 cellId：${currentPose?.cellId ?: "--"}",
        "机器人朝向 heading：${
            currentPose?.let {
                ProtocolDisplayText.mapHeading(it.headingCode, it.heading)
            } ?: "--"
        }",
        "",
        "【MQTT heartbeat】",
        "APP最近收到心跳：${binding.tvLastHeartbeat.text.removePrefix("最后在线时间：")}"
        ).joinToString("\n")
    }

    private fun onlineTelemetry(status: StatusMessage?): StatusMessage? =
        status?.takeIf { viewModel.deviceOnline.value == true }

    private fun validGpsCoordinates(status: StatusMessage?): Pair<Double, Double>? {
        if (status?.gpsStatus !in 1..3) return null
        val latitude = status?.latitudeDeg?.takeIf { it in -90.0..90.0 } ?: return null
        val longitude = status.longitudeDeg?.takeIf { it in -180.0..180.0 } ?: return null
        return latitude to longitude
    }

    private fun gpsSummary(status: StatusMessage?): String {
        val coordinates = validGpsCoordinates(status)
        return if (coordinates != null) {
            "${gpsStatusText(status?.gpsStatus)} · " +
                String.format(Locale.getDefault(), "%.6f, %.6f", coordinates.first, coordinates.second)
        } else if (status?.gpsStatus in 1..3) {
            "定位数据不可用"
        } else {
            gpsStatusText(status?.gpsStatus)
        }
    }

    private fun gpsStatusText(value: Int?): String = when (value) {
        null -> "暂无定位数据"
        0 -> "无定位"
        1 -> "2D定位"
        2 -> "3D定位"
        3 -> "RTK固定解"
        else -> "未知定位状态"
    }

    private fun formatTelemetry(value: Double?, decimals: Int, unit: String): String =
        value?.takeIf { it.isFinite() }?.let {
            String.format(Locale.getDefault(), "%.${decimals}f %s", it, unit)
        } ?: "暂无数据"

    private fun bindSelectedMap() {
        bindMap(MainMapDisplayPolicy.select(latestHttpMapV2State))
    }

    private fun bindMap(mapState: MainDisplayedMapState) {
        currentMapState = mapState
        val stateText = mapState.message
        binding.tvMapState.text = stateText
        binding.tvMapPageState.text = stateText
        val meta = if (mapState.mapId == null) {
            "--"
        } else {
            "地图：${mapState.mapName ?: "--"}  编号：${mapState.mapId}  版本：${mapState.mapVersion ?: "--"}"
        }
        binding.tvMapMeta.text = meta
        val readyMap = mapState.pvMap
        binding.tvMapPageMeta.text = readyMap?.let {
            "■ 光伏板区域（${it.cells.size}）"
        } ?: "■ 光伏板区域"
        binding.tvMapBridgeLegend.text = readyMap?.let {
            "■ 板间桥接区域（${it.bridges.size}）"
        } ?: "■ 板间桥接区域"
        binding.mapPreviewView.setMap(readyMap)
        binding.mapPageView.setMap(readyMap)
        binding.tvMapState.visibility = if (readyMap == null) View.VISIBLE else View.GONE
        binding.tvMapPageState.visibility = if (readyMap == null) View.VISIBLE else View.GONE
        poseTrail.clear()
        bindPose(currentPose)
    }

    private fun bindPose(pose: PoseMessage?) {
        currentPose = pose
        val map = currentMapState.pvMap ?: run {
            binding.mapPreviewView.setRobot(null, emptyList())
            binding.mapPageView.setRobot(null, emptyList())
            return
        }
        val mapIdentityMismatch = pose?.mapId != null && pose.mapVersion != null &&
            (pose.mapId != map.mapId || pose.mapVersion != map.version)
        if (mapIdentityMismatch) {
            poseTrail.clear()
            binding.mapPreviewView.setRobot(null, emptyList())
            binding.mapPageView.setRobot(null, emptyList())
            binding.tvMapState.text = "地图版本已变化，正在同步"
            binding.tvMapPageState.text = "地图版本已变化，正在同步"
            binding.tvMapState.visibility = View.VISIBLE
            binding.tvMapPageState.visibility = View.VISIBLE
            bindStatus(viewModel.status.value)
            return
        }
        binding.tvMapState.text = currentMapState.message
        binding.tvMapPageState.text = currentMapState.message
        binding.tvMapState.visibility = View.GONE
        binding.tvMapPageState.visibility = View.GONE
        val position = pose?.let { mapParser.resolvePose(map, it) }
        val now = System.currentTimeMillis()
        if (position != null) poseTrail.addLast(now to position)
        while (poseTrail.firstOrNull()?.first?.let { now - it > 10_000 } == true) poseTrail.removeFirst()
        val history = poseTrail.map { it.second }
        binding.mapPreviewView.setRobot(position, history)
        binding.mapPageView.setRobot(position, history)
        bindStatus(viewModel.status.value)
    }

    private fun centerMapOnRobot() {
        if (!binding.mapPageView.centerRobot()) {
            Toast.makeText(this, "暂无有效机器人位置", Toast.LENGTH_SHORT).show()
        }
    }

    private fun bindCommandState(state: CommandUiState) {
        val commandName = ProtocolDisplayText.commandName(this, state.cmd)
        val statusText = ProtocolDisplayText.commandStatus(this, state.status)
        binding.tvCommandState.text = "最近操作：$commandName · $statusText"
        if (
            state.status in setOf(CommandStatus.TIMEOUT, CommandStatus.CONNECTION_LOST) ||
            (state.status == CommandStatus.FAILED && !state.message.isNullOrBlank())
        ) {
            val feedback = ProtocolDisplayText.commandFeedback(this, state.cmd, state.status)
            val detail = MissionCommandErrorDisplay.text(state.errorCode,
                state.paramsSummary == "taskKind=return_to_charge") ?: state.message
            Toast.makeText(
                this,
                if (detail.isNullOrBlank()) feedback else "$feedback（$detail）",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun enqueueCommandAckDialog(ack: CmdAckMessage) {
        pendingAckDialogs.addLast(ack)
        showNextCommandAckDialog()
    }

    private fun showNextCommandAckDialog() {
        if (ackDialogShowing) return
        val ack = pendingAckDialogs.removeFirstOrNull() ?: return
        ackDialogShowing = true
        val success = ack.ackStatus == "success"
        val commandName = ProtocolDisplayText.commandName(this, ack.cmd)
        val detail = viewModel.commandErrorText(ack)
            ?: ack.message?.takeIf { it.isNotBlank() }
            ?: if (success) "机器人已成功受理" else "机器人拒绝了该命令"
        MaterialAlertDialogBuilder(this)
            .setTitle(if (success) "$commandName：已受理" else "$commandName：失败")
            .setMessage(
                buildString {
                    append(detail)
                    if (!ack.cmdId.isNullOrBlank()) append("\n\n命令 ID：${ack.cmdId}")
                }
            )
            .setPositiveButton("知道了", null)
            .create()
            .apply {
                setOnDismissListener {
                    ackDialogShowing = false
                    showNextCommandAckDialog()
                }
                show()
            }
    }

    private fun bindHomeStatusCard(status: StatusMessage?) {
        val deviceOnline = viewModel.deviceOnline.value == true
        val unavailable = if (deviceOnline) "暂无数据" else "设备离线"
        val missionStatus = status?.let {
            MissionStatusDisplay.text(
                runState = it.runState,
                safetyState = it.safetyState,
                awaitingStart = viewModel.awaitingStartStatus.value == true,
                awaitingClearEstop = viewModel.awaitingClearEstopStatus.value == true,
                orchestrationState = it.orchestrationState,
                taskStackDepth = it.taskStackDepth,
                interruptionReason = it.interruptionReason,
                rootTaskKind = it.rootTaskKind,
                workflowStep = it.workflowStep
            )
        }
        val homeWorkStatus = missionStatus?.takeUnless { it == "--" }
            ?: status?.let { ProtocolDisplayText.workStatus(this, it.workStatus) }
            ?: unavailable
        findViewById<TextView?>(com.robot.solar.R.id.tvHomeOnline)?.text =
            "在线状态：${when (viewModel.deviceOnline.value) {
                true -> "在线"
                false -> "离线"
                null -> "等待状态"
            }}"
        findViewById<TextView?>(com.robot.solar.R.id.tvHomeWorkStatus)?.text =
            "工作状态：$homeWorkStatus"
        findViewById<TextView?>(com.robot.solar.R.id.tvHomeControlMode)?.text =
            "控制模式：${status?.let { ProtocolDisplayText.controlMode(this, it.controlMode) } ?: unavailable}"
        findViewById<TextView?>(com.robot.solar.R.id.tvHomeBattery)?.text =
            "电量：${status?.batteryPercent?.let { "${it.toInt().coerceIn(0, 100)}%" } ?: unavailable}"
        findViewById<TextView?>(com.robot.solar.R.id.tvHomeLinearSpeed)?.text =
            "线速度：${status?.linearSpeedCms?.let {
                String.format(Locale.getDefault(), "%.0f cm/s", it)
            } ?: unavailable}"
        findViewById<TextView?>(com.robot.solar.R.id.tvHomeAngularSpeed)?.text =
            "角速度：${status?.angularSpeedRadps?.let {
                String.format(Locale.getDefault(), "%.2f rad/s", it)
            } ?: unavailable}"
        findViewById<TextView?>(com.robot.solar.R.id.tvHomeDeviceStatus)?.text =
            "设备状态：${status?.let {
                ProtocolDisplayText.deviceStatus(this, it.deviceStatus)
            } ?: unavailable}"
        findViewById<TextView?>(com.robot.solar.R.id.tvHomeMovementStatus)?.text =
            "运动状态：${status?.let {
                ProtocolDisplayText.movementStatus(this, it.movementStatus)
            } ?: unavailable}"
    }

    private fun bindCommandRows(items: List<StructuredLogEntity>) {
        binding.commandHistoryTable.submitRows(
            items.take(3).map {
                val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(it.timestampMillis))
                val params = runCatching {
                    JSONObject(it.detailJson.orEmpty()).optString("params").ifBlank { "--" }
                }.getOrDefault("--")
                CommandHistoryDisplayRow(
                    time = time,
                    command = ProtocolDisplayText.commandName(this, it.action),
                    params = params,
                    status = commandResultText(it.result),
                    description = it.summary
                )
            }
        )
    }

    private fun commandResultText(result: String?): String = when (result) {
        "idle" -> "待处理"
        "sending" -> "发送中"
        "success" -> "成功"
        "failed" -> "失败"
        "timeout" -> "超时"
        "connection_lost" -> "连接中断"
        "rejected" -> "已拒绝"
        null, "" -> "--"
        else -> result
    }

    private fun bindAvailability(availability: ControlAvailability) {
        currentAvailability = availability
        binding.btnStart.isEnabled = availability.canStart
        binding.btnPointToPoint.isEnabled = availability.canStart
        binding.btnReturnToCharge.isEnabled = availability.canStart
        binding.btnStopRun.isEnabled = availability.canStop
        binding.btnPause.isEnabled = availability.canPause
        binding.btnResume.isEnabled = availability.canResume
        binding.btnReplan.isEnabled = availability.canReplan
        binding.btnEmergency.isEnabled = availability.canEstop
        binding.btnRemoteEmergency.isEnabled = availability.canEstop
        binding.btnClearEstop.isEnabled = availability.canClearEstop
        binding.btnEnterManualMode.isEnabled = availability.canManual
        binding.btnReturnAutoMode.isEnabled = availability.canAuto
        binding.btnRetryCommand.isEnabled = availability.canRetry
        binding.directionPad.controlsEnabled = availability.canRemote
        binding.btnRemoteStop.isEnabled = availability.canRemote
        binding.manualSpeedControl.setControlsEnabled(availability.canRemote)
        binding.tvRemoteHint.text = if (availability.canRemote) {
            "长按方向按钮 0.5 秒后开始，松开立即停止"
        } else {
            remoteUnavailableReason()
        }
        bindStatus(viewModel.status.value)
    }

    private fun showPage(page: Page) {
        if (currentPage == Page.REMOTE && page != Page.REMOTE) {
            binding.directionPad.cancelInput()
            viewModel.leaveRemotePage()
        }
        currentPage = page
        binding.sectionHome.visibility = if (page == Page.HOME) View.VISIBLE else View.GONE
        binding.sectionMap.visibility = if (page == Page.MAP) View.VISIBLE else View.GONE
        binding.sectionRemote.visibility = if (page == Page.REMOTE) View.VISIBLE else View.GONE
        binding.recordsPage.root.visibility = if (page == Page.RECORDS) View.VISIBLE else View.GONE
        binding.sectionStatus.visibility = if (page == Page.MORE) View.VISIBLE else View.GONE
        selectNav(binding.navHome, page == Page.HOME)
        selectNav(binding.navMap, page == Page.MAP)
        selectNav(binding.navRemote, page == Page.REMOTE)
        selectNav(binding.navRecords, page == Page.RECORDS)
        selectNav(binding.navStatus, page == Page.MORE)
    }

    private fun remoteUnavailableReason(): String {
        return when {
            !viewModel.canControlDevice -> "当前账号只有查看权限"
        viewModel.mqttConnected.value != true -> "通信连接已断开，手动控制不可用"
            viewModel.deviceOnline.value != true -> "设备离线，手动控制不可用"
            viewModel.missionState.value?.safetyState != "normal" -> "安全状态不允许手动控制"
            viewModel.missionState.value?.operationalMode != "manual" -> "正在等待机器人切换到手动模式"
            else -> "当前条件不满足"
        }
    }

    private fun manualControlStateText(): String = when {
        currentAvailability.canRemote -> "可用"
        !viewModel.canControlDevice -> "当前账号只有查看权限"
        viewModel.mqttConnected.value != true -> "通信连接已断开"
        viewModel.deviceOnline.value != true -> "设备离线"
        viewModel.missionState.value?.safetyState != "normal" -> "安全状态不允许"
        viewModel.missionState.value?.operationalMode != "manual" -> "未进入手动模式"
        else -> "等待机器人确认"
    }

    private fun selectNav(view: TextView, selected: Boolean) {
        view.setTextColor(getColor(if (selected) com.robot.solar.R.color.control_primary else com.robot.solar.R.color.control_nav_inactive))
        view.setTypeface(null, if (selected) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
    }
}

private enum class Page {
    HOME,
    MAP,
    REMOTE,
    RECORDS,
    MORE
}

internal object MainMapDisplayPolicy {
    fun select(httpState: MapRepositoryState): MainDisplayedMapState {
        val result = httpState.currentResult
        val pvMap = result?.pvMap ?: return MainDisplayedMapState()
        val current = result.current
        val activeMap = current.activeMap
        return MainDisplayedMapState(
            message = when (result.source) {
                MapSyncSource.DOWNLOAD -> "HTTP Map V2 地图已更新"
                MapSyncSource.CACHE -> "HTTP Map V2 地图已从缓存加载"
                MapSyncSource.OFFLINE_CACHE -> "云端不可用，正在使用已校验离线地图"
            },
            mapId = activeMap.mapId,
            mapVersion = activeMap.mapVersion,
            mapName = activeMap.mapName,
            cachePath = result.cacheFile.absolutePath,
            pvMap = pvMap
        )
    }
}

internal data class MainDisplayedMapState(
    val message: String = "暂无地图",
    val mapId: Long? = null,
    val mapVersion: Long? = null,
    val mapName: String? = null,
    val cachePath: String? = null,
    val pvMap: PvMap? = null
)
