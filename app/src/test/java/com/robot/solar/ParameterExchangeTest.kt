package com.robot.solar

import com.google.gson.Gson
import com.robot.solar.network.mqtt.*
import org.junit.Assert.*
import org.junit.Test

class ParameterExchangeTest {
    private val identity = DeviceTopicIdentity("crawler", "sim_parameters")
    private fun setRequest() = ParameterContract.set(identity, listOf(ParameterUpdate(
        "/mission_planner", "travel_speed_mps", "double", ParameterContract.parseValue("double", "0.3"))))
    private fun ack(request: ParameterRequest) = Gson().fromJson(request.payload, ParameterAck::class.java)

    @Test fun uncertainWriteCannotBeOverwrittenAndRetryIsByteIdentical() {
        val exchange = ParameterExchange()
        val original = setRequest()
        val first = exchange.begin(original)!!
        assertNull(exchange.begin(setRequest()))
        assertTrue(exchange.markUncertain(first))
        assertNull(exchange.begin(setRequest()))
        val retry = exchange.retry()!!
        assertSame(original, retry.request)
        assertEquals(original.payload, retry.request.payload)
        assertTrue(exchange.busy)
        assertFalse(exchange.retryAvailable)
    }

    @Test fun oldPublishFailureCannotInvalidateAnActiveRetry() {
        val exchange = ParameterExchange()
        val first = exchange.begin(setRequest())!!
        exchange.markUncertain(first)
        val retry = exchange.retry()!!
        assertFalse(exchange.markUncertain(first))
        assertTrue(exchange.busy)
        assertTrue(exchange.markUncertain(retry))
    }

    @Test fun explicitReadbackReplacesUncertainWriteAndIgnoresItsLateAck() {
        val exchange = ParameterExchange()
        val write = setRequest()
        exchange.markUncertain(exchange.begin(write)!!)
        val read = ParameterContract.get(identity, "/mission_planner")
        assertNotNull(exchange.begin(read))
        assertFalse(exchange.accept(ack(write)))
        assertTrue(exchange.busy)
        assertTrue(exchange.accept(ack(read)))
        assertNull(exchange.pending)
        assertFalse(exchange.busy)
        assertNotNull(exchange.begin(setRequest()))
    }

    @Test fun matchingLateAckCompletesUncertainRequestButOtherDeviceCannot() {
        val exchange = ParameterExchange()
        val request = setRequest()
        val attempt = exchange.begin(request)!!
        exchange.markUncertain(attempt)
        assertFalse(exchange.accept(ack(request).copy(deviceId = "other")))
        assertTrue(exchange.retryAvailable)
        assertTrue(exchange.accept(ack(request)))
        assertNull(exchange.retry())
        assertFalse(exchange.markUncertain(attempt))
    }
}
