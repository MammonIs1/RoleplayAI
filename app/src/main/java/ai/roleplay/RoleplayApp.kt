package ai.roleplay

import android.app.Application
import ai.roleplay.di.AppContainer

class RoleplayApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        ai.roleplay.ui.theme.ThemeController.load(this)
        container = AppContainer(this)
        installCrashHandler()
    }

    // 批次1：全局崩溃兜底——写本地日志（filesDir/crash.log，供诊断），再交还系统默认处理器（不改变崩溃行为）。
    private fun installCrashHandler() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val stamp = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US)
                    .format(java.util.Date())
                val file = java.io.File(filesDir, "crash.log")
                // 复查 P3：超 256KB 截断重来，防无限膨胀。
                if (file.length() > 256 * 1024) file.writeText("")
                file.appendText(
                    "\n[$stamp] thread=${thread.name}\n${android.util.Log.getStackTraceString(throwable)}\n"
                )
            }
            previous?.uncaughtException(thread, throwable)
        }
    }
}
