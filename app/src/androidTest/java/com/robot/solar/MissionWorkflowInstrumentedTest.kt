package com.robot.solar

import android.content.Context
import android.content.Intent
import android.widget.TextView
import androidx.lifecycle.LiveData
import androidx.lifecycle.Observer
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.robot.solar.network.mqtt.CloudCommMqttManager
import com.robot.solar.ui.main.MainActivity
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
    private var sequence = 0
    private var configured = false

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
            }
        })
        robot!!.connect()
        robot!!.subscribe(prefix + "cmd", 1)
        activity = instrumentation.startActivitySync(Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        await(mqtt.mqttConnected, { it == true })
        await(mqtt.deviceOnline, { it == true }) { publish("heartbeat", envelope().put("online", true)) }
    }

    @After fun tearDown() {
        if (!configured) return
        instrumentation.runOnMainSync { activity?.finish(); mqtt.shutdown() }
        robot?.let { if (it.isConnected) it.disconnect(); it.close() }
        context.getSharedPreferences("solar_session", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun status(step: String, rootKind: String = "coverage", error: Int = 0,
                       garageError: String = "", connected: Boolean = true, fault: Int = 0,
                       orchestration: String = "running", root: String = "root-simulation") {
        val mission = "child-" + ++sequence
        publish("heartbeat", envelope().put("online", true))
        val payload = envelope().put("missionId", mission).put("rootMissionId", root)
            .put("taskKind", if (orchestration == "running_child") "return_to_charge" else rootKind)
            .put("rootTaskKind", rootKind).put("runState", "running")
            .put("orchestrationState", orchestration).put("taskStackDepth", if (orchestration == "running_child") 2 else 1)
            .put("operationalMode", "auto").put("safetyState", "normal")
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
}
