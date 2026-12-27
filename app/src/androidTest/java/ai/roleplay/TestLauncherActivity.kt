package ai.roleplay

import android.app.Activity
import android.content.ComponentName
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/**
 * 自动化测试包的可见入口（用户要求不隐藏，便于手动清理）。
 * 「运行自测」= am instrument 全量真机自测（真实模型调用/编辑语义/错误统计），
 * 结果输出到 logcat（DeviceSelfTest 标签），由开发侧读取。
 */
class TestLauncherActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (16 * resources.displayMetrics.density).toInt()

        val title = TextView(this).apply {
            text = "RoleplayAI 自动化自测包"
            textSize = 18f
            setTypeface(typeface, Typeface.BOLD)
        }
        val desc = TextView(this).apply {
            text = "这个包没有正式功能，仅承载真机自测代码，可随时在系统设置里卸载，" +
                "不影响主应用「RoleplayAI」。\n\n点「运行自测」会执行：真实模型流式调用、" +
                "Room 编辑/分支语义（T1/T6）、错误统计读写。结果写入 logcat（标签 DeviceSelfTest）。" +
                "运行约需 10–60 秒，取决于供应商响应速度。"
            textSize = 14f
        }
        val status = TextView(this).apply {
            text = "尚未运行。"
            textSize = 13f
        }
        val run = Button(this).apply {
            text = "运行自测"
            setOnClickListener {
                status.text = "已触发，运行中…结果看 logcat（DeviceSelfTest）。"
                // 与 adb shell am instrument 等价
                startInstrumentation(
                    ComponentName(packageName, "androidx.test.runner.AndroidJUnitRunner"),
                    null,
                    null,
                )
            }
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(pad, pad * 2, pad, pad)
            addView(title)
            addView(desc)
            addView(run, LinearLayout.LayoutParams(-2, -2).apply { topMargin = pad })
            addView(status)
        }
        setContentView(root)
    }
}