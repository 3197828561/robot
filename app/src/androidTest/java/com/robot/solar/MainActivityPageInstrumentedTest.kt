package com.robot.solar

import android.content.Context
import android.content.Intent
import android.view.View
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.Espresso.pressBack
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.Visibility
import androidx.test.espresso.matcher.ViewMatchers.isEnabled
import androidx.test.espresso.matcher.ViewMatchers.isCompletelyDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withEffectiveVisibility
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.robot.solar.ui.main.MainActivity
import org.hamcrest.Matchers.not
import org.hamcrest.Matchers.containsString
import org.junit.After
import org.junit.Before
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.Assert.assertTrue
import android.graphics.Bitmap
import java.io.File
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MainActivityPageInstrumentedTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private var activity: MainActivity? = null

    @Before
    fun setUp() {
        assumeTrue("UI tests must use an isolated local broker",
            BuildConfig.MQTT_HOST in setOf("10.0.2.2", "127.0.0.1", "localhost"))
        context.getSharedPreferences("solar_session", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .putString("token", "instrumented-test-token")
            .putString("device_id", "crawler_sim_instrumented")
            .putString("device_name", "履带机器人A01")
            .putString("product_type", "crawler")
            .putString("email", "instrumented@test.local")
            .commit()
    }

    @After
    fun tearDown() {
        instrumentation.runOnMainSync { activity?.finish() }
        activity = null
        context.getSharedPreferences("solar_session", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @Test
    fun mainPages_renderAndNavigateWithoutLoginApi() {
        launchMain()

        assertHomeControlsExist()
        openLogsAndReturn()
        assertMapControlsWorkLocally()
        assertManualControlsExist()
        assertStatusPageShowsV4Fields()
    }

    @Test
    fun moreEntries_haveUsableBoundsAndOpenUpdateDialog() {
        launchMain()
        onView(withId(R.id.navStatus)).perform(click())
        for (id in listOf(R.id.btnWifi, R.id.btnFirmware, R.id.btnAbout, R.id.btnParameters, R.id.btnAccount)) {
            revealOnPage(id, R.id.sectionStatus)
            instrumentation.runOnMainSync {
                val view = activity!!.findViewById<View>(id)
                val density = view.resources.displayMetrics.density
                assertTrue("Entry has no usable width: $id", view.width >= 100 * density)
                assertTrue("Entry has no touch height: $id", view.height >= 48 * density)
            }
        }
        screenshot("more")
        revealOnPage(R.id.btnAbout, R.id.sectionStatus)
        onView(withId(R.id.btnAbout)).perform(click())
        onView(withText("关于与版本")).check(matches(isCompletelyDisplayed()))
        onView(withText(context.getString(R.string.app_name))).check(matches(isCompletelyDisplayed()))
        onView(withId(R.id.tvChannel)).check(matches(withText("更新渠道：${BuildConfig.APP_UPDATE_CHANNEL}")))
        onView(withId(R.id.btnCheckUpdate)).perform(scrollTo()).check(matches(isCompletelyDisplayed()))
        screenshot("about")
        onView(withId(R.id.btnCheckUpdate)).perform(click())
        val deadline = System.currentTimeMillis() + 10000
        while (true) {
            try {
                onView(withText("发现新版本 UI-acceptance-${BuildConfig.APP_UPDATE_CHANNEL}"))
                    .check(matches(isCompletelyDisplayed()))
                break
            } catch (error: androidx.test.espresso.NoMatchingViewException) {
                if (System.currentTimeMillis() >= deadline) throw error
                Thread.sleep(100)
            }
        }
        onView(withText("下载并安装")).check(matches(isCompletelyDisplayed()))
        onView(withText("稍后")).check(matches(isCompletelyDisplayed()))
        screenshot("update-dialog")
        onView(withText("稍后")).perform(click())
        pressBack()
        revealOnPage(R.id.btnParameters, R.id.sectionStatus)
        onView(withId(R.id.btnParameters)).perform(click())
        screenshot("parameters-entry")
        pressBack()
    }

    private fun screenshot(name: String) {
        val size = context.resources.configuration.smallestScreenWidthDp
        val directory = File(context.getExternalFilesDir(null), "ui-acceptance").apply { mkdirs() }
        instrumentation.uiAutomation.takeScreenshot().let { bitmap ->
            File(directory, "$size-$name.png").outputStream().use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            bitmap.recycle()
        }
    }

    @Test
    fun offlineCommandButtons_areSafelyDisabledUntilMqttAndRobotOnline() {
        launchMain()

        onView(withId(R.id.btnStart)).check(matches(not(isEnabled())))
        onView(withId(R.id.btnStopRun)).check(matches(not(isEnabled())))
        onView(withId(R.id.btnPause)).check(matches(not(isEnabled())))
        onView(withId(R.id.btnResume)).check(matches(not(isEnabled())))
        onView(withId(R.id.btnReplan)).check(matches(not(isEnabled())))
        onView(withId(R.id.btnEmergency)).check(matches(not(isEnabled())))
        onView(withId(R.id.btnClearEstop)).check(matches(not(isEnabled())))

        onView(withId(R.id.navRemote)).perform(click())
        onView(withId(R.id.btnEnterManualMode)).check(matches(not(isEnabled())))
        onView(withId(R.id.btnReturnAutoMode)).check(matches(not(isEnabled())))
        onView(withId(R.id.btnRemoteStop)).check(matches(not(isEnabled())))
        onView(withId(R.id.btnRemoteEmergency)).check(matches(not(isEnabled())))
    }

    private fun launchMain() {
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        activity = instrumentation.startActivitySync(intent) as MainActivity
        instrumentation.waitForIdleSync()
    }

    private fun assertHomeControlsExist() {
        onView(withId(R.id.sectionHome)).check(matches(withEffectiveVisibility(Visibility.VISIBLE)))
        onView(withId(R.id.btnStart)).check(matches(withEffectiveVisibility(Visibility.VISIBLE)))
        onView(withId(R.id.btnStopRun)).check(matches(withEffectiveVisibility(Visibility.VISIBLE)))
        onView(withId(R.id.btnPause)).check(matches(withEffectiveVisibility(Visibility.VISIBLE)))
        onView(withId(R.id.btnResume)).check(matches(withEffectiveVisibility(Visibility.VISIBLE)))
        onView(withId(R.id.btnReplan)).check(matches(withEffectiveVisibility(Visibility.VISIBLE)))
        onView(withId(R.id.btnEmergency)).check(matches(withEffectiveVisibility(Visibility.VISIBLE)))
        onView(withId(R.id.btnClearEstop)).check(matches(withEffectiveVisibility(Visibility.VISIBLE)))
        onView(withId(R.id.btnRetryCommand)).check(matches(withEffectiveVisibility(Visibility.VISIBLE)))
    }

    private fun openLogsAndReturn() {
        onView(withId(R.id.navRecords)).perform(click())
        onView(withId(R.id.btnViewLogs)).check(matches(withEffectiveVisibility(Visibility.VISIBLE)))
        scrollAndClick(R.id.btnViewLogs)
        onView(withId(R.id.filterGroup)).check(matches(withEffectiveVisibility(Visibility.VISIBLE)))
        onView(withId(R.id.btnClearLogs)).check(matches(withEffectiveVisibility(Visibility.VISIBLE)))
        pressBack()
        onView(withId(R.id.navHome)).perform(click())
        onView(withId(R.id.sectionHome)).check(matches(withEffectiveVisibility(Visibility.VISIBLE)))
    }

    private fun assertMapControlsWorkLocally() {
        onView(withId(R.id.navMap)).perform(click())
        onView(withId(R.id.sectionMap)).check(matches(withEffectiveVisibility(Visibility.VISIBLE)))
        onView(withId(R.id.btnMapReset)).perform(click())
        onView(withId(R.id.btnMapZoomIn)).perform(click())
        onView(withId(R.id.btnMapZoomOut)).perform(click())
        onView(withId(R.id.btnMapLocate)).perform(click())
        onView(withId(R.id.btnMapCenter)).perform(click())
        onView(withId(R.id.mapPageView)).check(matches(withEffectiveVisibility(Visibility.VISIBLE)))
    }

    private fun assertManualControlsExist() {
        onView(withId(R.id.navRemote)).perform(click())
        onView(withId(R.id.sectionRemote)).check(matches(withEffectiveVisibility(Visibility.VISIBLE)))
        onView(withId(R.id.btnEnterManualMode)).check(matches(withEffectiveVisibility(Visibility.VISIBLE)))
        onView(withId(R.id.btnReturnAutoMode)).check(matches(withEffectiveVisibility(Visibility.VISIBLE)))
        onView(withId(R.id.directionPad)).check(matches(withEffectiveVisibility(Visibility.VISIBLE)))
        onView(withId(R.id.manualSpeedControl)).check(matches(withEffectiveVisibility(Visibility.VISIBLE)))
        onView(withId(R.id.btnRemoteStop)).check(matches(withEffectiveVisibility(Visibility.VISIBLE)))
        onView(withId(R.id.btnRemoteEmergency)).check(matches(withEffectiveVisibility(Visibility.VISIBLE)))
    }

    private fun assertStatusPageShowsV4Fields() {
        onView(withId(R.id.navStatus)).perform(click())
        onView(withId(R.id.sectionStatus)).check(matches(withEffectiveVisibility(Visibility.VISIBLE)))
        scrollAndClick(R.id.btnStatusDiagnostics)
        onView(withText("完整诊断信息")).check(matches(withEffectiveVisibility(Visibility.VISIBLE)))
        onView(withText(containsString("fcuConnected"))).check(matches(withEffectiveVisibility(Visibility.VISIBLE)))
        onView(withText("关闭")).perform(click())
    }

    private fun scrollAndClick(viewId: Int) {
        if (viewId == R.id.btnStatusDiagnostics) revealOnPage(viewId, R.id.sectionStatus)
        else onView(withId(viewId)).perform(scrollTo()).check(matches(isCompletelyDisplayed()))
        onView(withId(viewId)).perform(click())
    }
}
