// PKCE parameters from ExTV/rikkahub-agent; device flow from openai/codex login/src/device_code_auth.rs.
package me.rerere.rikkahub.data.codex

import android.content.Context
import android.net.Uri
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.response.respondText
import io.ktor.server.response.header
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.*
import me.rerere.ai.provider.providers.openai.CodexHttpFailure
import me.rerere.ai.provider.providers.openai.CodexResponseAPI
import me.rerere.ai.provider.providers.openai.CodexStreamFailure
import me.rerere.ai.provider.providers.openai.extractCodexHttpErrorDetail
import me.rerere.common.http.await
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

class CodexOAuthManager(
    private val context: Context,
    private val scope: CoroutineScope,
    private val client: OkHttpClient,
    private val repository: CodexAccountRepository,
    private val json: Json,
    private val devicePollTimeoutMs: Long = DEFAULT_DEVICE_POLL_TIMEOUT_MS,
) {
    private val mutableStatus = MutableStateFlow<CodexOAuthStatus>(CodexOAuthStatus.Idle)
    val status = mutableStatus.asStateFlow()
    private var job: Job? = null

    private data class HttpResult(
        val code: Int,
        val body: String,
        val cfMitigated: String?,
        val contentType: String?,
    )

    fun startLogin(device: Boolean = true) {
        if (job?.isActive == true) return
        mutableStatus.value = CodexOAuthStatus.Waiting()
        job = scope.launch(Dispatchers.IO) {
            try {
                withTimeout(15 * 60_000L) {
                    val account = if (device) deviceLogin() else browserLogin()
                    mutableStatus.value = CodexOAuthStatus.Success(account.id)
                }
            } catch (_: TimeoutCancellationException) {
                mutableStatus.value = CodexOAuthStatus.Error("登录已超时，请重试")
            } catch (e: CancellationException) {
                throw e
            } catch (e: CodexHttpFailure) {
                mutableStatus.value = CodexOAuthStatus.Error(e.message ?: "Codex 登录请求失败（HTTP ${e.code}）")
            } catch (e: CodexStreamFailure) {
                mutableStatus.value = CodexOAuthStatus.Error(e.message ?: "Codex 登录连接失败；请检查代理/VPN")
            } catch (e: Exception) {
                val errName = e.javaClass.simpleName.takeIf { it.isNotBlank() } ?: "Exception"
                mutableStatus.value = CodexOAuthStatus.Error("登录未完成（$errName）；请检查网络、代理节点或设备码登录设置后重试")
            }
        }
    }

    fun cancel() {
        job?.cancel()
        mutableStatus.value = CodexOAuthStatus.Idle
    }

    fun consumeResult() { mutableStatus.value = CodexOAuthStatus.Idle }

    fun openDevicePage() = openBrowser(DEVICE_PAGE)

    private fun openBrowser(url: String) {
        context.openCodexAuthBrowser(url)
    }

    private suspend fun postJson(url: String, body: JsonObject): HttpResult {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", CodexResponseAPI.USER_AGENT)
            .header("Accept", "application/json")
            .header("originator", "codex_cli_rs")
            .post(body.toString().toByteArray(Charsets.UTF_8).toRequestBody("application/json".toMediaType()))
            .build()
        return try {
            client.newCall(request).await().use { response ->
                HttpResult(
                    code = response.code,
                    body = response.body.string(),
                    cfMitigated = response.header("cf-mitigated"),
                    contentType = response.header("Content-Type"),
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            if (e is CodexHttpFailure || e is CodexStreamFailure) throw e
            val errName = e.javaClass.simpleName.takeIf { it.isNotBlank() } ?: "IOException"
            throw CodexStreamFailure("Codex 登录网络连接失败（$errName）；请检查代理/VPN 或网络状态")
        }
    }

    private suspend fun deviceLogin(): CodexAccount {
        val res = postJson("$DEVICE_API/usercode", buildJsonObject { put("client_id", CLIENT_ID) })
        if (res.code !in 200..299) {
            val rawDetail = extractCodexHttpErrorDetail(res.cfMitigated, res.contentType, res.body)
            val combinedDetail = if (res.code in setOf(403, 404) && !rawDetail.orEmpty().contains("Cloudflare", ignoreCase = true)) {
                if (rawDetail != null) "$rawDetail；请确认已在 ChatGPT 安全设置中开启设备码登录"
                else "请确认已在 ChatGPT 安全设置中开启设备码登录"
            } else {
                rawDetail
            }
            throw CodexHttpFailure(res.code, combinedDetail)
        }
        val device = json.parseToJsonElement(res.body).jsonObject
        val authId = device.getValue("device_auth_id").jsonPrimitive.content
        val userCode = (device["user_code"] ?: device.getValue("usercode")).jsonPrimitive.content
        val interval = (device["interval"]?.jsonPrimitive?.content?.toLongOrNull() ?: 5L).coerceIn(1, 60)
        mutableStatus.value = CodexOAuthStatus.Waiting(userCode)
        // Show the code before opening the browser; the user explicitly opens it from the settings card.
        val deadline = System.currentTimeMillis() + devicePollTimeoutMs
        while (currentCoroutineContext().isActive) {
            if (System.currentTimeMillis() >= deadline) {
                throw CodexStreamFailure("Codex 设备码登录已超时，请重新获取设备码")
            }
            val remainingMs = (deadline - System.currentTimeMillis()).coerceAtLeast(1L)
            delay(minOf(interval * 1000, remainingMs))
            if (System.currentTimeMillis() >= deadline) {
                throw CodexStreamFailure("Codex 设备码登录已超时，请重新获取设备码")
            }
            val poll = postJson("$DEVICE_API/token", buildJsonObject {
                put("device_auth_id", authId)
                put("user_code", userCode)
            })
            if (isPendingDevicePoll(poll)) continue
            if (poll.code == 429) {
                val backoffRemainingMs = (deadline - System.currentTimeMillis()).coerceAtLeast(0L)
                if (backoffRemainingMs <= 0L) {
                    throw CodexStreamFailure("Codex 设备码登录已超时，请重新获取设备码")
                }
                delay(minOf(interval * 1000, backoffRemainingMs))
                continue
            }
            if (poll.code !in 200..299) {
                throw CodexHttpFailure(
                    poll.code,
                    extractCodexHttpErrorDetail(poll.cfMitigated, poll.contentType, poll.body),
                )
            }
            val token = json.parseToJsonElement(poll.body).jsonObject
            return exchangeCode(
                token.getValue("authorization_code").jsonPrimitive.content,
                token.getValue("code_verifier").jsonPrimitive.content,
                "https://auth.openai.com/deviceauth/callback",
            )
        }
        throw CancellationException()
    }

    private fun isPendingDevicePoll(result: HttpResult): Boolean {
        if (result.code !in setOf(403, 404) || result.cfMitigated != null) return false
        if (result.contentType?.contains("text/html", ignoreCase = true) == true) return false
        if (result.body.isBlank()) return result.code == 404
        val response = runCatching { json.parseToJsonElement(result.body).jsonObject }.getOrNull() ?: return false
        val error = response["error"]
        val candidates = buildList {
            if (error is JsonObject) {
                error["code"]?.jsonPrimitive?.contentOrNull?.let(::add)
                error["type"]?.jsonPrimitive?.contentOrNull?.let(::add)
                error["message"]?.jsonPrimitive?.contentOrNull?.let(::add)
            } else {
                (error as? JsonPrimitive)?.contentOrNull?.let(::add)
            }
            response["code"]?.jsonPrimitive?.contentOrNull?.let(::add)
            response["type"]?.jsonPrimitive?.contentOrNull?.let(::add)
            response["detail"]?.jsonPrimitive?.contentOrNull?.let(::add)
            response["message"]?.jsonPrimitive?.contentOrNull?.let(::add)
        }.map { it.trim().lowercase() }
        val terminalTokens = setOf(
            "access_denied",
            "expired_token",
            "invalid_grant",
            "invalid_client",
            "unauthorized_client",
            "unsupported_country_region_territory",
            "device_auth_disabled",
            "request_forbidden",
            "no longer pending",
            "not pending",
            "already used",
            "expired",
            "cancelled",
            "canceled",
            "revoked",
            "denied",
        )
        return candidates.none { value -> terminalTokens.any { token -> token in value } }
    }

    private suspend fun browserLogin(): CodexAccount {
        val state = randomUrlSafe(32)
        val verifier = randomUrlSafe(64)
        val challenge = Base64.getUrlEncoder().withoutPadding().encodeToString(
            MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))
        val callback = CompletableDeferred<String>()
        val redirect = BROWSER_REDIRECT_URI
        val server = embeddedServer(CIO, host = "127.0.0.1", port = 1455) {
            routing {
                get("/auth/callback") {
                    call.response.header("Cache-Control", "no-store")
                    val query = call.request.queryParameters
                    if (query["state"] != state) {
                        call.respondText("Invalid OAuth state", status = HttpStatusCode.BadRequest)
                    } else if (query["error"] != null || query["code"].isNullOrBlank()) {
                        call.respondText("Sign-in failed. Return to WatermelonChat.")
                        val errCode = query["error"]
                            ?.filter { it.isLetterOrDigit() || it == '_' || it == '-' }
                            ?.take(48)
                            ?.takeIf { it.isNotBlank() }
                        callback.completeExceptionally(
                            CodexStreamFailure(
                                errCode?.let { "ChatGPT 浏览器授权被拒绝（$it）" } ?: "ChatGPT 浏览器授权未返回授权码"
                            )
                        )
                    } else {
                        call.respondText("<html lang='zh-CN'><meta charset='utf-8'><meta name=viewport content='width=device-width'><title>西瓜瓣</title><p>授权已收到，请关闭此页并返回西瓜瓣查看登录结果。</p></html>", ContentType.Text.Html)
                        callback.complete(query["code"]!!)
                    }
                }
            }
        }
        try {
            try {
                server.start(wait = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val errName = e.javaClass.simpleName.takeIf { it.isNotBlank() } ?: "Exception"
                throw CodexStreamFailure("本地回调端口 1455 启动失败（$errName）；请稍后重试或改用设备码登录")
            }
            val uri = Uri.parse(AUTHORIZE_URL).buildUpon()
                .appendQueryParameter("response_type", "code")
                .appendQueryParameter("client_id", CLIENT_ID)
                .appendQueryParameter("redirect_uri", redirect)
                .appendQueryParameter("scope", "openid profile email offline_access")
                .appendQueryParameter("state", state)
                .appendQueryParameter("code_challenge", challenge)
                .appendQueryParameter("code_challenge_method", "S256")
                .appendQueryParameter("id_token_add_organizations", "true")
                .appendQueryParameter("codex_cli_simplified_flow", "true")
                .appendQueryParameter("originator", "codex_cli_rs").build()
            try {
                withContext(Dispatchers.Main) { openBrowser(uri.toString()) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val errName = e.javaClass.simpleName.takeIf { it.isNotBlank() } ?: "Exception"
                throw CodexStreamFailure("无法打开浏览器完成授权（$errName）；请确认系统浏览器可用或改用设备码登录")
            }
            return exchangeCode(callback.await(), verifier, redirect)
        } finally {
            runCatching { server.stop(0, 500) }
        }
    }

    private suspend fun exchangeCode(code: String, verifier: String, redirect: String): CodexAccount {
        val request = Request.Builder()
            .url(TOKEN_URL)
            .header("User-Agent", CodexResponseAPI.USER_AGENT)
            .header("Accept", "application/json")
            .header("originator", "codex_cli_rs")
            .post(
                FormBody.Builder()
                    .add("grant_type", "authorization_code")
                    .add("client_id", CLIENT_ID)
                    .add("code", code)
                    .add("code_verifier", verifier)
                    .add("redirect_uri", redirect)
                    .build()
            )
            .build()
        val body = try {
            client.newCall(request).await().use { response ->
                val responseBody = response.body.string()
                if (!response.isSuccessful) {
                    val detail = extractCodexHttpErrorDetail(
                        response.header("cf-mitigated"),
                        response.header("Content-Type"),
                        responseBody,
                    )
                    throw CodexHttpFailure(response.code, detail)
                }
                responseBody
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            if (e is CodexHttpFailure || e is CodexStreamFailure) throw e
            val errName = e.javaClass.simpleName.takeIf { it.isNotBlank() } ?: "IOException"
            throw CodexStreamFailure("Codex 换取登录凭据网络连接失败（$errName）；请检查代理/VPN 或网络状态")
        }
        currentCoroutineContext().ensureActive()
        return repository.saveLogin(body)
    }

    private fun randomUrlSafe(size: Int): String = Base64.getUrlEncoder().withoutPadding()
        .encodeToString(ByteArray(size).also { SecureRandom().nextBytes(it) })

    companion object {
        // Match RikkaHub's registered IPv4 callback; the listener also binds IPv4.
        internal const val BROWSER_REDIRECT_URI = "http://127.0.0.1:1455/auth/callback"
        internal const val DEFAULT_DEVICE_POLL_TIMEOUT_MS = 15L * 60_000L
        const val CLIENT_ID = "app_EMoamEEZ73f0CkXaXp7hrann"
        const val TOKEN_URL = "https://auth.openai.com/oauth/token"
        const val AUTHORIZE_URL = "https://auth.openai.com/oauth/authorize"
        const val REFRESH_SCOPES = "openid profile email"
        private const val DEVICE_API = "https://auth.openai.com/api/accounts/deviceauth"
        private const val DEVICE_PAGE = "https://auth.openai.com/codex/device"
    }
}

sealed interface CodexOAuthStatus {
    data object Idle : CodexOAuthStatus
    data class Waiting(val userCode: String? = null) : CodexOAuthStatus
    data class Success(val accountId: String) : CodexOAuthStatus
    data class Error(val message: String) : CodexOAuthStatus
}
