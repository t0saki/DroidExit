package io.github.t0saki.droidexit.keepalive

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings

object BatteryOptimizationHelper {

    data class OemGuide(
        val brand: String,
        val steps: String
    )

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        return try {
            val powerManager = context.applicationContext.getSystemService(PowerManager::class.java)
            powerManager?.isIgnoringBatteryOptimizations(context.packageName) == true
        } catch (_: Throwable) {
            false
        }
    }

    @SuppressLint("BatteryLife")
    fun buildIgnoreBatteryOptimizationsIntent(context: Context): Intent {
        val packageUri = Uri.parse("package:${context.packageName}")
        val requestIntent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = packageUri
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        val pm = context.packageManager
        if (pm != null && requestIntent.resolveActivity(pm) != null) {
            return requestIntent
        }
        return Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
    }

    fun buildAppDetailsIntent(context: Context): Intent {
        return Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
    }

    fun detectOemGuide(): OemGuide {
        val fingerprint = "${Build.MANUFACTURER} ${Build.BRAND}".lowercase()
        return when {
            fingerprint.contains("xiaomi") ||
                fingerprint.contains("redmi") ||
                fingerprint.contains("poco") ||
                fingerprint.contains("blackshark") -> OemGuide(
                brand = "小米 MIUI / 澎湃 HyperOS",
                steps = """
                    1. 长按桌面图标进入「应用信息」→「省电策略」→ 选择「无限制」。
                    2. 在「应用信息」中开启「自启动」（以及后台弹出界面 / 关联启动权限）。
                    3. 打开系统最近任务视图，下拉或长按 DroidExit 卡片点击「锁定」图标。
                    4. 进入「手机管家」→ 右上角设置 →「省电与电池」→ 确保未开启锁屏断网或锁屏清理内存。
                """.trimIndent()
            )

            fingerprint.contains("huawei") ||
                fingerprint.contains("honor") -> OemGuide(
                brand = "华为 EMUI / 鸿蒙 HarmonyOS",
                steps = """
                    1. 进入「设置」→「应用和服务」→「应用启动管理」，找到 DroidExit 并关闭「自动管理」开关。
                    2. 在弹出的手动管理窗口中，同时勾选开启「允许自启动」「允许关联启动」「允许后台活动」。
                    3. 打开多任务界面，将 DroidExit 卡片向下滑动加锁，避免一键清理误杀。
                    4. 进入「设置」→「电池」→「更多电池设置」，开启「休眠时始终保持网络连接」。
                """.trimIndent()
            )

            fingerprint.contains("oppo") ||
                fingerprint.contains("oneplus") ||
                fingerprint.contains("realme") -> OemGuide(
                brand = "OPPO / 一加 / realme (ColorOS)",
                steps = """
                    1. 长按图标进入「应用详情」→「耗电管理」，开启「允许完全后台行为」与「允许应用自启动」。
                    2. 打开最近任务视图，点击 DroidExit 卡片右上角菜单选择「锁定」。
                    3. 进入「设置」→「电池」→「更多设置」，关闭「睡眠待机优化」以免夜间断网。
                """.trimIndent()
            )

            fingerprint.contains("vivo") ||
                fingerprint.contains("iqoo") -> OemGuide(
                brand = "vivo / iQOO (OriginOS / FuntouchOS)",
                steps = """
                    1. 进入「设置」→「电池」→「后台耗电管理」，找到 DroidExit 设为「允许后台高耗电」。
                    2. 进入「应用详情」→「权限」→「权限设置」，开启「自启动」与「关联启动」。
                    3. 打开后台多任务列表，下拉卡片或点击右上角菜单将 DroidExit「加锁」。
                """.trimIndent()
            )

            fingerprint.contains("samsung") -> OemGuide(
                brand = "三星 Samsung (One UI)",
                steps = """
                    1. 长按图标进入「应用信息」→「电池」→ 选择「不受限制」。
                    2. 进入「设置」→「设备维护」→「电池」→「后台使用限制」→ 将 DroidExit 加入「从不休眠的应用」。
                    3. 在最近任务界面点击 DroidExit 顶部应用图标，选择「保持打开」锁定卡片。
                """.trimIndent()
            )

            else -> OemGuide(
                brand = "原生 Android / 通用系统",
                steps = """
                    1. 点击上方按钮将 DroidExit 电池用量设为「无限制 / 忽略电池优化」。
                    2. 在系统设置「应用详情」中允许后台数据流量与不受限后台运行。
                    3. 在最近任务界面锁定 DroidExit 卡片，避免清理后台时被移除。
                    4. 若息屏长时间后出现断流，建议同时开启「Wi-Fi 高性能锁」与「无声音频后台循环」。
                """.trimIndent()
            )
        }
    }
}
