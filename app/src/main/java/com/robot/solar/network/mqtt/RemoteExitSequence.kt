package com.robot.solar.network.mqtt

/** Ordered best-effort shutdown; auto never resumes the previous mission. */
object RemoteExitSequence {
    data class Result(val zeroSent: Boolean, val autoSent: Boolean)

    fun run(sendZero: () -> Boolean, sendAuto: () -> Boolean, disconnect: () -> Unit): Result {
        try {
            val zero = runCatching(sendZero).getOrDefault(false)
            // Still request auto when publishing zero failed; neither result proves robot execution.
            val auto = runCatching(sendAuto).getOrDefault(false)
            return Result(zero, auto)
        } finally {
            disconnect()
        }
    }
}
