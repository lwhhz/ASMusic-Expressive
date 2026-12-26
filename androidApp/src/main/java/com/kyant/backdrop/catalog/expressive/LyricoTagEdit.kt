package com.kyant.backdrop.catalog.expressive

import android.content.ClipData
import android.content.Intent
import android.net.Uri

/**
 * Lyrico 外部标签编辑协议（https://replica0110.github.io/Lyrico/guide/external-edit.html）：
 * 显式包名 + `EDIT_TAG` action，传入原始音频 content URI，同时授予读写 URI 权限；
 * 返回 `RESULT_OK` 表示已保存并携带原始音频 URI，`RESULT_CANCELLED` 表示未保存退出。
 */
internal object LyricoContract {
    const val ACTION_EDIT_TAG: String = "com.lonx.lyrico.action.EDIT_TAG"
    const val PACKAGE_RELEASE: String = "com.lonx.lyrico"
    const val PACKAGE_DEBUG: String = "com.lonx.lyrico.debug"

    fun buildEditIntent(
        audioUri: Uri,
        debugPackage: Boolean = false,
    ): Intent =
        Intent(ACTION_EDIT_TAG).apply {
            setPackage(if (debugPackage) PACKAGE_DEBUG else PACKAGE_RELEASE)
            setDataAndType(audioUri, "audio/*")
            clipData = ClipData.newRawUri("audio", audioUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
}

/** 外部编辑器返回结果；[Saved.returnedUri] 为 Lyrico 回传的原始音频 URI。 */
sealed interface LyricoEditOutcome {
    data class Saved(
        val returnedUri: String?,
    ) : LyricoEditOutcome

    data object Cancelled : LyricoEditOutcome

    data object NotInstalled : LyricoEditOutcome

    data class Failed(
        val message: String,
    ) : LyricoEditOutcome
}

/**
 * 宿主提供的能力：申请 MediaStore / 旧系统写授权并调起 Lyrico。
 * 由 Activity 实现（依赖 ActivityResult 注册与系统弹窗），适配器只编排业务顺序。
 */
interface ExternalTagEditHost {
    fun requestMediaStoreWrite(
        uri: Uri,
        onResult: (Boolean) -> Unit,
    )

    fun requestRecoverableWrite(
        intentSender: android.content.IntentSender,
        onResult: (Boolean) -> Unit,
    )

    fun requestLegacyWritePermission(onResult: (Boolean) -> Unit)

    /** 对只有读授权的 SAF 文件夹重新选择并授予读写权限；返回该文档是否已可写。 */
    fun requestSafWriteAccess(
        documentUri: String,
        onResult: (Boolean) -> Unit,
    )

    fun launchLyricoEditor(
        uri: Uri,
        onResult: (LyricoEditOutcome) -> Unit,
    )

    companion object {
        val Unsupported: ExternalTagEditHost =
            object : ExternalTagEditHost {
                override fun requestMediaStoreWrite(
                    uri: Uri,
                    onResult: (Boolean) -> Unit,
                ) = onResult(false)

                override fun requestRecoverableWrite(
                    intentSender: android.content.IntentSender,
                    onResult: (Boolean) -> Unit,
                ) = onResult(false)

                override fun requestLegacyWritePermission(onResult: (Boolean) -> Unit) = onResult(false)

                override fun requestSafWriteAccess(
                    documentUri: String,
                    onResult: (Boolean) -> Unit,
                ) = onResult(false)

                override fun launchLyricoEditor(
                    uri: Uri,
                    onResult: (LyricoEditOutcome) -> Unit,
                ) = onResult(LyricoEditOutcome.Failed("当前环境不支持外部标签编辑"))
            }
    }
}
