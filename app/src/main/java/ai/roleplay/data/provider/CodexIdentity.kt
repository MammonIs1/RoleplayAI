package ai.roleplay.data.provider

import java.util.UUID

/**
 * Codex 交互式客户端身份头适配模块（docs/providers-codex.md）。
 *
 * 背景：目标第三方服务只开放 `/v1/responses`，并校验一组 Codex 引擎指纹请求头。
 * 服务提供方明确允许自行适配独立客户端（用户确认），本模块按官方 Codex CLI
 * （openai/codex，Rust，二进制名 codex_cli_rs）在 HTTP 层实际发送的身份头构造请求，
 * 使本应用能以"独立客户端"身份接入，而非冒充进程或绕过服务端逻辑。
 *
 * 默认值全部取自官方源码（main 分支，≈0.181.0-alpha），非猜测：
 * - `originator: codex_cli_rs`
 *     来源 codex-rs/login/src/auth/default_client.rs `DEFAULT_ORIGINATOR`。
 * - `User-Agent: {originator}/{version} ({os} {osVersion}; {arch}) {terminalToken}`
 *     来源 default_client.rs `get_codex_user_agent()`（os_info + 终端检测拼装）。
 * - `session-id` / `thread-id`
 *     来源 codex-rs/codex-api/src/requests/headers.rs `build_session_headers()`。
 * - `x-codex-installation-id`
 *     来源 codex-rs/core/src/client.rs `X_CODEX_INSTALLATION_ID_HEADER`（每安装一个 id）。
 *
 * 关于 `x-codex-turn-state`（client.rs：回合开始从响应头取得、回合内重放的粘性路由令牌）
 * 等**动态**头：它们不是固定值，因此不在这里硬编码，而由 CodexResponsesProvider 在
 * 收到响应后捕获并在后续请求重放；服务方特有头一律走 [extraHeaders] 合并（优先级最高）。
 *
 * 设计原则（对应任务书"不得根据猜测编造字段 / 不得假定 x-codex-* 都是固定值"）：
 * 1. 只内置有源码依据的默认值；
 * 2. 会话级/动态值运行时生成或回放；
 * 3. 任何头都可被 [extraHeaders] 覆盖，便于按服务方实测规范微调，无需改代码。
 */
class CodexIdentity(
    /** originator 头值。官方默认 codex_cli_rs。 */
    val originator: String = DEFAULT_ORIGINATOR,
    /** 上报的 Codex CLI 版本。任务书实测 0.180.0 可通过。 */
    val codexVersion: String = DEFAULT_CODEX_VERSION,
    /** User-Agent 的 OS 段（官方用 os_info 动态探测；此处可配置）。 */
    val osType: String = DEFAULT_OS_TYPE,
    val osVersion: String = DEFAULT_OS_VERSION,
    val arch: String = DEFAULT_ARCH,
    /** User-Agent 末尾的终端检测 token（官方为 vscode/unknown 等）。 */
    val terminalToken: String = DEFAULT_TERMINAL_TOKEN,
    /** 完整覆盖 User-Agent；非空时忽略上面四段拼装。 */
    val userAgentOverride: String? = null,
    /** 会话级 id（build_session_headers）；默认每实例随机。 */
    val sessionId: String = UUID.randomUUID().toString(),
    val threadId: String = UUID.randomUUID().toString(),
    /** 安装级 id；默认进程内稳定（首次生成后缓存）。 */
    val installationId: String = defaultInstallationId(),
    /** 服务方特有/需覆盖的请求头（含 x-codex-* 实测值），优先级最高。 */
    val extraHeaders: Map<String, String> = emptyMap(),
) {

    /** 按官方格式拼装 User-Agent；[userAgentOverride] 非空时直接采用。 */
    fun userAgent(): String {
        val override = userAgentOverride?.trim().orEmpty()
        if (override.isNotEmpty()) return override
        return "$originator/$codexVersion ($osType $osVersion; $arch) $terminalToken"
    }

    /**
     * 身份请求头（不含 Authorization / Content-Type / Accept，这些由请求层设置）。
     * [extraHeaders] 最后合并，可覆盖任意默认值。
     */
    fun baseHeaders(): Map<String, String> =
        linkedMapOf(
            "originator" to originator,
            "User-Agent" to userAgent(),
            "session-id" to sessionId,
            "thread-id" to threadId,
            "x-codex-installation-id" to installationId,
        ).apply { putAll(extraHeaders.filterKeys { it.isNotBlank() }) }

    companion object {
        const val DEFAULT_ORIGINATOR = "codex_cli_rs"
        const val DEFAULT_CODEX_VERSION = "0.180.0"

        // User-Agent 的 OS/arch/终端段：真实 CLI 由 os_info + 终端检测动态生成。
        // 第三方服务通常只校验 "codex_cli_rs/<版本> (...)" 格式与版本段，故给出桌面 Linux
        // 典型值作为默认；如服务方有特定要求，用 userAgentOverride 或 extraHeaders 调整。
        const val DEFAULT_OS_TYPE = "Linux"
        const val DEFAULT_OS_VERSION = "6.6"
        const val DEFAULT_ARCH = "aarch64"
        const val DEFAULT_TERMINAL_TOKEN = "unknown"

        @Volatile
        private var cachedInstallationId: String? = null

        /** 进程内稳定的 installation-id（首次生成后缓存，避免每请求变化）。 */
        fun defaultInstallationId(): String =
            cachedInstallationId ?: synchronized(this) {
                cachedInstallationId ?: UUID.randomUUID().toString().also { cachedInstallationId = it }
            }

        /** 仅供测试：重置缓存的 installation-id。 */
        internal fun resetInstallationIdCache() {
            cachedInstallationId = null
        }
    }
}