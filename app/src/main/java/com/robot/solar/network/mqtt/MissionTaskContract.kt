package com.robot.solar.network.mqtt

/** Typed command construction: only protocol keys are serialized. */
object MissionTaskContract {
    private const val UINT32_MAX = 4_294_967_295L

    fun validatePose(pose: CoverageStart) {
        require(pose.blockId in 1..UINT32_MAX) { "区域编号超出范围" }
        require(pose.heading in 0..3) { "朝向必须为 0–3" }
    }

    private fun validateMap(mapId: Long, mapVersion: Long) {
        require(mapId in 1..UINT32_MAX && mapVersion in 0..UINT32_MAX) { "地图编号或版本超出范围" }
    }

    private fun validateIds(ids: List<Long>) {
        require(ids.all { it in 1..UINT32_MAX } && ids.distinct().size == ids.size) { "区域编号必须为正整数且不能重复" }
    }

    fun coverage(taskKind: String, coverage: CoverageCommandParams): Map<String, Any> {
        require(taskKind in setOf("coverage", "replan")) { "不支持的任务类型" }
        require(taskKind != "replan" || coverage.startInGarage == null) { "重规划禁止携带从车库启动字段" }
        validateMap(coverage.mapId, coverage.mapVersion)
        require(coverage.targetBlockIds.isNotEmpty()) { "至少选择一个目标区域" }
        validateIds(coverage.targetBlockIds)
        coverage.start?.let(::validatePose)
        require(coverage.useCurrentPose || coverage.startInGarage == true || coverage.start != null) { "请填写起点" }
        return mapOf("taskKind" to taskKind, "coverage" to coverage)
    }

    fun pointToPoint(params: PointToPointCommandParams): Map<String, Any> {
        validateMap(params.mapId, params.mapVersion)
        validatePose(params.goal)
        params.start?.let(::validatePose)
        require(params.useCurrentPose || params.startInGarage || params.start != null) { "请填写起点" }
        params.allowedBlockIds?.let(::validateIds)
        return mapOf("taskKind" to "point_to_point", "pointToPoint" to params)
    }

    fun returnToCharge(): Map<String, Any> = mapOf("taskKind" to "return_to_charge")
}

data class PointToPointCommandParams(
    val mapId: Long,
    val mapVersion: Long,
    val useCurrentPose: Boolean,
    val goal: CoverageStart,
    val requireGoalHeading: Boolean,
    val startInGarage: Boolean = false,
    val start: CoverageStart? = null,
    val allowedBlockIds: List<Long>? = null
)
