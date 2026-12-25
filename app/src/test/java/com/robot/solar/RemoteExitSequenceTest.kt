package com.robot.solar

import com.robot.solar.network.mqtt.RemoteExitSequence
import org.junit.Assert.*
import org.junit.Test

class RemoteExitSequenceTest {
    @Test fun sendsZeroThenAutoBeforeDisconnecting() {
        val events = mutableListOf<String>()
        val result = RemoteExitSequence.run(
            { events += "zero"; true }, { events += "auto"; true }, { events += "disconnect" })
        assertEquals(listOf("zero", "auto", "disconnect"), events)
        assertTrue(result.zeroSent)
        assertTrue(result.autoSent)
    }

    @Test fun publishFailuresDoNotSkipAutoOrDisconnectAndAreReported() {
        val events = mutableListOf<String>()
        val result = RemoteExitSequence.run(
            { events += "zero"; throw IllegalStateException("offline") },
            { events += "auto"; throw IllegalStateException("offline") },
            { events += "disconnect" })
        assertEquals(listOf("zero", "auto", "disconnect"), events)
        assertFalse(result.zeroSent)
        assertFalse(result.autoSent)
    }
}
