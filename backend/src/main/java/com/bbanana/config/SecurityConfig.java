package com.bbanana.config;

import com.bbanana.security.JwtAuthenticationFilter;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.beans.factory.annotation.Value;

import java.util.Arrays;
import java.util.List;

@Configuration
@EnableWebSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;

    @Value("${frontend.url:http://localhost:5173}")
    private String frontendUrl;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        // 공개 엔드포인트 (인증 불필요)
                        .requestMatchers("/error", "/error/**").permitAll()
                        .requestMatchers("/health", "/auth/**", "/public/**", "/files/{filename:.+}", "/works/**",
                                "/models/**", "/jobs/**", "/assets/**", "/generate", "/generate/**", "/render",
                                "/render/**")
                        .permitAll()
                        .requestMatchers("/admin/login").permitAll() // 관리자 로그인은 공개

                        // 관리자 엔드포인트 (인증 필요, 실제 권한 체크는 AdminUtil에서 수행)
                        .requestMatchers("/files/admin/**").authenticated()
                        .requestMatchers("/admin/**").authenticated() // 관리자 API는 인증 필요

                        // 일반 사용자 엔드포인트 (인증 필요)
                        .requestMatchers("/files/upload", "/files/history", "/payments/**", "/subscriptions/**",
                                "/videos/**", "/video-categories/**")
                        .authenticated()

                        // 나머지 모든 요청은 허용 (개발 환경)
                        .anyRequest().permitAll())
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();

        // 허용할 출처 목록 (보안을 유지하면서 필요한 도메인만 허용)
        List<String> allowedOrigins = Arrays.asList(
                // 개발 환경
                "http://localhost:3000",
                "http://localhost:5173",
                "http://127.0.0.1:5173",
                "http://127.0.0.1:3000",
                // 프로덕션 환경
                "https://bbanana.ai",
                "https://www.bbanana.ai",
                "https://designcombo.dev",
                "https://www.designcombo.dev",
                // application.yml에서 설정된 프론트엔드 URL
                frontendUrl);

        configuration.setAllowedOrigins(allowedOrigins);
        configuration.setAllowedMethods(Arrays.asList("GET", "POST", "PUT", "DELETE", "OPTIONS", "PATCH"));
        configuration.setAllowedHeaders(Arrays.asList("*"));
        configuration.setAllowCredentials(true);
        configuration.setMaxAge(3600L); // preflight 요청 캐시 시간

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
