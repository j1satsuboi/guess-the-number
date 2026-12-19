package ru.guessnumber.web;

import ru.guessnumber.common.JwtTokens;
import org.springframework.context.annotation.*;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
public class SecurityConfig {
    @Bean JwtTokens tokens() { return new JwtTokens(System.getenv("JWT_SECRET")); }
    @Bean JwtDecoder decoder(JwtTokens tokens) { return tokens.decoder(); }
    @Bean PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(); }
    @Bean SecurityFilterChain filter(HttpSecurity http) throws Exception {
        return http.csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a -> a.requestMatchers("/auth/register", "/auth/login", "/health", "/matches/result").permitAll().anyRequest().authenticated())
                .oauth2ResourceServer(o -> o.jwt(j -> {})).build();
    }
}
