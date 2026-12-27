package ai.roleplay.data.provider

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Codex 身份头适配模块纯函数测试（docs/providers-codex.md）。
 * 默认值依据官方 openai/codex 源码（originator/User-Agent/session/installation 头）。
 */
class CodexIdentityTest {

    @Test
    fun defaultOriginatorIsCodexCliRs() {
        assertEquals("codex_cli_rs", CodexIdentity.DEFAULT_ORIGINATOR)
        assertEquals("codex_cli_rs", CodexIdentity().originator)
    }

    @Test
    fun defaultUserAgentFollowsCodexFormat() {
        // 官方格式：{originator}/{version} ({os} {osVersion}; {arch}) {terminal}
        val ua = CodexIdentity().userAgent()
        assertEquals("codex_cli_rs/0.180.0 (Linux 6.6; aarch64) unknown", ua)
        assertTrue(ua.startsWith("codex_cli_rs/"))
    }

    @Test
    fun userAgentVersionIsConfigurable() {
        val ua = CodexIdentity(codexVersion = "0.180.0").userAgent()
        assertTrue(ua.contains("/0.180.0 "))
    }

    @Test
    fun userAgentOverrideWins() {
        val id = CodexIdentity(userAgentOverride = "codex_cli_rs/0.180.0 (Custom) token")
        assertEquals("codex_cli_rs/0.180.0 (Custom) token", id.userAgent())
    }

    @Test
    fun blankUserAgentOverrideFallsBackToGenerated() {
        val id = CodexIdentity(userAgentOverride = "   ")
        assertEquals(CodexIdentity().userAgent(), id.userAgent())
    }

    @Test
    fun baseHeadersContainGroundedIdentityHeaders() {
        val h = CodexIdentity().baseHeaders()
        assertEquals("codex_cli_rs", h["originator"])
        assertEquals(CodexIdentity().userAgent(), h["User-Agent"])
        assertTrue(h["session-id"]?.isNotBlank() == true)
        assertTrue(h["thread-id"]?.isNotBlank() == true)
        assertTrue(h["x-codex-installation-id"]?.isNotBlank() == true)
    }

    @Test
    fun sessionAndThreadIdsAreUuidsPerInstance() {
        val a = CodexIdentity()
        val b = CodexIdentity()
        // 每实例随机的会话级 id
        assertNotEquals(a.sessionId, b.sessionId)
        assertNotEquals(a.threadId, b.threadId)
        // 形如 UUID
        assertTrue(a.sessionId.matches(Regex("[0-9a-f-]{36}")))
    }

    @Test
    fun installationIdStableWithinProcess() {
        assertEquals(CodexIdentity.defaultInstallationId(), CodexIdentity.defaultInstallationId())
        assertEquals(CodexIdentity.defaultInstallationId(), CodexIdentity().installationId)
    }

    @Test
    fun extraHeadersOverrideDefaults() {
        val id = CodexIdentity(
            extraHeaders = mapOf(
                "originator" to "custom_originator",
                "x-codex-routing-hint" to "hint-123",
            ),
        )
        val h = id.baseHeaders()
        assertEquals("custom_originator", h["originator"])
        assertEquals("hint-123", h["x-codex-routing-hint"])
        // 未覆盖的默认头仍在
        assertTrue(h.containsKey("User-Agent"))
        assertTrue(h.containsKey("session-id"))
    }

    @Test
    fun blankExtraHeaderKeysAreFiltered() {
        val id = CodexIdentity(extraHeaders = mapOf("" to "x", "ok" to "y"))
        val h = id.baseHeaders()
        assertTrue(!h.containsKey(""))
        assertEquals("y", h["ok"])
    }

    @Test
    fun customOsArchReflectedInUserAgent() {
        val ua = CodexIdentity(osType = "macOS", osVersion = "14.5", arch = "x86_64", terminalToken = "vscode").userAgent()
        assertEquals("codex_cli_rs/0.180.0 (macOS 14.5; x86_64) vscode", ua)
    }
}