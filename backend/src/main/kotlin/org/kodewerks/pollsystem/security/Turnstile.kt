package org.kodewerks.pollsystem.security

import com.fasterxml.jackson.databind.ObjectMapper
import org.slf4j.LoggerFactory
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import org.springframework.web.server.ResponseStatusException
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.charset.StandardCharsets
import java.time.Duration

/**
 * Cloudflare Turnstile keys (TURNSTILE_SITE_KEY, TURNSTILE_SECRET_KEY). Both
 * blank (the default) = the check is off: no widget, nothing verified.
 */
@ConfigurationProperties(prefix = "app.turnstile")
data class TurnstileProperties(
    /** Public; the frontend fetches it from GET /api/auth/turnstile. */
    val siteKey: String = "",
    val secretKey: String = ""
) {
    val enabled: Boolean get() = siteKey.isNotBlank() && secretKey.isNotBlank()
}

/**
 * Bot check on the forms bots abuse (decided 2026-12-11): requesting a sign-in
 * email (inbox flooding, the email bill) and starting a registration checkout
 * (card testing). The browser solves a Cloudflare Turnstile challenge, usually
 * invisibly, and sends its token; this asks Cloudflare whether it's genuine.
 *
 * If Cloudflare can't be reached the request is let through (logged), so an
 * outage there doesn't stop people signing in. The rate limits still apply.
 */
@Component
open class TurnstileVerifier(
    private val props: TurnstileProperties,
    private val objectMapper: ObjectMapper
) {
    private val log = LoggerFactory.getLogger(javaClass)
    private val http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()

    /** Throws 400 unless [token] is a genuine, unused Turnstile token (or the check is off). */
    fun require(token: String?, remoteIp: String?) {
        if (!props.enabled) return
        if (token.isNullOrBlank()) throw failed()
        val body = try {
            siteverify(token, remoteIp)
        } catch (e: Exception) {
            log.warn("Turnstile siteverify unreachable, letting the request through: {}", e.message)
            return
        }
        val reply = objectMapper.readTree(body)
        if (!reply.path("success").asBoolean(false)) {
            log.info("Turnstile check failed: {}", reply.path("error-codes"))
            throw failed()
        }
    }

    /** Cloudflare's answer, as JSON. Open for tests. */
    protected fun siteverifyForm(token: String, remoteIp: String?): String =
        listOfNotNull("secret" to props.secretKey, "response" to token, remoteIp?.let { "remoteip" to it })
            .joinToString("&") { (k, v) -> "$k=${URLEncoder.encode(v, StandardCharsets.UTF_8)}" }

    protected open fun siteverify(token: String, remoteIp: String?): String {
        val request = HttpRequest.newBuilder(URI.create(SITEVERIFY))
            .timeout(Duration.ofSeconds(10))
            .header("Content-Type", "application/x-www-form-urlencoded")
            .POST(HttpRequest.BodyPublishers.ofString(siteverifyForm(token, remoteIp)))
            .build()
        return http.send(request, HttpResponse.BodyHandlers.ofString()).body()
    }

    private fun failed() = ResponseStatusException(HttpStatus.BAD_REQUEST, "The bot check didn't pass. Please try again.")

    companion object {
        const val SITEVERIFY = "https://challenges.cloudflare.com/turnstile/v0/siteverify"
    }
}
