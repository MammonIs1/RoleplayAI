package ai.roleplay.domain.tools

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

/** W0-07 SSRF 防护测试：地址拦截矩阵 + URL 校验。 */
class SsrfGuardTest {

    private fun ip(s: String) = InetAddress.getByName(s)

    @Test
    fun blockedAddresses() {
        listOf(
            "127.0.0.1", "10.0.0.1", "172.16.0.1", "192.168.1.1",
            "169.254.169.254", // AWS/GCP 元数据
            "100.100.100.200", "100.64.0.1", // 阿里云元数据/CGNAT
            "0.0.0.0", "::1", "fe80::1", "fc00::1", "fd00:ec2::254", "224.0.0.1",
        ).forEach {
            assertTrue("$it 应被拦截", isBlockedAddress(ip(it)))
        }
    }

    @Test
    fun allowedAddresses() {
        listOf("8.8.8.8", "1.1.1.1", "103.21.244.1", "2606:4700::1111").forEach {
            assertFalse("$it 应放行", isBlockedAddress(ip(it)))
        }
    }

    @Test
    fun validateRejectsPrivateLoopbackNonHttps() {
        assertTrue(runCatching { validatePublicUrl("https://127.0.0.1:8443/x") }.isFailure)
        assertTrue(runCatching { validatePublicUrl("http://8.8.8.8/x") }.isFailure) // 非 https
        assertTrue(runCatching { validatePublicUrl("https://localhost/x") }.isFailure) // localhost→loopback
        assertTrue(runCatching { validatePublicUrl("https://169.254.169.254/latest/meta-data") }.isFailure)
    }

    @Test
    fun validateAcceptsPublicIpLiteral() {
        validatePublicUrl("https://8.8.8.8/x") // IP 字面量无需 DNS，应通过
        validatePublicUrl("https://[2606:4700::1111]/x")
    }

    // ---- N-3b-2：validateImageUrl（图片 src SSRF 校验；http 放行=与搜索 https 强制不同，D-N3b-3） ----

    @Test
    fun imageUrlAcceptsHttpAndHttpsPublic() {
        validateImageUrl("http://8.8.8.8/x")  // http 放行（validatePublicUrl 此处拒绝——差异即设计）
        validateImageUrl("https://8.8.8.8/x")
        validateImageUrl("http://[2606:4700::1111]/x")
    }

    @Test
    fun imageUrlRejectsBlockedAndBadScheme() {
        assertTrue(runCatching { validateImageUrl("http://127.0.0.1/x") }.isFailure)       // 环回
        assertTrue(runCatching { validateImageUrl("http://169.254.169.254/latest") }.isFailure) // 云元数据
        assertTrue(runCatching { validateImageUrl("http://10.0.0.1/x") }.isFailure)        // 私网
        assertTrue(runCatching { validateImageUrl("http://localhost/x") }.isFailure)       // localhost→loopback
        assertTrue(runCatching { validateImageUrl("ftp://8.8.8.8/x") }.isFailure)          // 非 http/https
        assertTrue(runCatching { validateImageUrl("not a url") }.isFailure)
    }
}
