package com.robot.solar.network.mqtt

data class ManagedParameter(val node: String, val name: String, val type: String, val range: String, val policy: String, val label: String)

object ManagedParameters {
    val entries = listOf(
        ManagedParameter("/mission_planner", "travel_speed_mps", "double", "[0.01, 2.0]", "immediate", "自动巡航行驶线速度（m/s）"),
        ManagedParameter("/mission_planner", "approach_speed_mps", "double", "[0.01, 1.0]", "immediate", "接近目标/微调阶段速度（m/s）"),
        ManagedParameter("/mission_planner", "heading_correction_enabled", "bool", "true / false", "immediate", "是否启用视觉航向闭环纠偏"),
        ManagedParameter("/mission_planner", "heading_correction_gain", "double", "[0.0, 10.0]", "immediate", "航向纠偏增益"),
        ManagedParameter("/mission_planner", "max_heading_correction_radps", "double", "[0.0, 3.0]", "immediate", "航向纠偏最大角速度（rad/s）"),
        ManagedParameter("/mission_planner", "planning_search_effort", "string", "fast / balanced / quality", "immediate", "Coverage 规划搜索档位（新建任务生效）"),
        ManagedParameter("/mission_planner", "overlap_ratio", "double", "[0.0, 0.9]", "immediate", "清扫路径重叠率"),
        ManagedParameter("/mission_planner", "cleaning_width_cm", "double", "[1.0, 300.0]", "immediate", "有效清扫宽度（cm）"),
        ManagedParameter("/mission_planner", "enable_tail_coverage", "bool", "true / false", "immediate", "是否启用尾部补扫"),
        ManagedParameter("/mission_planner", "garage.speed_mps", "double", ">= 0.01", "immediate", "进出车库速度（m/s）"),
        ManagedParameter("/mission_planner", "garage.alignment_tolerance_m", "double", ">= 0.001", "immediate", "车库对齐横向偏移容差（m）"),
        ManagedParameter("/mission_planner", "garage.alignment_backoff_m", "double", ">= 0.0", "immediate", "车库对齐失败后退重试距离（m）"),
        ManagedParameter("/mission_planner", "garage.inbound_exit_distance_m", "double", ">= 0.0", "immediate", "进库脱离判定距离（m）"),
        ManagedParameter("/mission_planner", "garage.outbound_exit_distance_m", "double", ">= 0.0", "immediate", "出库直行离开距离（m，启用出库/自动回充时需 `> 0`）"),
        ManagedParameter("/mission_planner", "garage.enabled", "bool", "true / false", "restart", "是否启用车库模式"),
        ManagedParameter("/mission_planner", "garage.return_on_finish", "bool", "true / false", "restart", "清扫完成后是否自动回库"),
        ManagedParameter("/mission_planner", "garage.charge_target_percent", "double", "[0.0, 100.0]", "restart", "回充目标电量百分比"),
        ManagedParameter("/mission_planner", "auto_recharge_enabled", "bool", "true / false", "restart", "是否启用低电自动插队回充"),
        ManagedParameter("/mission_planner", "battery_threshold_percent", "double", "[5.0, 50.0]", "restart", "触发低电回充阈值（%）"),
        ManagedParameter("/mission_planner", "battery_resume_percent", "double", "[50.0, 100.0]", "restart", "回充完成后允许续扫阈值（%）"),
        ManagedParameter("/vision_detect_node", "clahe_clip_limit", "double", "[0.5, 10.0]", "immediate", "图像对比度增强限幅"),
        ManagedParameter("/vision_detect_node", "hough_threshold", "integer", "[5, 300]", "immediate", "霍夫直线检测阈值"),
        ManagedParameter("/vision_detect_node", "ct_contrast_min", "double", "[1.0, 200.0]", "immediate", "细线对比度下限"),
        ManagedParameter("/vision_detect_node", "cell_edge_contrast_thresh", "double", "[1.0, 200.0]", "immediate", "光伏板边缘亮带对比度阈值"),
        ManagedParameter("/vision_detect_node", "cell_edge_abs_bright", "double", "[20.0, 255.0]", "immediate", "边缘绝对亮度阈值"),
        ManagedParameter("/vision_detect_node", "publish_debug_image", "bool", "true / false", "immediate", "是否发布视觉调试图（降负载可关）"),
        ManagedParameter("/vision_detect_node", "motion_gate_threshold", "double", "[0.0, 100.0]", "immediate", "运动门限阈值")
    )
}
