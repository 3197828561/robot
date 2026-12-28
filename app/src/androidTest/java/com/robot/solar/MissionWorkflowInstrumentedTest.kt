package com.robot.solar

import android.graphics.Bitmap
import java.io.File
import android.content.Context
import android.content.Intent
import android.widget.TextView
import androidx.lifecycle.LiveData
import androidx.lifecycle.Observer
import androidx.lifecycle.ViewModelProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.action.ViewActions.closeSoftKeyboard
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.robot.solar.network.mqtt.CloudCommMqttManager
import com.robot.solar.ui.main.MainActivity
import com.robot.solar.ui.main.ManualDirection
import com.robot.solar.ui.map.PvMapView
import com.robot.solar.viewmodel.MainViewModel
import org.eclipse.paho.client.mqttv3.*
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence
import org.hamcrest.Matchers.containsString
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService

/** A Robot peer on the isolated local broker; never connects to a production device. */
@RunWith(AndroidJUnit4::class)
class MissionWorkflowInstrumentedTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val device = "crawler_sim_mission"
    private val prefix = "device/crawler/$device/"
    private val mqtt by lazy { CloudCommMqttManager.getInstance(context) }
    private var activity: MainActivity? = null
    private var robot: MqttClient? = null
    private val commands = LinkedBlockingQueue<MqttMessage>()
    private val velocities = LinkedBlockingQueue<MqttMessage>()
    private var sequence = 0
    private var configured = false
    private var heartbeats: ScheduledExecutorService? = null

    private fun envelope() = JSONObject().put("version", "1.0").put("deviceId", device)
        .put("productType", "crawler").put("timestamp", DateTimeFormatter
            .ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC).format(Instant.now()))

    private fun publish(topic: String, payload: JSONObject) {
        robot!!.publish(prefix + topic, MqttMessage(payload.toString().toByteArray()).apply {
            qos = 1; isRetained = false
        })
    }

    private fun <T> await(source: LiveData<T>, predicate: (T) -> Boolean, action: () -> Unit = {}) {
        val ready = CountDownLatch(1)
        val observer = Observer<T> { if (predicate(it)) ready.countDown() }
        instrumentation.runOnMainSync { source.observeForever(observer) }
        try {
            action()
            assertTrue("Local MQTT state was not received", ready.await(12, TimeUnit.SECONDS))
            instrumentation.waitForIdleSync()
        } finally {
            instrumentation.runOnMainSync { source.removeObserver(observer) }
        }
    }

    @Before fun setUp() {
        assumeTrue("Requires isolated local MQTT and HTTP endpoints",
            BuildConfig.MQTT_HOST == "10.0.2.2" && BuildConfig.API_BASE_URL.startsWith("http://10.0.2.2:"))
        configured = true
        context.getSharedPreferences("solar_session", Context.MODE_PRIVATE).edit().clear()
            .putString("token", "instrumented-test-token").putString("device_id", device)
            .putString("product_type", "crawler").putString("device_role", "admin")
            .putBoolean("can_control_device", true).commit()
        robot = MqttClient("tcp://10.0.2.2:${BuildConfig.MQTT_PORT}", "robot-test-" + UUID.randomUUID(), MemoryPersistence())
        robot!!.setCallback(object : MqttCallback {
            override fun connectionLost(cause: Throwable?) = Unit
            override fun deliveryComplete(token: IMqttDeliveryToken?) = Unit
            override fun messageArrived(topic: String?, message: MqttMessage?) {
                if (topic == prefix + "cmd" && message != null) commands.offer(message)
                if (topic == prefix + "remote" && message != null) velocities.offer(message)
            }
        })
        robot!!.connect()
        robot!!.subscribe(prefix + "cmd", 1)
        robot!!.subscribe(prefix + "remote", 1)
        heartbeats = Executors.newSingleThreadScheduledExecutor().also {
            it.scheduleWithFixedDelay({ publish("heartbeat", envelope().put("online", true)) }, 0, 1, TimeUnit.SECONDS)
        }
        activity = instrumentation.startActivitySync(Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        await(mqtt.mqttConnected, { it == true })
        await(mqtt.deviceOnline, { it == true }) { publish("heartbeat", envelope().put("online", true)) }
    }

    @After fun tearDown() {
        if (!configured) return
        heartbeats?.shutdownNow()
        instrumentation.runOnMainSync { activity?.finish(); mqtt.shutdown() }
        robot?.let { if (it.isConnected) it.disconnect(); it.close() }
        context.getSharedPreferences("solar_session", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun status(step: String, rootKind: String = "coverage", error: Int = 0,
                       garageError: String = "", connected: Boolean = true, fault: Int = 0,
                       orchestration: String = "running", root: String = "root-simulation", mode: String = "auto") {
        val mission = "child-" + ++sequence
        publish("heartbeat", envelope().put("online", true))
        val payload = envelope().put("missionId", mission).put("rootMissionId", root)
            .put("taskKind", if (orchestration == "running_child") "return_to_charge" else rootKind)
            .put("rootTaskKind", rootKind).put("runState", "running")
            .put("orchestrationState", orchestration).put("taskStackDepth", if (orchestration == "running_child") 2 else 1)
            .put("operationalMode", mode).put("safetyState", "normal")
            .put("workflowStep", step).put("interruptible", true).put("garageError", garageError)
            .put("fcuConnected", connected).put("fcuFaultCode", fault).put("errorCode", error)
            .put("futureRobotField", JSONObject().put("ignored", true))
        await(mqtt.status, { it?.missionId == mission }) { publish("status", payload) }
    }

    @Test fun garageWorkflowsErrorsAndChassisWarningsRenderFromMqtt() {
        onView(withId(R.id.navStatus)).perform(click())
        for ((step, label) in listOf("GARAGE_OUT" to "正在出库", "GARAGE_LOCALIZE" to "正在初始化出库定位",
            "COVERAGE" to "正在覆盖清扫", "POINT_TO_POINT" to "正在前往目标点",
            "TO_GARAGE" to "正在返回车库门前", "GARAGE_IN" to "正在对齐并进入车库",
            "WAIT_FOR_CHARGE" to "车库充电中", "TO_RESUME" to "正在返回断点恢复任务")) {
            status(step)
            onView(withId(R.id.tvStatusMissionSummary)).check(matches(withText(containsString(label))))
        }
        for ((code, label) in listOf(8 to "进库或对接失败", 9 to "充电超时", 10 to "挂起的根任务无法恢复", 11 to "设备未配置或未启用车库")) {
            status("GARAGE_IN", error = code)
            onView(withId(R.id.tvStatusSafetySummary)).check(matches(withText(containsString(label))))
        }
        status("GARAGE_IN", garageError = "dock_failed", connected = false)
        onView(withId(R.id.tvStatusSafetySummary)).check(matches(withText(containsString("底盘通信中断"))))
        instrumentation.runOnMainSync {
            assertEquals(context.getColor(android.R.color.holo_red_dark),
                activity!!.findViewById<TextView>(R.id.tvStatusSafetySummary).currentTextColor)
        }
        status("GARAGE_IN", fault = 7)
        onView(withId(R.id.tvStatusSafetySummary)).check(matches(withText(containsString("底盘故障（7）"))))
        status("WAIT_FOR_CHARGE", rootKind = "return_to_charge")
        onView(withId(R.id.tvStatusMissionSummary)).check(matches(withText(containsString("根任务：主动回充"))))
        status("", rootKind = "replan", orchestration = "succeeded")
        onView(withId(R.id.tvStatusMissionSummary)).check(matches(withText(containsString("重规划完成，可按相同配置开始清扫"))))
    }

    @Test fun rootCommandsDuringChildWorkflowUseRootAndWaitForStatus() {
        for ((action, button, orchestration) in listOf(
            Triple("pause", R.id.btnPause, "running_child"),
            Triple("resume", R.id.btnResume, "paused_by_user"),
            Triple("stop", R.id.btnStopRun, "running_child")
        )) {
        status("WAIT_FOR_CHARGE", orchestration = orchestration)
        revealOnPage(button, R.id.sectionHome)
        onView(withId(button)).perform(click())
        val message = commands.poll(10, TimeUnit.SECONDS)
        assertNotNull("Root command was not sent: $action", message)
        assertEquals(1, message!!.qos)
        assertFalse(message.isRetained)
        val command = JSONObject(message.toString())
        assertEquals(action, command.getString("cmd"))
        assertEquals("root-simulation", command.getJSONObject("params").getString("targetMissionId"))
        assertEquals("1.0", command.getString("version"))
        assertTrue(command.getString("timestamp").matches(Regex("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}\\.\\d{3}Z")))
        await(mqtt.lastCmdAck, { it?.cmdId == command.getString("cmdId") }) {
            publish("cmd_ack", envelope().put("cmdId", command.getString("cmdId"))
                .put("cmd", action).put("ackStatus", "success"))
        }
        assertEquals(orchestration, mqtt.missionState.value?.orchestrationState)
        assertEquals("root-simulation", mqtt.missionState.value?.controlMissionId)
        onView(withText(containsString("：已受理"))).check(matches(isDisplayed()))
        onView(withText("知道了")).perform(click())
        }
        status("WAIT_FOR_CHARGE", orchestration = "canceled")
        assertEquals("canceled", mqtt.missionState.value?.orchestrationState)
        onView(withId(R.id.navStatus)).perform(click())
        onView(withId(R.id.tvStatusMissionSummary)).check(matches(withText(containsString("任务已取消"))))
    }

    private fun command(): JSONObject {
        val message = commands.poll(10, TimeUnit.SECONDS)
        assertNotNull("Task form did not publish a command", message)
        assertEquals(1, message!!.qos)
        assertFalse(message.isRetained)
        return JSONObject(message.toString()).also { assertEquals("start", it.getString("cmd")) }
    }

    private fun acknowledge(command: JSONObject, error: String? = null) {
        await(mqtt.lastCmdAck, { it?.cmdId == command.getString("cmdId") }) {
            publish("cmd_ack", envelope().put("cmdId", command.getString("cmdId"))
                .put("cmd", command.getString("cmd")).put("ackStatus", if (error == null) "success" else "failed")
                .put("errorCode", error))
        }
    }

    private fun captureDialog(name: String, action: String) {
        onView(withText(action)).check(matches(isCompletelyDisplayed()))
        onView(withText("取消")).check(matches(isCompletelyDisplayed()))
        val size = context.resources.configuration.smallestScreenWidthDp
        val dir = File(context.getExternalFilesDir(null), "ui-acceptance").apply { mkdirs() }
        instrumentation.uiAutomation.takeScreenshot().let { bitmap ->
            File(dir, "$size-$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
        }
    }

    @Test fun taskFormsSendReplanGaragePointAndRechargeContracts() {
        lateinit var model: MainViewModel
        instrumentation.runOnMainSync { model = ViewModelProvider(activity!!)[MainViewModel::class.java] }
        await(model.httpMapV2State, { it.currentResult != null })
        status("", orchestration = "idle")
        revealOnPage(R.id.btnReplan, R.id.sectionHome)
        onView(withId(R.id.btnReplan)).perform(click())
        onView(withId(R.id.cbStartInGarage)).check(matches(withEffectiveVisibility(Visibility.GONE)))
        captureDialog("replan-dialog", "开始规划")
        onView(withText("开始规划")).perform(click())
        val replan = command().also { acknowledge(it) }.getJSONObject("params")
        assertEquals("replan", replan.getString("taskKind"))
        val plannedCoverage = replan.getJSONObject("coverage")
        assertFalse(plannedCoverage.has("startInGarage"))
        assertEquals(2L, plannedCoverage.getLong("mapId"))
        assertTrue(plannedCoverage.getJSONArray("targetBlockIds").length() > 0)
        onView(withText("知道了")).perform(click())
        status("", rootKind = "replan", orchestration = "succeeded")

        revealOnPage(R.id.btnStart, R.id.sectionHome)
        onView(withId(R.id.btnStart)).perform(click())
        captureDialog("coverage-dialog", "开始任务")
        onView(withText("开始任务")).perform(click())
        val coverage = command().also { acknowledge(it) }.getJSONObject("params")
        assertEquals("coverage", coverage.getString("taskKind"))
        val ordinary = coverage.getJSONObject("coverage")
        assertFalse(ordinary.getBoolean("startInGarage"))
        ordinary.remove("startInGarage")
        assertEquals(plannedCoverage.keys().asSequence().toSet(), ordinary.keys().asSequence().toSet())
        for (key in plannedCoverage.keys()) assertEquals("Cache input changed: $key", plannedCoverage.get(key).toString(), ordinary.get(key).toString())
        onView(withText("知道了")).perform(click())
        status("", orchestration = "idle")

        revealOnPage(R.id.btnStart, R.id.sectionHome)
        onView(withId(R.id.btnStart)).perform(click())
        onView(withId(R.id.cbStartInGarage)).perform(scrollTo(), click())
        captureDialog("coverage-dialog", "开始任务")
        onView(withText("开始任务")).perform(click())
        val garage = command().also { acknowledge(it) }.getJSONObject("params").getJSONObject("coverage")
        assertTrue(garage.getBoolean("startInGarage"))
        assertFalse(garage.getBoolean("useCurrentPose"))
        assertFalse(garage.has("start"))
        onView(withText("知道了")).perform(click())
        status("", orchestration = "idle")

        revealOnPage(R.id.btnPointToPoint, R.id.sectionHome)
        onView(withId(R.id.btnPointToPoint)).perform(click())
        captureDialog("point-dialog", "开始移动")
        for ((label, value) in listOf("目标区域编号" to "1", "目标光伏板行号" to "0", "目标光伏板列号" to "0",
            "目标板内行号" to "0", "目标板内列号" to "0", "目标朝向（0–3）" to "2")) {
            onView(withHint(label)).perform(scrollTo(), replaceText(value), closeSoftKeyboard())
        }
        onView(withText("到达后调整为目标朝向")).perform(scrollTo(), click())
        onView(withHint("允许通行区域（逗号分隔，留空不限）")).perform(scrollTo(), replaceText("1,2"), closeSoftKeyboard())
        onView(withText("从车库启动")).perform(scrollTo(), click())
        onView(withText("开始移动")).perform(click())
        val point = command().also { acknowledge(it) }.getJSONObject("params")
        assertEquals("point_to_point", point.getString("taskKind"))
        val pointBody = point.getJSONObject("pointToPoint")
        assertTrue(pointBody.getBoolean("startInGarage"))
        assertTrue(pointBody.getBoolean("requireGoalHeading"))
        assertFalse(pointBody.has("start"))
        assertEquals("[1,2]", pointBody.getJSONArray("allowedBlockIds").toString())
        assertEquals(2, pointBody.getJSONObject("goal").getInt("heading"))
        onView(withText("知道了")).perform(click())
        status("", orchestration = "idle")

        revealOnPage(R.id.btnReturnToCharge, R.id.sectionHome)
        onView(withId(R.id.btnReturnToCharge)).perform(click())
        captureDialog("recharge-dialog", "开始回充")
        onView(withText("开始回充")).perform(click())
        val recharge = command()
        assertEquals(setOf("taskKind"), recharge.getJSONObject("params").keys().asSequence().toSet())
        assertEquals("return_to_charge", recharge.getJSONObject("params").getString("taskKind"))
        acknowledge(recharge, "MISSION_INVALID_REQUEST")
        onView(withText(containsString("设备未配置车库参数"))).check(matches(isDisplayed()))
        onView(withText("知道了")).perform(click())
    }

    @Test fun mapMismatchHidesMarkerAndStatusCoordinatesWhileManualHeadingUpdates() {
        lateinit var model: MainViewModel
        instrumentation.runOnMainSync { model = ViewModelProvider(activity!!)[MainViewModel::class.java] }
        await(model.httpMapV2State, { it.currentResult != null })
        val map = model.httpMapV2State.value!!.currentResult!!.pvMap
        val cell = map.cells.first()
        onView(withId(R.id.navStatus)).perform(click())
        status("", orchestration = "idle", mode = "manual")
        fun pose(version: Long, heading: Int) {
            await(mqtt.pose, { it?.mapVersion == version && it.headingCode == heading }) {
                publish("pose", envelope().put("mapId", map.mapId).put("mapVersion", version)
                    .put("blockId", cell.blockId).put("cellId", cell.cellId)
                    .put("cellRow", cell.row).put("cellCol", cell.col)
                    .put("innerRow", 0).put("innerCol", 0).put("headingCode", heading))
            }
        }
        for ((heading, label) in listOf(0 to "沿板块横向正向", 1 to "沿板块横向反向",
            2 to "沿板块纵向正向", 3 to "沿板块纵向反向")) {
            pose(map.version, heading)
            onView(withId(R.id.tvStatusMapSummary)).check(matches(withText(containsString("机器人朝向：$label"))))
            instrumentation.runOnMainSync {
                assertTrue(activity!!.findViewById<PvMapView>(R.id.mapPageView).centerRobot())
            }
        }
        pose(map.version + 1, 0)
        onView(withId(R.id.tvStatusMapSummary)).check(matches(withText(containsString("机器人位置：暂无实时定位"))))
        onView(withId(R.id.tvStatusMapSummary)).check(matches(withText(containsString("机器人朝向：暂无数据"))))
        instrumentation.runOnMainSync {
            assertFalse(activity!!.findViewById<PvMapView>(R.id.mapPageView).centerRobot())
            assertFalse(activity!!.findViewById<PvMapView>(R.id.mapPreviewView).centerRobot())
        }
        pose(map.version, 1)
        onView(withId(R.id.tvStatusMapSummary)).check(matches(withText(containsString("机器人位置：区域"))))
        instrumentation.runOnMainSync {
            assertTrue(activity!!.findViewById<PvMapView>(R.id.mapPageView).centerRobot())
        }
    }

    @Test fun manualRequiresAckAndStatusAndStopsOnReleaseBackgroundAndPageExit() {
        lateinit var model: MainViewModel
        instrumentation.runOnMainSync { model = ViewModelProvider(activity!!)[MainViewModel::class.java] }
        status("", orchestration = "idle")
        onView(withId(R.id.navRemote)).perform(click())
        revealOnPage(R.id.btnEnterManualMode, R.id.sectionRemote)
        onView(withId(R.id.btnEnterManualMode)).perform(click())
        val manual = JSONObject(commands.poll(10, TimeUnit.SECONDS)!!.toString())
        assertEquals("manual", manual.getString("cmd"))
        assertFalse(model.controlsEnabled.value!!.canRemote)
        acknowledge(manual)
        onView(withText("知道了")).perform(click())
        assertFalse("ACK alone must not enable movement", model.controlsEnabled.value!!.canRemote)
        status("", orchestration = "idle", mode = "manual")
        assertTrue(model.controlsEnabled.value!!.canRemote)

        fun velocity(moving: Boolean) {
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
            while (System.nanoTime() < deadline) {
                val message = velocities.poll(1, TimeUnit.SECONDS) ?: continue
                val value = JSONObject(message.toString())
                assertEquals("1.0", value.getString("version"))
                assertEquals(24, value.getString("timestamp").length)
                assertFalse(message.isRetained)
                val linear = value.getDouble("linearSpeedCms")
                val angular = value.getDouble("angularSpeedRadps")
                assertTrue(linear in -50.0..50.0)
                assertTrue(angular in -0.5..0.5)
                assertTrue(value.getInt("durationMs") >= 0)
                if ((linear != 0.0 || angular != 0.0) == moving) return
            }
            fail("Missing remote velocity: moving=$moving")
        }
        fun start() {
            velocities.clear()
            instrumentation.runOnMainSync { model.startRemote(ManualDirection.FORWARD) }
            velocity(true)
        }
        start()
        instrumentation.runOnMainSync { model.stopRemote() }
        velocity(false)
        start()
        instrumentation.runOnMainSync { instrumentation.callActivityOnPause(activity!!) }
        velocity(false)
        instrumentation.runOnMainSync { instrumentation.callActivityOnResume(activity!!) }
        start()
        onView(withId(R.id.navHome)).perform(click())
        velocity(false)
        val auto = JSONObject(commands.poll(10, TimeUnit.SECONDS)!!.toString())
        assertEquals("auto", auto.getString("cmd"))
        acknowledge(auto)
        onView(withText("知道了")).perform(click())
        status("", orchestration = "idle")
        assertFalse(model.controlsEnabled.value!!.canRemote)
    }
}
