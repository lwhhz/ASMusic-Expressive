package com.asmusic.expressive.ui.port

import androidx.compose.runtime.Immutable

/** 导入流程里的单个步骤状态；步骤的文案与顺序由导入来源通过 [ImportFlowUpdate] 描述。 */
enum class ImportStepStateUi {
    Pending,
    Active,
    Done,
    Skipped,
    Failed,
}

/** 通用导入进度页渲染的步骤描述，页面不判断具体导入来源。 */
@Immutable
data class ImportStepUi(
    val id: String,
    val label: String,
    val state: ImportStepStateUi = ImportStepStateUi.Pending,
    val detail: String = "",
)

/** 导入流程向界面推送的一次进度更新；[title]、[steps] 与文案全部由来源贡献者给出。 */
@Immutable
data class ImportFlowUpdate(
    val title: String,
    val steps: List<ImportStepUi> = emptyList(),
    val done: Int = 0,
    val total: Int = 0,
    val detail: String = "",
)

/** 导入流程的终态；界面只按阶段渲染结果说明与恢复动作。 */
enum class ImportFlowPhaseUi {
    Running,
    Completed,
    Empty,
    PermissionRequired,
    Failed,
    Cancelled,
}

/** 导入结束后的通用结果描述：说明文案、可执行的恢复 / 完成动作和可选的新歌单 id。 */
@Immutable
data class ImportFlowResult(
    val phase: ImportFlowPhaseUi,
    val message: String,
    val actionLabel: String? = null,
    val playlistId: String? = null,
    /** 非空时恢复动作改为启动该流程；否则按当前流程与参数重新开始。 */
    val actionFlowId: String? = null,
    /** 恢复动作的参数；空时沿用当前流程参数。 */
    val actionArguments: Map<String, String> = emptyMap(),
    /** 匹配型导入的分类结果；非空时界面进入结果确认阶段。 */
    val result: ImportResultUi? = null,
    /** 输入链接相关的问题：非空时返回输入阶段并把错误显示在输入框下方，保留已输入文本。 */
    val inputError: String? = null,
)

/** 导入流程标识：注册表贡献者与宿主处理器共同使用，界面不解析这些值。 */
object ImportFlowIds {
    const val FOLDER_PLAYLIST: String = "folder-playlist"
    const val FOLDER_RESCAN: String = "folder-rescan"
    const val FOLDER_REAUTH: String = "folder-reauthorize"
    const val FOLDER_ADAPT: String = "folder-adapt"
    const val PLAYLIST_LINK_IMPORT: String = "playlist-link-import"
    const val PLAYLIST_LINK_REMATCH: String = "playlist-link-rematch"
}

/** 导入流程参数键：由来源贡献者与宿主处理器共同约定，界面只透传。 */
object ImportFlowArguments {
    const val PLAYLIST_ID: String = "playlistId"
    const val INPUT_TEXT: String = "inputText"
}

/** 一次导入 / 重扫请求：流程 id 与来源自定义参数；参数不参与界面判断。 */
@Immutable
data class ImportFlowRequest(
    val flowId: String,
    val arguments: Map<String, String> = emptyMap(),
)

/**
 * 通用导入流程端口：宿主按 [ImportFlowRequest.flowId] 执行目录选择、扫描、重扫、导入等流程，
 * 通过 [onUpdate] 汇报步骤与数量，并在完成 / 空结果 / 权限失败 / 失败 / 取消时返回结果。
 */
fun interface ImportFlowPort {
    suspend fun runImportFlow(
        request: ImportFlowRequest,
        onUpdate: (ImportFlowUpdate) -> Unit,
    ): ImportFlowResult

    companion object {
        val Unsupported: ImportFlowPort =
            ImportFlowPort { _, _ ->
                ImportFlowResult(
                    phase = ImportFlowPhaseUi.Failed,
                    message = "当前版本不支持此导入方式",
                    actionLabel = null,
                )
            }
    }
}
