package com.bbanana.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.ArrayList;

@Component // 스프링 컴포넌트(빈)로 등록
@RequiredArgsConstructor // final 필드를 파라미터로 가지는 생성자 자동 생성
@Slf4j // 롬복(Lombok)은 반복되는 코드를 줄여주는 자바 라이브러리입니다.
       // @Slf4j 어노테이션은 자동으로 log 변수(logger)를 생성해줘서, 로그 출력을 쉽게 할 수 있게 해줍니다.
public class JwtAuthenticationFilter extends OncePerRequestFilter { // 모든 요청 당 한 번만 동작하는 필터 상속

    private final JwtUtil jwtUtil; // JWT 관련 유틸 클래스 의존성 주입

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) throws ServletException {
        // 요청의 URI와 HTTP 메소드를 변수에 저장
        String path = request.getRequestURI();
        String method = request.getMethod();

        // OPTIONS 요청은 필터를 타지 않도록 true 반환
        if ("OPTIONS".equals(method)) {
            return true;
        }

        // 공개 경로나 인증 불필요 엔드포인트는 필터 제외 (true 반환)
        // /api/generate와 /api/auth/me는 permitAll()이지만 토큰이 있으면 인증 정보를 설정해야 하므로 필터를 거쳐야 함
        boolean shouldNot = path.startsWith("/api/auth/login") ||
                path.startsWith("/api/auth/register") ||
                path.startsWith("/api/auth/google") ||
                path.startsWith("/api/auth/verify-email") ||
                path.startsWith("/api/auth/resend-verification") ||
                path.startsWith("/api/admin/login") || // 관리자 로그인은 필터 제외
                // path.startsWith("/api/auth/") || // 제거: /auth/me는 토큰 검증을 위해 필터를 거쳐야 함
                path.startsWith("/api/health") ||
                path.startsWith("/api/public/") ||
                path.startsWith("/api/models") ||
                path.startsWith("/api/works") ||
                path.startsWith("/api/jobs") ||
                path.startsWith("/api/error") ||
                // path.startsWith("/api/generate") || // 제거: 토큰 검증을 위해 필터를 거쳐야 함
                path.matches("/api/files/.*"); // 정규식: /api/files/로 시작하는 모든 경로
        
        log.info("[JWT FILTER] Path: {}, Method: {}, shouldNotFilter: {}", path, method, shouldNot); // 필터 실행 여부 로그
        return shouldNot;
    }
    
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {

        // Authorization 헤더를 추출
        final String authorizationHeader = request.getHeader("Authorization");
        log.info("[JWT FILTER] doFilterInternal - Path: {}, Auth header: {}", 
                request.getRequestURI(), (authorizationHeader != null ? "present" : "null"));

        String username = null; // 인증된 사용자의 이메일(또는 username)
        String jwt = null; // 실제 JWT 문자열

        // 헤더가 존재하고 Bearer로 시작할 경우(표준 JWT 인증 헤더)
        if (authorizationHeader != null && authorizationHeader.startsWith("Bearer ")) {
            jwt = authorizationHeader.substring(7);
            try {
                username = jwtUtil.extractUsername(jwt);
                log.info("[JWT FILTER] Token extracted, username: {}", username);
            } catch (Exception e) {
                log.warn("[JWT FILTER] Token parsing failed: {}", e.getMessage());
            }
        }

        // username이 있고(토큰에 포함), 현재 인증 컨텍스트가 비어 있으면
        if (username != null && SecurityContextHolder.getContext().getAuthentication() == null) {
            // 토큰이 유효하다면
            if (jwtUtil.validateToken(jwt, username)) {
                UsernamePasswordAuthenticationToken authenticationToken =
                        new UsernamePasswordAuthenticationToken(username, null, new ArrayList<>());
                authenticationToken.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                SecurityContextHolder.getContext().setAuthentication(authenticationToken);
                log.info("[JWT FILTER] Authentication set for user: {}", username);
            } else {
                log.warn("[JWT FILTER] Token validation failed for user: {}", username);
            }
        } else if (username != null && SecurityContextHolder.getContext().getAuthentication() != null) {
            log.info("[JWT FILTER] Authentication already exists for user: {}", username);
        } else if (username == null && authorizationHeader != null) {
            log.warn("[JWT FILTER] Authorization header present but username extraction failed");
        }
        
        chain.doFilter(request, response);
    }
}

