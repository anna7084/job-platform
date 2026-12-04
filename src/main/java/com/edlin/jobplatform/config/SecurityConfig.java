package com.edlin.jobplatform.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;

/**
 * HTTP Basic auth with two roles:
 * <ul>
 *   <li>USER  – submit jobs, see and cancel only their own jobs</li>
 *   <li>ADMIN – everything a USER can do, on every job, plus /api/v1/admin/**</li>
 * </ul>
 * Users live in memory to keep the project focused; swapping in a JDBC-backed
 * UserDetailsService or JWT would not change anything else.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    public static final String ROLE_USER = "USER";
    public static final String ROLE_ADMIN = "ADMIN";

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable) // stateless REST API, no browser session
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**",
                                "/actuator/health/**", "/actuator/health", "/error").permitAll()
                        .requestMatchers("/api/v1/admin/**").hasRole(ROLE_ADMIN)
                        .requestMatchers("/api/v1/**").hasAnyRole(ROLE_USER, ROLE_ADMIN)
                        .anyRequest().authenticated())
                .httpBasic(Customizer.withDefaults());
        return http.build();
    }

    @Bean
    public UserDetailsService userDetailsService(
            PasswordEncoder encoder,
            @Value("${app.security.user-password:user123}") String userPassword,
            @Value("${app.security.admin-password:admin123}") String adminPassword) {
        return new InMemoryUserDetailsManager(
                User.withUsername("user").password(encoder.encode(userPassword))
                        .roles(ROLE_USER).build(),
                User.withUsername("admin").password(encoder.encode(adminPassword))
                        .roles(ROLE_USER, ROLE_ADMIN).build());
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
