package cz.osu.sportmeet.config;

import cz.osu.sportmeet.user.api.authentication.UserAuthenticationFacade;
import jakarta.servlet.DispatcherType;
import org.jspecify.annotations.NullMarked;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.SessionManagementConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;

/**
 * Configures session authentication, authorization and CSRF for SportMeet.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
@Configuration
@EnableMethodSecurity
public class SecurityConfiguration
{
    /**
     * Configures authentication, authorization, CSRF and session management.
     *
     * @param http Spring Security HTTP configuration builder
     * @param userAuthenticationFacade current account credential revision lookup
     * @return configured security filter chain
     */
    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, UserAuthenticationFacade userAuthenticationFacade)
    {
        http.authorizeHttpRequests(requests -> requests
                .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                .requestMatchers(HttpMethod.POST, "/api/v1/users").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/v1/auth/csrf").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/v1/auth/password-reset-requests",
                        "/api/v1/auth/password-reset").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/v1/auth/login").permitAll()
                .anyRequest().authenticated());

        http.csrf(csrf -> csrf.ignoringRequestMatchers(request ->
                "POST".equals(request.getMethod())
                        && (request.getContextPath() + "/api/v1/users").equals(request.getRequestURI())));

        http.sessionManagement(session -> session
                .sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED)
                .sessionFixation(SessionManagementConfigurer.SessionFixationConfigurer::changeSessionId));

        http.formLogin(form -> form
                .loginPage("/api/v1/auth/login")
                .loginProcessingUrl("/api/v1/auth/login")
                .usernameParameter("login")
                .passwordParameter("password")
                .successHandler((ignoredRequest, response, ignoredAuthentication) -> response.setStatus(204))
                .failureHandler((ignoredRequest, response, ignoredException) -> response.setStatus(401)));

        http.logout(logout -> logout
                .logoutUrl("/api/v1/auth/logout")
                .invalidateHttpSession(true)
                .clearAuthentication(true)
                .deleteCookies("SESSION")
                .logoutSuccessHandler((ignoredRequest, response, ignoredAuthentication) -> response.setStatus(204)));

        http.exceptionHandling(exceptions -> exceptions
                .authenticationEntryPoint((ignoredRequest, response, ignoredException) -> response.setStatus(401)));

        http.addFilterBefore(new CredentialsVersionFilter(userAuthenticationFacade), AuthorizationFilter.class);

        http.requestCache(AbstractHttpConfigurer::disable);
        http.httpBasic(AbstractHttpConfigurer::disable);

        return http.build();
    }

    /**
     * Provides an adaptive password encoder for user credentials.
     *
     * @return BCrypt password encoder
     */
    @Bean
    PasswordEncoder passwordEncoder()
    {
        return new BCryptPasswordEncoder();
    }
}