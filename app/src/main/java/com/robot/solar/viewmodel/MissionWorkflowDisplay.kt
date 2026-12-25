package com.robot.solar.viewmodel

object MissionWorkflowDisplay {
    fun step(value: String?): String? = when (value) {
        "GARAGE_OUT" -> "正在出库"
        "GARAGE_LOCALIZE" -> "正在初始化出库定位"
        "COVERAGE" -> "正在覆盖清扫"
        "POINT_TO_POINT" -> "正在前往目标点"
        "TO_GARAGE" -> "正在返回车库门前"
        "GARAGE_IN" -> "正在对齐并进入车库"
        "WAIT_FOR_CHARGE" -> "车库充电中（等待电量达标）"
        "TO_RESUME" -> "正在返回断点恢复任务"
        null, "" -> null
        else -> "正在执行设备流程"
    }

    fun task(value: String?): String = when (value) {
        "coverage" -> "覆盖清扫"
        "point_to_point" -> "点到点移动"
        "return_to_charge" -> "主动回充"
        "replan" -> "路径重规划（不移动车辆）"
        "none", "" -> "暂无任务"
        else -> "任务类型待确认"
    }

    fun error(code: Int?, garageError: String?): String? = when (garageError) {
        "dock_failed" -> "进库或对接失败"
        "charge_timeout" -> "充电超时"
        "not_resumable" -> "挂起的根任务无法恢复"
        "garage_not_configured" -> "设备未配置或未启用车库"
        else -> when (code) {
            null, 0 -> null
            1 -> "目标参数无效"
            2 -> "路径规划失败"
            3 -> "任务执行失败"
            4 -> "任务超时"
            5 -> "任务已取消"
            7 -> "安全停止"
            8 -> "进库或对接失败"
            9 -> "充电超时"
            10 -> "挂起的根任务无法恢复"
            11 -> "设备未配置或未启用车库"
            255 -> "设备内部错误"
            else -> "设备报告故障（$code）"
        }
    }

    fun chassis(connected: Boolean?, fault: Int?): String = when {
        connected == false -> "底盘通信中断，请检查设备"
        fault != null && fault != 0 -> "底盘故障（$fault），请检查设备"
        connected == true && fault == 0 -> "底盘连接正常"
        else -> "底盘状态待确认"
    }
}
