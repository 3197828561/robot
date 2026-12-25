package com.robot.solar.ui.main

import android.app.Activity
import android.text.InputType
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.robot.solar.network.mqtt.CoverageStart
import com.robot.solar.network.mqtt.MissionTaskContract
import com.robot.solar.network.mqtt.PointToPointCommandParams

object PointTaskDialog {
    fun show(activity: Activity, mapId: Long, mapVersion: Long, submit: (PointToPointCommandParams) -> Boolean) {
        val form = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            val padding = (20 * resources.displayMetrics.density).toInt()
            setPadding(padding, padding, padding, padding)
        }
        fun checkbox(label: String, checked: Boolean = false) = MaterialCheckBox(activity).apply {
            text = label
            isChecked = checked
            form.addView(this)
        }
        fun field(parent: LinearLayout, label: String, numeric: Boolean = true): TextInputEditText {
            val wrapper = TextInputLayout(activity).apply { hint = label }
            val input = TextInputEditText(activity).apply {
                inputType = if (numeric) InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED else InputType.TYPE_CLASS_TEXT
            }
            wrapper.addView(input)
            parent.addView(wrapper)
            return input
        }
        fun poseFields(label: String): Pair<LinearLayout, List<TextInputEditText>> {
            val group = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
            form.addView(group)
            val fields = listOf("区域编号", "光伏板行号", "光伏板列号", "板内行号", "板内列号", "朝向（0–3）")
                .map { field(group, label + it) }
            return group to fields
        }
        fun readPose(fields: List<TextInputEditText>): CoverageStart {
            val values = fields.map { it.text.toString().trim() }
            return CoverageStart(values[0].toLong(), values[1].toInt(), values[2].toInt(),
                values[3].toInt(), values[4].toInt(), values[5].toInt()).also(MissionTaskContract::validatePose)
        }
        form.addView(TextView(activity).apply { text = "地图 $mapId · 版本 $mapVersion\n前往目标点，不执行清扫。请按当前地图填写位置。" })
        val current = checkbox("使用当前位置作为起点", true)
        val garage = checkbox("从车库启动")
        val (startGroup, startFields) = poseFields("起点")
        val (_, goalFields) = poseFields("目标")
        val requireHeading = checkbox("到达后调整为目标朝向")
        val allowed = field(form, "允许通行区域（逗号分隔，留空不限）", false)
        fun update() { startGroup.visibility = if (current.isChecked || garage.isChecked) View.GONE else View.VISIBLE }
        current.setOnCheckedChangeListener { _, checked -> if (checked) garage.isChecked = false; update() }
        garage.setOnCheckedChangeListener { _, checked -> if (checked) current.isChecked = false; update() }
        update()
        val dialog = MaterialAlertDialogBuilder(activity).setTitle("前往目标点")
            .setView(ScrollView(activity).apply { addView(form) })
            .setNegativeButton("取消", null).setPositiveButton("开始移动", null).create()
        dialog.setOnShowListener {
            dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener {
                try {
                    val params = PointToPointCommandParams(mapId, mapVersion, current.isChecked, readPose(goalFields),
                        requireHeading.isChecked, garage.isChecked,
                        if (current.isChecked || garage.isChecked) null else readPose(startFields),
                        allowed.text.toString().trim().takeIf { it.isNotEmpty() }?.replace('，', ',')?.split(',')?.map { it.trim().toLong() })
                    MissionTaskContract.pointToPoint(params)
                    if (submit(params)) dialog.dismiss()
                } catch (_: NumberFormatException) {
                    Toast.makeText(activity, "请完整填写位置整数值，通行区域用逗号分隔", Toast.LENGTH_LONG).show()
                } catch (error: IllegalArgumentException) {
                    Toast.makeText(activity, error.message ?: "目标参数无效", Toast.LENGTH_LONG).show()
                }
            }
        }
        dialog.show()
    }
}
