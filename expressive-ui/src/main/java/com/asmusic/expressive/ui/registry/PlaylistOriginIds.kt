package com.asmusic.expressive.ui.registry

/**
 * 歌单来源标识常量：与宿主 `LocalPlaylistOrigin` 及在线来源映射使用的字符串保持一致。
 * 通用界面不判断这些值，只把它们交给注册表里对应的来源能力贡献者。
 */
object PlaylistOriginIds {
    /** 在线平台歌单（网易云等）。 */
    const val ONLINE: String = "online"

    /** 用户手动新建的本地歌单。 */
    const val MANUAL: String = "manual"

    /** 从设备文件夹创建的本地歌单。 */
    const val FOLDER: String = "folder"

    /** 从链接或文件导入的本地歌单。 */
    const val IMPORTED: String = "imported"
}
