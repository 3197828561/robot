package com.robot.solar.ui.parameters

import android.os.Bundle
import android.view.View
import android.graphics.Color
import android.widget.*
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputLayout
import com.google.android.material.textfield.TextInputEditText
import com.robot.solar.network.mqtt.*
import com.robot.solar.viewmodel.ParameterViewModel
import com.robot.solar.ui.common.applySystemBarPadding

class ParameterActivity : AppCompatActivity() {
    private val model: ParameterViewModel by viewModels()
    private data class Editor(val spec: ManagedParameter, val checked: MaterialCheckBox, val input: TextInputEditText)
    private val editors = mutableListOf<Editor>()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (16 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
        }
        val scroll = ScrollView(this).apply { addView(form) }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        }
        setContentView(root)
        root.applySystemBarPadding()
        fun button(label: String) = MaterialButton(this).apply { text = label; form.addView(this) }
        button("返回设备控制").setOnClickListener { finish() }
        form.addView(TextView(this).apply { text = "设备参数\n勾选需要修改的项目后保存。需要重启的参数会单独提示，请在安全停机后安排重启。"; textSize = 18f })
        val nodes = listOf("/mission_planner", "/vision_detect_node")
        val selector = Spinner(this).apply {
            adapter = ArrayAdapter(this@ParameterActivity, android.R.layout.simple_spinner_dropdown_item, listOf("任务与车库", "视觉检测"))
            form.addView(this)
            setSelection(nodes.indexOf(model.selectedNode).coerceAtLeast(0))
        }
        val query = button("读取配置与运行值")
        val retry = button("重试原请求")
        val summary = TextView(this).apply { textSize = 16f; form.addView(this) }
        val rows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; form.addView(this) }
        val save = MaterialButton(this).apply {
            text = "保存选中参数"
            val margin = (16 * resources.displayMetrics.density).toInt()
            root.addView(this, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(margin, 0, margin, margin) })
        }
        var rendered: ParameterAck? = null
        fun querySelectedNode() {
            val node = nodes[selector.selectedItemPosition]
            model.query(node, ManagedParameters.entries.filter { it.node == node }.map { it.name })
        }
        query.setOnClickListener {
            querySelectedNode()
        }
        selector.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (model.selectNode(nodes[position]) && model.state.value?.ack == null &&
                    model.state.value?.busy != true && model.state.value?.retry != true) querySelectedNode()
            }
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
        retry.setOnClickListener { model.retry() }
        save.setOnClickListener {
            try {
                val updates = editors.filter { it.checked.isChecked }.map {
                    ParameterUpdate(it.spec.node, it.spec.name, it.spec.type, ParameterContract.parseValue(it.spec.type, it.input.text.toString()))
                }
                require(updates.isNotEmpty()) { "请勾选需要修改的项目" }
                MaterialAlertDialogBuilder(this).setTitle("保存设备参数")
                    .setMessage("将修改选中的 " + updates.size + " 个参数。请确认参数适合当前设备和现场条件。")
                    .setNegativeButton("取消", null).setPositiveButton("保存") { _, _ -> model.update(updates) }.show()
            } catch (error: Exception) {
                Toast.makeText(this, error.message ?: "参数格式无效", Toast.LENGTH_LONG).show()
            }
        }
        model.state.observe(this) { state ->
            summary.text = state.message
            query.isEnabled = !state.busy
            query.text = if (state.retry) "重新读取当前值" else "读取配置与运行值"
            selector.isEnabled = !state.busy && !state.retry
            retry.isEnabled = state.retry && !state.busy
            save.isEnabled = model.canConfigure && !state.busy && !state.retry && editors.isNotEmpty()
            val ack = state.ack
            if (ack == null && rendered != null) {
                rendered = null
                rows.removeAllViews()
                editors.clear()
            }
            if (ack != null && ack !== rendered) {
                rendered = ack
                rows.removeAllViews()
                editors.clear()
                val values = ack.parameters ?: ack.results.orEmpty()
                for (value in values) {
                    val spec = ManagedParameters.entries.find { it.node == model.selectedNode && it.node == value.nodeName && it.name == value.parameterName } ?: continue
                    val status = value.applyStatus ?: value.status
                    val failure = status !in setOf("APPLIED", "PENDING_RESTART")
                    rows.addView(TextView(this).apply {
                        text = spec.label + "\n" + spec.name + " · " + spec.range + "\n" +
                            ParameterContract.statusText(status) + "\n生效方式：" +
                            (if (spec.policy == "restart") "保存后需重启" else "立即生效") + "\n" +
                            (if (value.configuredValue != null) "配置值 " + value.configuredValue else "提交值 " + value.requestedValue) +
                            " · 运行值 " + (if (value.runtimeValueValid == true) value.runtimeValue.toString() else "暂不可读") +
                            listOfNotNull(value.error?.takeIf { it.isNotBlank() }, value.message?.takeIf { it.isNotBlank() }).joinToString("\n", prefix = "\n")
                        if (failure) setTextColor(Color.rgb(180, 30, 30))
                        setPadding(0, 24, 0, 8)
                    })
                    val checked = MaterialCheckBox(this).apply {
                        text = "修改此参数"
                        contentDescription = "修改" + spec.label
                        tag = "select:" + spec.name
                        isEnabled = model.canConfigure
                        rows.addView(this)
                    }
                    val wrapper = TextInputLayout(this).apply { hint = "新值（" + spec.type + "）" }
                    val input = TextInputEditText(this).apply {
                        tag = spec.name
                        isEnabled = model.canConfigure
                        val initial = value.configuredValue ?: value.requestedValue
                        setText(if (spec.type == "string" && initial?.isJsonPrimitive == true) initial.asString else initial?.toString().orEmpty())
                    }
                    wrapper.addView(input)
                    rows.addView(wrapper)
                    editors += Editor(spec, checked, input)
                }
                if (!ack.unknownParameters.isNullOrEmpty()) rows.addView(TextView(this).apply {
                    text = "设备不支持以下参数\n" + ack.unknownParameters.joinToString("、")
                    setTextColor(Color.rgb(180, 30, 30))
                })
                if (values.isEmpty()) rows.addView(TextView(this).apply { text = ack.message ?: "设备没有返回参数，请检查节点是否运行" })
                save.isEnabled = model.canConfigure && !state.busy && !state.retry && editors.isNotEmpty()
            }
            for (editor in editors) {
                editor.checked.isEnabled = model.canConfigure && !state.busy && !state.retry
                editor.input.isEnabled = model.canConfigure && !state.busy && !state.retry
            }
        }
    }
}
