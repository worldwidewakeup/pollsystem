package org.kodewerks.pollsystem.auth

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.kodewerks.pollsystem.AbstractIntegrationTest
import org.kodewerks.pollsystem.TestFixtures
import org.kodewerks.pollsystem.model.User
import org.kodewerks.pollsystem.repository.PossibleBotFlagRepository
import org.kodewerks.pollsystem.repository.UserRepository
import org.kodewerks.pollsystem.superadmin.SuperPossibleBotsController
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.http.MediaType
import org.springframework.test.context.TestPropertySource
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.Instant
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Possible bots (2026-12-11): a card billed in a different state from the
 * registration zipcode flags the account; nothing else changes for the member.
 */
@AutoConfigureMockMvc
@TestPropertySource(properties = ["app.stripe.webhook-secret=whsec_test_secret"])
class PossibleBotCheckTest : AbstractIntegrationTest() {

    @Autowired private lateinit var check: PossibleBotCheck
    @Autowired private lateinit var flags: PossibleBotFlagRepository
    @Autowired private lateinit var users: UserRepository
    @Autowired private lateinit var fixtures: TestFixtures
    @Autowired private lateinit var report: SuperPossibleBotsController
    @Autowired private lateinit var mockMvc: MockMvc

    private fun member(zip: String?, billing: String?): User =
        users.save(fixtures.createUser(zipcode = zip ?: "90001", emailPrefix = "pb")
            .copy(zipcode = zip, billingZipcode = billing))

    private fun flagOf(u: User) = flags.findAll().singleOrNull { it.userId == u.id }

    @Test
    fun `a card billed in another state flags the account, with both zips, states and the phone`() {
        val u = member("90001", "97201")                // Los Angeles, CA; Portland, OR
        assertThat(check.check(u)).isTrue()
        val f = flagOf(u)!!
        assertThat(f.registrationZipcode).isEqualTo("90001")
        assertThat(f.registrationStates).isEqualTo("CA")
        assertThat(f.billingZipcode).isEqualTo("97201")
        assertThat(f.billingStates).isEqualTo("OR")
        assertThat(f.phone).isEqualTo(u.phone)
    }

    @Test
    fun `a different zip in the same state is fine`() {
        val u = member("90001", "94103")                // Los Angeles and San Francisco
        assertThat(check.check(u)).isFalse()
        assertThat(flagOf(u)).isNull()
    }

    @Test
    fun `no check without a usable billing zip`() {
        for (billing in listOf(null, "", "K1A 0B1", "00000")) {
            val u = member("90001", billing)
            assertThat(check.check(u)).`as`("billing %s", billing).isFalse()
            assertThat(flagOf(u)).isNull()
        }
    }

    @Test
    fun `a zip+4 billing zip is checked by its first 5 digits, and an account is flagged once`() {
        val u = member("90001", "97201-1234")
        assertThat(check.check(u)).isTrue()
        assertThat(flagOf(u)!!.billingZipcode).isEqualTo("97201")
        assertThat(check.check(u)).isFalse()            // already flagged
        assertThat(flags.findAll().count { it.userId == u.id }).isEqualTo(1)
    }

    @Test
    fun `no zipcode yet means no check, until the profile has one`() {
        val u = member(null, "97201")
        assertThat(check.check(u)).isFalse()
        assertThat(check.check(users.save(u.copy(zipcode = "90001")))).isTrue()
    }

    @Test
    fun `the report lists flagged accounts newest first, with their email`() {
        val first = member("90001", "97201"); check.check(first)
        val second = member("80202", "98225"); check.check(second)   // Denver, CO; Bellingham, WA
        val rows = report.list().filter { it.userId in setOf(first.id, second.id) }
        assertThat(rows.map { it.userId }).containsExactly(second.id, first.id)
        assertThat(rows[0].email).isEqualTo(second.email)
        assertThat(rows[0].registrationStates).isEqualTo("CO")
        assertThat(rows[0].billingStates).isEqualTo("WA")
    }

    @Test
    fun `registering through Stripe checkout with a card from another state flags the new member, who is still a paid member`() {
        val email = "pb-checkout-${System.nanoTime()}@test.local"
        val payload = """
            {"id":"evt_pb_${System.nanoTime()}","type":"checkout.session.completed","data":{"object":{
              "customer":"cus_pb","subscription":"sub_pb",
              "customer_details":{"email":"$email","address":{"country":"US","postal_code":"97201"}},
              "metadata":{"app_phone":"+1555${(1000000..9999999).random()}","app_zipcode":"90001"}
            }}}
        """.trimIndent()
        val timestamp = Instant.now().epochSecond
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec("whsec_test_secret".toByteArray(), "HmacSHA256")) }
        val sig = mac.doFinal("$timestamp.$payload".toByteArray()).joinToString("") { "%02x".format(it) }
        mockMvc.perform(
            post("/webhooks/stripe").contentType(MediaType.APPLICATION_JSON)
                .header("Stripe-Signature", "t=$timestamp,v1=$sig").content(payload)
        ).andExpect(status().isOk)

        val created = users.findByEmail(email)!!
        assertThat(created.billingZipcode).isEqualTo("97201")
        assertThat(created.zipcode).isEqualTo("90001")
        assertThat(created.access.name).isEqualTo("USER")
        assertThat(flagOf(created)!!.billingStates).isEqualTo("OR")
    }
}
