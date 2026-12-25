package com.kyant.backdrop.catalog

import android.util.Base64
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.PlatformLoginChannel
import com.kyant.backdrop.catalog.appstore.music.QrLoginStatus
import com.kyant.backdrop.catalog.appstore.music.QrPayload
import com.kyant.backdrop.catalog.appstore.music.QrState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * 扫码登录通道实现（M2/T2）。
 *
 * 两个实现：
 *  - [NeteaseQrChannel]：复用既有的网易云直连/代理二维码接口；
 *  - [NodeQrChannel]：走内置 Node 服务（QQ 32124 / 酷狗 32125），
 *    上游协议由 music-api.zip 提供，这里只做 JSON 适配与状态映射。
 *
 * 所有 HTTP 都在 IO 线程、只连 127.0.0.1，超时短（连接 3s / 读 25s），
 * 失败一律降级为 [QrState.Failed]，不会把异常抛到 UI。
 */
internal class NeteaseQrChannel(
    private val bridge: MusicBridgeImpl,
) : PlatformLoginChannel {
    override val platform: MusicPlatform = MusicPlatform.Netease

    override suspend fun createQr(): QrPayload? {
        val key = runCatching { bridge.qrKey() }.getOrNull() ?: return null
        bridge.rememberQrKey(key)
        return QrPayload(key, runCatching { bridge.qrImage(key) }.getOrNull())
    }

    override suspend fun checkQr(key: String): QrLoginStatus {
        val status =
            runCatching { bridge.qrCheck(key) }.getOrNull()
                ?: return QrLoginStatus(QrState.Failed, "网络异常，请重试")
        // 跨模块的 val 不能被智能转换，先取到本地变量。
        val cookie = status.cookie
        return when {
            status.isSuccess && cookie != null -> {
                runCatching { bridge.applyCookie(cookie) }
                QrLoginStatus(QrState.Confirmed, "登录成功", cookie)
            }

            status.isExpired -> {
                QrLoginStatus(QrState.Expired, "二维码已过期，请重新获取")
            }

            status.code == 802 -> {
                QrLoginStatus(QrState.Scanned, "已扫码，请在手机端确认")
            }

            else -> {
                QrLoginStatus(QrState.Waiting, "等待扫码…")
            }
        }
    }

    override fun logout() {
        // 网易云退出走 bridge.logout()，保证缓存与单账号投影一起清理。
    }
}

