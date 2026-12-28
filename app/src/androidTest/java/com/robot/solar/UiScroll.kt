package com.robot.solar

import android.view.View
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.GeneralSwipeAction
import androidx.test.espresso.action.Swipe
import androidx.test.espresso.action.Press
import androidx.test.espresso.action.CoordinatesProvider
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isCompletelyDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId

/** Reveal controls with real gestures, allowing inertial scrolling to finish before checking. */
internal fun revealOnPage(viewId: Int, pageId: Int) {
    repeat(20) {
        try {
            onView(withId(viewId)).check(matches(isCompletelyDisplayed()))
            return
        } catch (_: AssertionError) {
            var above = false
            onView(withId(viewId)).check { view, error ->
                if (error != null) throw error
                val target = IntArray(2)
                val page = IntArray(2)
                view.getLocationOnScreen(target)
                view.rootView.findViewById<View>(pageId).getLocationOnScreen(page)
                above = target[1] < page[1]
            }
            fun point(fraction: Float) = CoordinatesProvider { view ->
                val location = IntArray(2)
                view.getLocationOnScreen(location)
                floatArrayOf(location[0] + view.width * .5f, location[1] + view.height * fraction)
            }
            // Short drags avoid jumping over a control and oscillating between both ends.
            onView(withId(pageId)).perform(GeneralSwipeAction(Swipe.SLOW,
                point(if (above) .4f else .6f), point(if (above) .6f else .4f), Press.FINGER))
            SystemClock.sleep(1000)
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        }
    }
    onView(withId(viewId)).check(matches(isCompletelyDisplayed()))
}
