package com.robot.solar.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.Observer
import androidx.lifecycle.viewModelScope
import com.robot.solar.network.mqtt.*
import com.robot.solar.repository.DeviceRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ParameterScreenState(val busy: Boolean = false, val retry: Boolean = false,
    val message: String = "请选择节点查询参数", val ack: ParameterAck? = null)

class ParameterViewModel(app: Application) : AndroidViewModel(app) {
    private val repository = DeviceRepository.getInstance(app)
    private val mqtt = CloudCommMqttManager.getInstance(app)
    private val identity = repository.currentMqttIdentity()
    val state = MutableLiveData(ParameterScreenState())
    val canConfigure get() = repository.canConfigure()
    private var pending: ParameterRequest? = null
    private var timeout: Job? = null
    private val observer = Observer<ParameterAck?> { ack ->
        val request = pending
        if (ack != null && request != null && ParameterContract.matches(request, ack)) {
            timeout?.cancel()
            pending = null
            state.value = ParameterScreenState(message = ParameterContract.statusText(ack.status) +
                (ack.errorCode?.let { "（$it）" } ?: ""), ack = ack)
        }
    }
    init { mqtt.parameterAck.observeForever(observer) }
    fun query(node: String, names: List<String>) = send(ParameterContract.get(identity, node, names))
    fun update(updates: List<ParameterUpdate>) = send(ParameterContract.set(identity, updates))
    fun retry() {
        val request = pending ?: return
        if (state.value?.retry == true) send(request)
    }
    private fun send(request: ParameterRequest) {
        if (state.value?.busy == true) return
        if (repository.currentDeviceId() != identity.deviceId || repository.currentProductType() != identity.productType) {
            state.value = ParameterScreenState(message = "设备已切换，请重新进入参数页")
            return
        }
        if (request.action == "set" && !canConfigure) {
            state.value = ParameterScreenState(message = "当前账号没有参数配置权限")
            return
        }
        if (mqtt.mqttConnected.value != true || mqtt.deviceOnline.value != true) {
            state.value = ParameterScreenState(retry = pending != null, message = "设备离线或连接中断，请恢复连接后重试", ack = state.value?.ack)
            return
        }
        pending = request
        state.value = ParameterScreenState(busy = true, message = "正在等待设备回执…", ack = state.value?.ack)
        timeout?.cancel()
        timeout = viewModelScope.launch {
            delay(10000)
            if (pending?.reqId == request.reqId) state.value = ParameterScreenState(retry = true,
                message = "等待超时，修改结果尚未确认。重试会复用原请求。", ack = state.value?.ack)
        }
        viewModelScope.launch {
            val sent = withContext(Dispatchers.IO) { mqtt.publishParameter(request) }
            if (!sent && pending?.reqId == request.reqId) {
                timeout?.cancel()
                state.value = ParameterScreenState(retry = true, message = "发送失败，可重试原请求", ack = state.value?.ack)
            }
        }
    }
    override fun onCleared() {
        timeout?.cancel()
        mqtt.parameterAck.removeObserver(observer)
        super.onCleared()
    }
}
