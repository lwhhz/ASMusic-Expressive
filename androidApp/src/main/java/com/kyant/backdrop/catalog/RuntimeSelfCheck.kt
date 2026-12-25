package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.SelfCheckItem
import java.io.File

/**
 * 运行环境快速自检（设置页「一键自检」与「一键修复」共用）：
 * JS 音源脚本、Node 可执行文件、音源文件完整性、Node 解析服务健康、通知权限、后台常驻权限。
 *
 * 从 [MusicBridgeImpl.checkRuntime] 抽出。所有环境探测（脚本列表、文件路径、Node 拉起与
 * 最近错误、权限判断）都通过构造参数注入，便于单测覆盖各失败分支而不触碰真实运行时。
 */
internal class RuntimeSelfCheck(
    private val enabledScripts: () -> List<AppConfig.ScriptRecord>,
    private val nodeExecutable: File,
    private val sourcesDir: File,
    private val ensureNode: () -> Boolean,
    private val nodeLastError: () -> String?,
    private val notificationPermissionGranted: () -> Boolean,
    private val batteryUnrestricted: () -> Boolean,
) {
    fun checkRuntime(): List<SelfCheckItem> {
        // 调用方可能传入全部脚本，这里统一只统计已启用的。
        val enabled = enabledScripts().filter { it.enabled }
        val missing =
            enabled.count { script ->
                val safe = script.id.replace(SCRIPT_ID_UNSAFE, "_")
                !File(sourcesDir, "$safe.js").exists()
            }
        val nodeOk = ensureNode()
        val executableOk = nodeExecutable.exists()
        val notificationOk = notificationPermissionGranted()
        val batteryOk = batteryUnrestricted()
        return listOf(
            SelfCheckItem(
                "JS 音源脚本",
                true,
                if (enabled.isEmpty()) {
                    "未启用（网易云歌曲自动回退官方接口）"
                } else {
                    "${enabled.size} 个已启用 · ${enabled.joinToString { it.name }}"
                },
            ),
            SelfCheckItem(
                "Node 可执行文件",
                executableOk,
                if (executableOk) "已安装" else "缺少 libnode_exec.so",
            ),
            SelfCheckItem(
                "音源文件",
                missing == 0,
                if (missing == 0) "全部脚本文件可读" else "$missing 个脚本文件缺失，可一键修复",
            ),
            SelfCheckItem(
                "Node 解析服务",
                nodeOk,
                if (nodeOk) "健康检查通过" else (nodeLastError() ?: "未启动或端口 32123 无响应"),
            ),
            SelfCheckItem(
                "通知权限",
                notificationOk,
                if (notificationOk) "系统媒体控制可用" else "通知被关闭，媒体控制可能不可见",
            ),
            SelfCheckItem(
                "后台常驻权限",
                batteryOk,
                if (batteryOk) "完全允许后台行为" else "建议设为无限制，避免解析服务被回收",
            ),
        )
    }

    private companion object {
        /** 与落盘脚本文件名的清洗规则保持一致（见 ScriptRepository）。 */
        val SCRIPT_ID_UNSAFE = Regex("[^A-Za-z0-9_-]")
    }
}