/** 走内置 Node 服务的平台通道（QQ 音乐 / 酷狗音乐）。 */
internal class NodeQrChannel(
    override val platform: MusicPlatform,
    private val baseUrl: String,
    private val onConfirmed: (MusicPlatform, QrLoginStatus) -> Unit,
    private val onLogout: (MusicPlatform) -> Unit,
    /** 首次使用时按需拉起内置 Node 服务，并等该平台的上游就绪。 */
    private val ensureService: suspend () -> Boolean,
) : PlatformLoginChannel {
    override suspend fun createQr(): QrPayload? {
        // 关键：内置服务平时只在「播放取流」时才会被拉起，登录入口必须自己按需启动，
        // 否则刚开 App 时 127.0.0.1:32124 / 32125 还没有人监听。
        error = null
        if (!runCatching { ensureService() }.getOrDefault(false)) {
            error = "内置音乐服务未能启动（Node 运行时不可用或启动超时）"
            return null
        }
        return createQrInternal()
    }

    @Volatile private var error: String? = null

    override fun lastError(): String? = error

    private suspend fun createQrInternal(): QrPayload? =
        when (platform) {
            MusicPlatform.QQMusic -> createQqQr()
            MusicPlatform.Kugou -> createKugouQr()
            MusicPlatform.Netease, MusicPlatform.Local -> null
        }

    override suspend fun checkQr(key: String): QrLoginStatus {
        val result = checkQrInternal(key)
        // 关键：确认成功后必须回调，否则凭据不落盘、账号集合不更新——
        // 表现就是弹窗说"登录成功"、账号行却还是"未登录"。
        if (result.state == QrState.Confirmed) onConfirmed(platform, result)
        return result
    }

    private suspend fun checkQrInternal(key: String): QrLoginStatus =
        when (platform) {
            MusicPlatform.QQMusic -> checkQqQr(key)
            MusicPlatform.Kugou -> checkKugouQr(key)
            MusicPlatform.Netease -> QrLoginStatus(QrState.Failed, "通道不支持")
            MusicPlatform.Local -> QrLoginStatus(QrState.Failed, "本地平台无需登录")
        }

    override fun logout() = onLogout(platform)

    // ---- QQ 音乐 ----

    private suspend fun createQqQr(): QrPayload? {
        val json = NodeHttp.get(baseUrl + "/user/getQQLoginQr") ?: return null
        val token = json.optString("ptqrtoken")
        val sig = json.optString("qrsig")
        if (token.isBlank() || sig.isBlank()) return null
        val key = JSONObject().put("t", token).put("s", sig).toString()
        return QrPayload(key, decodeDataUrl(json.optString("img")))
    }

    private suspend fun checkQqQr(key: String): QrLoginStatus {
        val payload =
            runCatching { JSONObject(key) }.getOrNull()
                ?: return QrLoginStatus(QrState.Failed, "二维码参数异常")
        val body =
            JSONObject()
                .put("ptqrtoken", payload.optString("t"))
                .put("qrsig", payload.optString("s"))
                .toString()
        val json =
            NodeHttp.postJson(baseUrl + "/user/checkQQLoginQr", body)
                ?: return QrLoginStatus(QrState.Failed, "本地服务无响应")
        val ok = json.optBoolean("isOk", false)
        val refresh = json.optBoolean("refresh", false)
        val message = json.optString("message")
        return when {
            ok -> {
                // /user/getCookie 返回 {data:{cookie,cookieList,cookieObject}}，取 cookie 串即可。
                val cookieJson = NodeHttp.get(baseUrl + "/user/getCookie")
                val credential = cookieJson?.optJSONObject("data")?.optString("cookie").orEmpty()
                val profile = NodeHttp.get(baseUrl + "/asmusic/user")
                QrLoginStatus(
                    state = QrState.Confirmed,
                    message = "登录成功",
                    credential = credential,
                    nickname = profile?.optString("nickname")?.takeIf { it.isNotBlank() } ?: "QQ 音乐用户",
                    avatarUrl = profile?.optString("avatar")?.takeIf { it.isNotBlank() },
                    userId = profile?.optString("uin").orEmpty(),
                )
            }

            refresh || message.contains("失效") -> {
                QrLoginStatus(QrState.Expired, "二维码已失效，请重新获取")
            }

            message.contains("确认") || message.contains("扫描") -> {
                QrLoginStatus(QrState.Scanned, "已扫码，请在手机端确认")
            }

            else -> {
                QrLoginStatus(QrState.Waiting, "等待扫码…")
            }
        }
    }

    // ---- 酷狗音乐 ----

    private suspend fun createKugouQr(): QrPayload? {
        // 上游酷狗服务带 2 分钟响应缓存：不加时间戳会反复拿到同一个旧二维码。
        val json = NodeHttp.get(baseUrl + "/login/qr/key?_t=" + System.currentTimeMillis()) ?: return null
        val data = json.optJSONObject("data") ?: return null
        val key = data.optString("qrcode")
        if (key.isBlank()) return null
        return QrPayload(key, decodeDataUrl(data.optString("qrcode_img")))
    }

    private suspend fun checkKugouQr(key: String): QrLoginStatus {
        val encoded = URLEncoder.encode(key, "UTF-8")
        val json =
            NodeHttp.get(baseUrl + "/login/qr/check?key=" + encoded + "&_t=" + System.currentTimeMillis())
                ?: return QrLoginStatus(QrState.Failed, "本地服务无响应")
        val data = json.optJSONObject("data")
        return when (data?.optInt("status", -1) ?: -1) {
            4 -> {
                val token = data.optString("token")
                val userId = data.optString("userid")
                val credential = "token=" + token + ";userid=" + userId
                // 补资料设 4s 上限：不能因为它把"已确认"状态卡住。
                val profile =
                    withTimeoutOrNull(4_000L) {
                        runCatching { fetchKugouProfile(credential) }.getOrNull()
                    }
                QrLoginStatus(
                    state = QrState.Confirmed,
                    message = "登录成功",
                    credential = credential,
                    nickname = profile?.first ?: "酷狗音乐用户",
                    avatarUrl = profile?.second,
                    userId = userId,
                )
            }

            2 -> {
                QrLoginStatus(QrState.Scanned, "已扫码，请在手机端确认")
            }

            1 -> {
                QrLoginStatus(QrState.Waiting, "等待扫码…")
            }

            0 -> {
                QrLoginStatus(QrState.Expired, "二维码已过期，请重新获取")
            }

            else -> {
                QrLoginStatus(QrState.Waiting, "等待扫码…")
            }
        }
    }

    /** 尽力而为：拿不到昵称/头像不影响登录成功。凭据走 Authorization 头，避免进访问日志。 */
    private suspend fun fetchKugouProfile(credential: String): Pair<String?, String?>? {
        val json =
            NodeHttp.get(
                baseUrl + "/user/detail",
                mapOf("Authorization" to credential),
            ) ?: return null
        val data = json.optJSONObject("data") ?: return null
        val nickname = data.optString("nickname").takeIf { it.isNotBlank() }
        val avatar = data.optString("pic").takeIf { it.isNotBlank() }
        if (nickname == null && avatar == null) return null
        return nickname to avatar
    }

    private fun decodeDataUrl(value: String?): ImageBitmap? {
        if (value.isNullOrBlank()) return null
        val comma = value.indexOf(',')
        if (comma <= 0) return null
        val payload = value.substring(comma + 1)
        if (payload.length > 1_500_000) return null
        val bytes =
            runCatching { Base64.decode(payload, Base64.DEFAULT) }.getOrNull()
                ?: return null
        return RemoteImageDecoder.decode(bytes, 1024)
    }
}

