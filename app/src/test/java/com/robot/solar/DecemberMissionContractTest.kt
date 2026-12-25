package com.robot.solar

import com.google.gson.Gson
import com.google.gson.JsonParser
import com.robot.solar.network.mqtt.*
import com.robot.solar.viewmodel.MissionControlPolicy
import com.robot.solar.viewmodel.MissionStatusDisplay
import com.robot.solar.viewmodel.MissionWorkflowDisplay
import org.junit.Assert.*
import org.junit.Test

class DecemberMissionContractTest {
    @Test fun missingGarageMessageIsScopedToReturnToChargeRequest() {
        assertEquals("设备未配置车库参数（MISSION_INVALID_REQUEST）",
            com.robot.solar.viewmodel.MissionCommandErrorDisplay.text("MISSION_INVALID_REQUEST", true))
        assertEquals("任务请求参数无效（MISSION_INVALID_REQUEST）",
            com.robot.solar.viewmodel.MissionCommandErrorDisplay.text("MISSION_INVALID_REQUEST", false))
    }
    private val pose = CoverageStart(1, 0, 0, 0, 0, 2)
    private fun coverage() = CoverageCommandParams(1, 0, true, targetBlockIds = listOf(2, 1))
    private fun rejected(block: () -> Unit) {
        try { block(); fail("invalid payload accepted") } catch (_: IllegalArgumentException) { }
    }

    @Test fun replanUsesStartAndOmitsGarageFieldPreservingTargetOrder() {
        val params = MissionTaskContract.coverage("replan", coverage())
        val command = CommandPayloadFactory.create("1.0", "id", "crawler_00000001", "crawler",
            "2026-12-24T00:00:00.000Z", "start", params)
        val json = JsonParser.parseString(command.payload).asJsonObject
        assertEquals("start", json["cmd"].asString)
        val body = json["params"].asJsonObject
        assertEquals(setOf("taskKind", "coverage"), body.keySet())
        assertEquals("replan", body["taskKind"].asString)
        val cov = body["coverage"].asJsonObject
        assertFalse(cov.has("startInGarage"))
        assertEquals("[2,1]", cov["targetBlockIds"].toString())
        rejected { MissionTaskContract.coverage("replan", coverage().copy(startInGarage = false)) }
        rejected { MissionTaskContract.coverage("replan", coverage().copy(startInGarage = true)) }
    }

    @Test fun coverageValidatesRangesDuplicatesAndAnyProvidedPose() {
        listOf(0L, -1L, 4294967296L).forEach { id ->
            rejected { MissionTaskContract.coverage("coverage", coverage().copy(mapId = id)) }
        }
        listOf(-1L, 4294967296L).forEach { version ->
            rejected { MissionTaskContract.coverage("coverage", coverage().copy(mapVersion = version)) }
        }
        for (ids in listOf(emptyList(), listOf(1L, 1L), listOf(0L), listOf(4294967296L))) {
            rejected { MissionTaskContract.coverage("coverage", coverage().copy(targetBlockIds = ids)) }
        }
        rejected { MissionTaskContract.coverage("coverage", coverage().copy(start = pose.copy(heading = 4))) }
        rejected { MissionTaskContract.coverage("coverage", coverage().copy(useCurrentPose = false)) }
        MissionTaskContract.coverage("coverage", coverage().copy(useCurrentPose = false, start = pose))
        MissionTaskContract.coverage("coverage", coverage().copy(useCurrentPose = false, startInGarage = true))
    }

    @Test fun pointToPointAndRechargeHaveStrictTaskBodies() {
        val point = PointToPointCommandParams(1, 1, true, pose, true, allowedBlockIds = listOf(1, 2))
        val json = Gson().toJsonTree(MissionTaskContract.pointToPoint(point)).asJsonObject
        assertEquals(setOf("taskKind", "pointToPoint"), json.keySet())
        assertEquals("point_to_point", json["taskKind"].asString)
        assertTrue(json["pointToPoint"].asJsonObject["requireGoalHeading"].asBoolean)
        rejected { MissionTaskContract.pointToPoint(point.copy(allowedBlockIds = listOf(1, 1))) }
        rejected { MissionTaskContract.pointToPoint(point.copy(goal = pose.copy(blockId = 0))) }
        assertEquals(mapOf("taskKind" to "return_to_charge"), MissionTaskContract.returnToCharge())
    }

    @Test fun replanGateRequiresIdleAutoSafeAndNoPendingCommand() {
        fun allowed(state: MissionState, pending: Boolean = false) = MissionControlPolicy.compute(
            true, true, state, false, false, false, pending, false).canReplan
        val idle = MissionState(operationalMode = "auto", safetyState = "normal", orchestrationState = "idle")
        for (state in listOf("idle", "succeeded", "failed", "canceled")) assertTrue(allowed(idle.copy(orchestrationState = state)))
        for (state in listOf("running", "running_child", "paused_by_user", "unknown", null)) assertFalse(allowed(idle.copy(orchestrationState = state)))
        assertFalse(allowed(idle.copy(operationalMode = "manual")))
        assertFalse(allowed(idle.copy(safetyState = "estop")))
        assertFalse(allowed(idle, true))
    }

    @Test fun newStatusFieldsUnknownKeysAndGarageErrorsAreHandled() {
        for (code in 8..11) {
            val parsed = StatusMessageParser.parse("""{"version":"1.0","rootTaskKind":"return_to_charge",
                "fcuConnected":false,"fcuFaultCode":42,"workflowStep":"GARAGE_IN","interruptible":false,
                "garageError":"dock_failed","errorCode":$code,"futureField":{"value":1}}""").message
            assertEquals("return_to_charge", parsed.rootTaskKind)
            assertEquals(false, parsed.fcuConnected)
            assertEquals(42, parsed.fcuFaultCode)
            assertEquals("GARAGE_IN", parsed.workflowStep)
            assertEquals(false, parsed.interruptible)
            assertEquals("dock_failed", parsed.garageError)
            assertNotNull(MissionWorkflowDisplay.error(code, null))
        }
        assertNull(MissionState(rootMissionId = "root").rootTaskKind)
        assertTrue(MissionStatusDisplay.text("succeeded", "normal", false, false,
            orchestrationState = "succeeded", rootTaskKind = "replan").startsWith("重规划完成"))
        assertEquals("车库充电中（等待电量达标）", MissionWorkflowDisplay.step("WAIT_FOR_CHARGE"))
        assertTrue(MissionWorkflowDisplay.chassis(false, 0).contains("中断"))
    }
}
