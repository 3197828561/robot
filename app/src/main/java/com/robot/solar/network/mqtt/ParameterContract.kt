package com.robot.solar.network.mqtt

import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonParser
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.UUID

data class ParameterUpdate(val nodeName: String, val parameterName: String, val type: String, val value: JsonElement)
data class ParameterRequest(val reqId: String, val action: String, val deviceId: String, val productType: String, val payload: String)
data class ParameterValue(
    val nodeName: String?, val parameterName: String?, val applyPolicy: String?, val applyStatus: String?,
    val status: String?, val type: String?, val configuredValue: JsonElement?, val requestedValue: JsonElement?,
    val runtimeValueValid: Boolean?, val runtimeValue: JsonElement?, val error: String?, val message: String?
)
data class ParameterAck(
    val version: String?, val deviceId: String?, val productType: String?, val reqId: String?, val action: String?,
    val ackStatus: String?, val status: String?, val message: String?, val errorCode: String?,
    val parameters: List<ParameterValue>?, val results: List<ParameterValue>?, val unknownParameters: List<String>?
)

object ParameterContract {
    private val gson = Gson()
    private val timestamp = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC)
    private val types = setOf("bool", "integer", "double", "string", "bool_array", "integer_array", "double_array", "string_array")
    fun parseValue(type: String, text: String): JsonElement {
        val value = if (type == "string") gson.toJsonTree(text) else JsonParser.parseString(text)
        validateValue(type, value)
        return value
    }
    fun validateValue(type: String, value: JsonElement) {
        require(type in types) { "不支持的参数类型" }
        if (type.endsWith("_array")) {
            require(value.isJsonArray) { "请输入 JSON 数组" }
            value.asJsonArray.forEach { validateValue(type.removeSuffix("_array"), it) }
            return
        }
        require(value.isJsonPrimitive) { "参数值类型不正确" }
        val primitive = value.asJsonPrimitive
        val valid = when (type) {
            "bool" -> primitive.isBoolean
            "string" -> primitive.isString
            "integer" -> primitive.isNumber && primitive.toString().matches(Regex("-?(0|[1-9][0-9]*)")) && primitive.toString().toLongOrNull() != null
            "double" -> primitive.isNumber && runCatching { primitive.asDouble.isFinite() }.getOrDefault(false)
            else -> false
        }
        require(valid) { "参数值与 $type 类型不符或超出范围" }
    }
    fun get(identity: DeviceTopicIdentity, node: String, names: List<String>? = null): ParameterRequest {
        require(node.startsWith("/") && node.length > 1) { "节点名称无效" }
        require(names == null || names.all { it.isNotBlank() }) { "参数名称不能为空" }
        val params = mutableMapOf<String, Any>("nodeName" to node, "readRuntimeValues" to true)
        if (names != null) params["parameterNames"] = names
        return request(identity, "get", params)
    }
    fun set(identity: DeviceTopicIdentity, updates: List<ParameterUpdate>): ParameterRequest {
        require(updates.isNotEmpty()) { "请选择要修改的参数" }
        require(updates.map { it.nodeName to it.parameterName }.distinct().size == updates.size) { "不能重复修改同一参数" }
        updates.forEach {
            require(it.nodeName.startsWith("/") && it.nodeName.length > 1 && it.parameterName.isNotBlank()) { "节点或参数名称无效" }
            validateValue(it.type, it.value)
        }
        return request(identity, "set", mapOf("updates" to updates))
    }
    private fun request(identity: DeviceTopicIdentity, action: String, params: Any): ParameterRequest {
        require(identity.deviceId.isNotBlank() && identity.productType.isNotBlank())
        val id = "param_" + UUID.randomUUID()
        val payload = gson.toJson(mapOf("version" to "1.0", "reqId" to id, "deviceId" to identity.deviceId,
            "productType" to identity.productType, "timestamp" to timestamp.format(Instant.now()), "action" to action, "params" to params))
        return ParameterRequest(id, action, identity.deviceId, identity.productType, payload)
    }
    fun matches(request: ParameterRequest, ack: ParameterAck): Boolean = ack.version == "1.0" &&
        ack.reqId == request.reqId && ack.action == request.action && ack.deviceId == request.deviceId && ack.productType == request.productType
    fun statusText(status: String?): String = when (status) {
        "SUCCESS" -> "查询成功"
        "APPLIED" -> "已生效"
        "PENDING_RESTART" -> "已保存，需重启节点或整机后生效"
        "REJECTED" -> "参数被拒绝"
        "UNAVAILABLE" -> "节点不可达或读回失败"
        "INCONSISTENT" -> "配置与运行值不一致"
        "READBACK_FAILED" -> "设置后回读失败"
        "PERSISTENCE_FAILED" -> "配置保存失败"
        "PARTIAL" -> "部分参数成功，请检查各项结果"
        else -> "设备返回未识别状态，请查看详情"
    }
}
