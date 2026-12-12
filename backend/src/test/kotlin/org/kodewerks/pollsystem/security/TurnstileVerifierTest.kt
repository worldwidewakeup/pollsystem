package org.kodewerks.pollsystem.security

import com.fasterxml.jackson.databind.ObjectMapper
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatCode
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.springframework.web.server.ResponseStatusException

/** The Turnstile bot check (2026-12-11), with Cloudflare's answer stubbed. */
class TurnstileVerifierTest {

    private class Stubbed(props: TurnstileProperties, val reply: () -> String) : TurnstileVerifier(props, ObjectMapper()) {
        var sentForm: String? = null
        override fun siteverify(token: String, remoteIp: String?): String {
            sentForm = siteverifyForm(token, remoteIp)
            return reply()
        }
    }

    private val on = TurnstileProperties(siteKey = "site", secretKey = "s3cret")

    private fun rejected(block: () -> Unit) =
        assertThatThrownBy(block).isInstanceOfSatisfying(ResponseStatusException::class.java) {
            assertThat(it.statusCode.value()).isEqualTo(400)
        }

    @Test
    fun `off without keys, so any request passes`() {
        val v = Stubbed(TurnstileProperties()) { error("not called") }
        assertThatCode { v.require(null, null) }.doesNotThrowAnyException()
    }

    @Test
    fun `a genuine token passes, and the secret, token and IP are sent`() {
        val v = Stubbed(on) { """{"success":true}""" }
        v.require("tok en", "203.0.113.9")
        assertThat(v.sentForm).isEqualTo("secret=s3cret&response=tok+en&remoteip=203.0.113.9")
    }

    @Test
    fun `a missing or failed token is refused with 400`() {
        rejected { Stubbed(on) { error("not called") }.require(null, null) }
        rejected { Stubbed(on) { error("not called") }.require(" ", null) }
        rejected { Stubbed(on) { """{"success":false,"error-codes":["invalid-input-response"]}""" }.require("bad", null) }
    }

    @Test
    fun `if Cloudflare can't be reached, the request is let through`() {
        val v = Stubbed(on) { throw java.io.IOException("timeout") }
        assertThatCode { v.require("tok", null) }.doesNotThrowAnyException()
    }
}
