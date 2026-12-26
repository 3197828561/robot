package com.robot.solar

import android.content.Context
import android.content.Intent
import androidx.lifecycle.LiveData
import androidx.lifecycle.Observer
import androidx.lifecycle.ViewModelProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.*
import androidx.test.espresso.assertion.ViewAssertions.*
import androidx.test.espresso.matcher.ViewMatchers.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.robot.solar.network.mqtt.CloudCommMqttManager
import com.robot.solar.ui.parameters.ParameterActivity
import com.robot.solar.viewmodel.ParameterViewModel
import org.hamcrest.Matchers.*
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Requires local parameter_simulator.py with --drop-first-set-ack. Never uses a real device. */
@RunWith(AndroidJUnit4::class)
class ParameterActivityInstrumentedTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val mqtt by lazy { CloudCommMqttManager.getInstance(context) }
    private var activity: ParameterActivity? = null
    private var configured = false

    @Before fun setUp() {
        assumeTrue("Requires isolated local broker", BuildConfig.MQTT_HOST == "10.0.2.2")
        configured = true
        context.getSharedPreferences("solar_session", Context.MODE_PRIVATE).edit().clear()
            .putString("token", "instrumented-test-token")
            .putString("device_id", "crawler_sim_parameters")
            .putString("product_type", "crawler")
            .putString("device_role", "admin")
            .putBoolean("can_configure_device", true).commit()
        await(mqtt.deviceOnline, { it == true }) {
            instrumentation.runOnMainSync { mqtt.start("crawler_sim_parameters", "crawler") }
        }
    }

    @After fun tearDown() {
        if (!configured) return
        instrumentation.runOnMainSync { activity?.finish(); mqtt.shutdown() }
        context.getSharedPreferences("solar_session", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test fun restartAndRejectedValuesRemainVisibleAfterRetry() {
        val oldId = mqtt.parameterAck.value?.reqId
        await(mqtt.parameterAck, { it?.action == "get" && it.reqId != oldId }) {
            activity = instrumentation.startActivitySync(Intent(context, ParameterActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as ParameterActivity
        }
        lateinit var model: ParameterViewModel
        instrumentation.runOnMainSync { model = ViewModelProvider(activity!!)[ParameterViewModel::class.java] }
        for ((name, value, result) in listOf(
            Triple("garage.enabled", "true", "PENDING_RESTART"),
            Triple("travel_speed_mps", "99", "REJECTED")
        )) {
            if (name == "travel_speed_mps") {
                val prior = mqtt.parameterAck.value?.reqId
                await(mqtt.parameterAck, { it?.action == "get" && it.reqId != prior }) {
                    onView(withText("读取配置与运行值")).perform(scrollTo(), click())
                }
            }
            onView(withTagValue(equalTo("select:$name"))).perform(scrollTo(), click())
            onView(withTagValue(equalTo(name))).perform(scrollTo(), replaceText(value), closeSoftKeyboard())
            await(model.state, { it.retry }) {
                onView(withText("保存选中参数")).perform(click())
                onView(withText("保存")).perform(click())
            }
            val prior = mqtt.parameterAck.value?.reqId
            await(mqtt.parameterAck, { it?.action == "set" && it.reqId != prior }) {
                onView(withText("重试原请求")).perform(scrollTo(), click())
            }
            onView(allOf(withText(containsString(name)), withText(containsString(result))))
                .perform(scrollTo()).check(matches(isDisplayed()))
            onView(withTagValue(equalTo(name))).check(matches(withText(value)))
            onView(withText("保存选中参数")).check(matches(isEnabled()))
        }
    }

    private fun <T> await(source: LiveData<T>, predicate: (T) -> Boolean, action: () -> Unit) {
        val latch = CountDownLatch(1)
        val observer = Observer<T> { if (predicate(it)) latch.countDown() }
        instrumentation.runOnMainSync { source.observeForever(observer) }
        try {
            action()
            assertTrue("Timed out waiting for local simulator/UI state", latch.await(15, TimeUnit.SECONDS))
            instrumentation.waitForIdleSync()
        } finally {
            instrumentation.runOnMainSync { source.removeObserver(observer) }
        }
    }

    @Test fun queryEditTimeoutRetryAndNodeSwitchUseRealMqtt() {
        val oldId = mqtt.parameterAck.value?.reqId
        await(mqtt.parameterAck, { it?.action == "get" && it.reqId != oldId }) {
            activity = instrumentation.startActivitySync(Intent(context, ParameterActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as ParameterActivity
        }
        onView(allOf(withText(containsString("travel_speed_mps")), withText(containsString("配置值"))))
            .perform(scrollTo()).check(matches(isDisplayed()))
        onView(withTagValue(equalTo("select:travel_speed_mps"))).perform(scrollTo(), click())
        onView(withTagValue(equalTo("travel_speed_mps"))).perform(scrollTo(), replaceText("0.3"), closeSoftKeyboard())
        lateinit var model: ParameterViewModel
        instrumentation.runOnMainSync { model = ViewModelProvider(activity!!)[ParameterViewModel::class.java] }
        await(model.state, { it.retry }) {
            onView(withText("保存选中参数")).perform(click())
            onView(withText("保存")).perform(click())
        }
        onView(withText("保存选中参数")).check(matches(not(isEnabled())))
        await(mqtt.parameterAck, { it?.action == "set" }) {
            onView(withText("重试原请求")).perform(scrollTo(), click())
        }
        onView(allOf(withText(containsString("travel_speed_mps")), withText(containsString("已生效"))))
            .perform(scrollTo()).check(matches(isDisplayed()))
        val priorId = mqtt.parameterAck.value?.reqId
        await(mqtt.parameterAck, { it?.action == "get" && it.reqId != priorId }) {
            onView(withClassName(endsWith("Spinner"))).perform(scrollTo(), click())
            onView(withText("视觉检测")).perform(click())
        }
        onView(allOf(withText(containsString("clahe_clip_limit")), withText(containsString("配置值"))))
            .perform(scrollTo()).check(matches(isDisplayed()))
        onView(withTagValue(equalTo("travel_speed_mps"))).check(doesNotExist())
    }
}
