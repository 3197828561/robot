package com.robot.solar

import com.google.gson.Gson
import com.google.gson.JsonParser
import com.robot.solar.network.mqtt.*
import org.junit.Assert.*
import org.junit.Test

class ParameterContractTest {
    private val identity = DeviceTopicIdentity("crawler", "simulated_robot")
    private fun rejected(block: () -> Unit) {
        try { block(); fail("invalid parameter accepted") } catch (_: IllegalArgumentException) { }
    }
    @Test fun validatesAllEightTypesWithoutCoercion() {
        mapOf("bool" to "true", "integer" to "-9223372036854775808",
            "double" to "1.25", "string" to "text", "bool_array" to "[true,false]",
            "integer_array" to "[0,9223372036854775807]", "double_array" to "[1,1.25]",
            "string_array" to "[\"a\",\"b\"]").forEach { (type, value) ->
            ParameterContract.parseValue(type, value)
        }
        listOf("1.0", "1e0", "true", "9223372036854775808", "null").forEach {
            rejected { ParameterContract.parseValue("integer", it) }
        }
        rejected { ParameterContract.parseValue("double", "1e999") }
        rejected { ParameterContract.parseValue("bool", "1") }
        rejected { ParameterContract.parseValue("integer_array", "[1,1.0]") }
        rejected { ParameterContract.parseValue("string_array", "[true]") }
    }
    @Test fun queryPreservesProtocolAndOmitsOptionalNames() {
        val request = ParameterContract.get(identity, "/mission_manager")
        val json = JsonParser.parseString(request.payload).asJsonObject
        assertEquals("1.0", json["version"].asString)
        assertEquals(24, json["timestamp"].asString.length)
        assertTrue(json["timestamp"].asString.endsWith("Z"))
        val params = json["params"].asJsonObject
        assertEquals(setOf("nodeName", "readRuntimeValues"), params.keySet())
        assertTrue(params["readRuntimeValues"].asBoolean)
    }
    @Test fun setRequiresDistinctNonemptyUpdatesAndFreshRequests() {
        val update = ParameterUpdate("/mission_manager", "speed", "double", ParameterContract.parseValue("double", "0.1"))
        rejected { ParameterContract.set(identity, emptyList()) }
        rejected { ParameterContract.set(identity, listOf(update, update)) }
        val first = ParameterContract.set(identity, listOf(update))
        val second = ParameterContract.set(identity, listOf(update))
        assertNotEquals(first.reqId, second.reqId)
        val body = JsonParser.parseString(first.payload).asJsonObject["params"].asJsonObject
        assertEquals(setOf("updates"), body.keySet())
        assertEquals(setOf("nodeName", "parameterName", "type", "value"), body["updates"].asJsonArray[0].asJsonObject.keySet())
    }
    @Test fun acknowledgementsMustMatchFullRequestIdentity() {
        val request = ParameterContract.get(identity, "/mission_manager")
        val json = JsonParser.parseString(request.payload).asJsonObject
        val ack = Gson().fromJson(json, ParameterAck::class.java)
        assertTrue(ParameterContract.matches(request, ack))
        assertFalse(ParameterContract.matches(request, ack.copy(reqId = "other")))
        assertFalse(ParameterContract.matches(request, ack.copy(deviceId = "other")))
        assertFalse(ParameterContract.matches(request, ack.copy(productType = "other")))
        assertFalse(ParameterContract.matches(request, ack.copy(version = "2.0")))
        assertFalse(ParameterContract.matches(request, ack.copy(action = "set")))
    }
}
