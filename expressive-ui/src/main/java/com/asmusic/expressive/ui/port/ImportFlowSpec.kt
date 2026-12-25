package com.asmusic.expressive.ui.port

import androidx.compose.runtime.Immutable

/** 通用导入页当前展示的阶段；页面只按阶段渲染，不区分具体导入来源。 */
enum class ImportStageUi {
    Input,
    Progress,
    Result,
}

/** 输入阶段的文本项与按钮描述，页面只负责渲染。 */
@Immutable
data class ImportInputSpecUi(
    val description: String = "",
    val label: String = "歌单链接或分享文案",
    val placeholder: String = "粘贴歌单分享链接或包含链接的分享文案",
    val submitLabel: String = "解析并匹配",
    val emptyInputMessage: String = "请先粘贴歌单分享链接",
    val inputArgumentKey: String = ImportFlowArguments.INPUT_TEXT,
)

/** 结果页分区、标题与保存按钮的通用描述。 */
@Immutable
data class ImportResultSpecUi(
    val titleLabel: String = "歌单名称",
    val matchedTitle: String = "已匹配",
    val lowConfidenceTitle: String = "低信度跳过",
    val unmatchedTitle: String = "未匹配",
    val saveLabel: String = "创建歌单",
    val savingLabel: String = "正在创建歌单…",
    val editInputLabel: String = "修改链接",
    val emptyMatchedMessage: String = "没有匹配到可播放的歌曲，无法创建空歌单",
    val noTitleMessage: String = "歌单名称不能为空",
    val savedTitle: String = "导入完成",
    val doneLabel: String = "完成",
)

/** 通用导入流程的界面规格：为空时沿用纯进度流程。 */
@Immutable
data class ImportFlowSpec(
    val title: String = "导入",
    val input: ImportInputSpecUi? = null,
    val result: ImportResultSpecUi = ImportResultSpecUi(),
)

/** 输入阶段实时识别结果：页面只展示平台名与歌单标题，无法识别时显示未识别链接。 */
@Immutable
data class ImportInputRecognitionUi(
    val recognized: Boolean = false,
    val platformName: String = "",
    val playlistTitle: String = "",
    val error: String = "",
) {
    val displayText: String
        get() {
            if (recognized) {
                val parts =
                    buildList {
                        platformName.trim().takeIf { it.isNotEmpty() }?.let(::add)
                        playlistTitle.trim().takeIf { it.isNotEmpty() }?.let { add("《$it》") }
                    }
                if (parts.isNotEmpty()) return "已识别：" + parts.joinToString(" · ")
            }
            return error.trim().ifEmpty { "未识别链接" }
        }
}

/** 匹配结果中的单首条目；[detail] 为来源给出的匹配 / 跳过原因说明。 */
@Immutable
data class ImportResultItemUi(
    val title: String,
    val artist: String = "",
    val detail: String = "",
)

/** 一次匹配结束后的分类结果与待保存标识。 */
@Immutable
data class ImportResultUi(
    val token: String = "",
    val suggestedTitle: String = "",
    val matched: List<ImportResultItemUi> = emptyList(),
    val lowConfidence: List<ImportResultItemUi> = emptyList(),
    val unmatched: List<ImportResultItemUi> = emptyList(),
    val note: String = "",
)

/** 保存结果页确认后的导入结果（含用户修改后的歌单标题）。 */
@Immutable
data class ImportSaveRequestUi(
    val flowId: String,
    val arguments: Map<String, String> = emptyMap(),
    val resultToken: String = "",
    val playlistTitle: String,
)

/**
 * 可交互导入流程的额外端口能力：提供界面规格、输入阶段实时识别与结果确认后的保存。
 * 宿主可在实现 [ImportFlowPort] 的同时实现本接口；未实现时按纯进度流程运行。
 */
interface InteractiveImportFlowPort {
    fun flowSpecFor(request: ImportFlowRequest): ImportFlowSpec? = null

    suspend fun inspectInput(
        request: ImportFlowRequest,
        text: String,
    ): ImportInputRecognitionUi = ImportInputRecognitionUi()

    suspend fun saveImportResult(request: ImportSaveRequestUi): ImportFlowResult =
        ImportFlowResult(
            phase = ImportFlowPhaseUi.Failed,
            message = "当前版本不支持保存导入结果",
            actionLabel = null,
        )
}
