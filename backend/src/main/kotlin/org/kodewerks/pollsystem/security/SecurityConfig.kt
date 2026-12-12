package org.kodewerks.pollsystem.security

import jakarta.servlet.DispatcherType
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.web.SecurityFilterChain
import org.springframework.security.web.authentication.HttpStatusEntryPoint
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter
import org.springframework.web.cors.CorsConfiguration
import org.springframework.web.cors.UrlBasedCorsConfigurationSource
import org.springframework.web.cors.CorsConfigurationSource

@Configuration
class SecurityConfig(
    private val jwtFilter: JwtAuthenticationFilter
) {

    @Bean
    fun corsConfigurationSource(): CorsConfigurationSource {
        val config = CorsConfiguration().apply {
            allowedOrigins = listOf("http://localhost:3000")
            allowedMethods = listOf("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS")
            allowedHeaders = listOf("*")
            allowCredentials = true
        }
        return UrlBasedCorsConfigurationSource().apply {
            registerCorsConfiguration("/**", config)
        }
    }

    @Bean
    fun securityFilterChain(http: HttpSecurity): SecurityFilterChain {
        http
            .cors { }
            .csrf { it.disable() }
            .sessionManagement { it.sessionCreationPolicy(SessionCreationPolicy.STATELESS) }
            .exceptionHandling {
                // Stateless JWT API: missing/invalid auth → 401 (not the Spring 6
                // default of 403). 403 still applies when an authenticated user
                // lacks the required role.
                it.authenticationEntryPoint(HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED))
            }
            .authorizeHttpRequests {
                // Spring Security 6 reapplies the filter chain to internal
                // ERROR/FORWARD dispatches, which overwrites the controller's
                // real status (e.g. 409) with a 401. Permit those dispatch
                // types so error responses surface unchanged.
                it.dispatcherTypeMatchers(DispatcherType.ERROR, DispatcherType.FORWARD).permitAll()
                it.requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                it.requestMatchers(
                    "/api/auth/magic-link/**",
                    // Pay-first registration + login routing are used before the
                    // visitor has any account or token, so they must be public.
                    "/api/auth/status",
                    "/api/auth/demo-sign-in",
                    "/api/auth/register-checkout",
                    "/api/auth/turnstile",
                    "/webhooks/stripe",
                    "/webhooks/stripe-substack",
                    "/webhooks/substack",
                    "/api/states/**",
                    "/api/counties/**",
                    "/api/zipcodes/**",
                    "/api/poll-types/**",
                    // The current election cycle (year, day, kind): the map pages read it.
                    "/api/election-cycle",
                    "/api/polls/search",
                    "/api/polls/search/**",
                    "/api/polls/*/*/results/**",
                    // DevController is @Profile("local"), so under prod the
                    // path 404s and permitAll has no effect there.
                    "/api/dev/**",
                    // Swagger UI + OpenAPI JSON: springdoc is enabled only by
                    // application-local.yml, so elsewhere these paths 404.
                    "/swagger-ui.html",
                    "/swagger-ui/**",
                    "/v3/api-docs/**",
                    // Liveness/readiness probe — orchestrators need
                    // unauthenticated access. Other actuator endpoints
                    // require SUPER below.
                    "/actuator/health",
                ).permitAll()
                it.requestMatchers("/api/admin/**").hasAnyRole("ADMIN", "SUPER")
                it.requestMatchers("/api/super/**").hasRole("SUPER")
                it.requestMatchers("/actuator/**").hasRole("SUPER")
                it.anyRequest().authenticated()
            }
            .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter::class.java)
        return http.build()
    }
}