/** 保留 HTTP 状态码的原始响应：业务错误（如酷狗 152 登录失效）需要读非 2xx 响应体。 */
internal data class NodeHttpResponse(
    val code: Int,
    val json: JSONObject?,
)

/** 只连本机 Node 服务的极简 HTTP 客户端。 */
internal object NodeHttp {
    private const val TOKEN_HEADER = "X-ASMusic-Token"
    private val client =
        OkHttpClient
            .Builder()
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .callTimeout(30, TimeUnit.SECONDS)
            .build()

    private fun Request.Builder.authorized(): Request.Builder =
        apply {
            NodeRuntime.touch()
            NodeProcess.authToken?.let { header(TOKEN_HEADER, it) }
        }

    suspend fun getResponse(
        url: String,
        headers: Map<String, String> = emptyMap(),
    ): NodeHttpResponse? =
        withContext(Dispatchers.IO) {
            runCatching {
                val request =
                    Request
                        .Builder()
                        .url(url)
                        .get()
                        .apply { headers.forEach { (name, value) -> header(name, value) } }
                        .authorized()
                        .build()
                client.newCall(request).execute().use { response ->
                    val body = response.body?.string()
                    val json = body?.let { runCatching { JSONObject(it) }.getOrNull() }
                    NodeHttpResponse(response.code, json)
                }
            }.onFailure { Log.w("NodeHttp", "GET failed: " + it.javaClass.simpleName) }.getOrNull()
        }

    suspend fun get(
        url: String,
        headers: Map<String, String> = emptyMap(),
    ): JSONObject? {
        val response = getResponse(url, headers) ?: return null
        if (response.code !in 200..299) return null
        return response.json
    }

    suspend fun getText(url: String): String? =
        withContext(Dispatchers.IO) {
            runCatching {
                client
                    .newCall(
                        Request
                            .Builder()
                            .url(url)
                            .get()
                            .authorized()
                            .build(),
                    ).execute()
                    .use { response ->
                        if (!response.isSuccessful) return@use null
                        response.body?.string()
                    }
            }.getOrNull()
        }

    suspend fun postJson(
        url: String,
        body: String,
    ): JSONObject? =
        withContext(Dispatchers.IO) {
            runCatching {
                val request =
                    Request
                        .Builder()
                        .url(url)
                        .post(body.toRequestBody("application/json; charset=utf-8".toMediaType()))
                        .authorized()
                        .build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use null
                    JSONObject(response.body?.string() ?: return@use null)
                }
            }.onFailure { Log.w("NodeHttp", "POST failed: " + it.javaClass.simpleName) }.getOrNull()
        }
}
