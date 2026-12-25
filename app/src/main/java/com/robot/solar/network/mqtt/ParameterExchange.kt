package com.robot.solar.network.mqtt

/** One outstanding request. A retry reuses the complete original payload. */
class ParameterExchange {
    data class Attempt(val request: ParameterRequest, val generation: Long)
    var pending: ParameterRequest? = null
        private set
    var busy = false
        private set
    var retryAvailable = false
        private set
    private var generation = 0L

    fun begin(request: ParameterRequest): Attempt? {
        if (busy) return null
        // After an uncertain write, only its retry or an explicit readback may proceed.
        if (pending != null && request.action != "get") return null
        pending = request
        return nextAttempt(request)
    }

    fun retry(): Attempt? {
        val request = pending ?: return null
        if (busy || !retryAvailable) return null
        return nextAttempt(request)
    }

    private fun nextAttempt(request: ParameterRequest): Attempt {
        busy = true
        retryAvailable = false
        return Attempt(request, ++generation)
    }

    fun markUncertain(attempt: Attempt): Boolean {
        if (attempt.generation != generation || attempt.request != pending) return false
        busy = false
        retryAvailable = true
        return true
    }

    fun accept(ack: ParameterAck): Boolean {
        val request = pending ?: return false
        if (!ParameterContract.matches(request, ack)) return false
        clear()
        return true
    }

    fun clear() {
        pending = null
        busy = false
        retryAvailable = false
        ++generation
    }
}
