package com.bbanana.controller;

import com.bbanana.dto.AuthRequest;
import com.bbanana.dto.AuthResponse;
import com.bbanana.entity.User;
import com.bbanana.service.AuthService;
import com.bbanana.service.EmailVerificationService;
import com.bbanana.service.GoogleOAuthService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
public class AuthController {
    
    private final AuthService authService;
    private final GoogleOAuthService googleOAuthService;
    private final EmailVerificationService emailVerificationService;
    
    @Value("${google.oauth.client-id:}")
    private String googleClientId;
    
    @Value("${google.oauth.redirect-uri:}")
    private String googleRedirectUri;
    
    @Value("${frontend.url:http://localhost:5173}")
    private String frontendUrl;
    
    @PostMapping("/register")
    public ResponseEntity<AuthResponse> register(@Valid @RequestBody AuthRequest request) {
        return ResponseEntity.ok(authService.register(request));
    }
    
    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody AuthRequest request) {
        return ResponseEntity.ok(authService.login(request));
    }
    
    /**
     * 구글 OAuth 로그인 시작 - 프론트엔드로 구글 인증 URL 반환
     */
    @GetMapping("/google")
    public ResponseEntity<Map<String, String>> googleLogin() {
        if (googleClientId == null || googleClientId.isEmpty() || googleRedirectUri == null || googleRedirectUri.isEmpty()) {
            log.error("구글 OAuth 설정이 완전하지 않습니다.");
            Map<String, String> errorResponse = new HashMap<>();
            errorResponse.put("error", "구글 OAuth 설정이 완전하지 않습니다.");
            return ResponseEntity.status(500).body(errorResponse);
        }
        
        try {
            String encodedRedirectUri = URLEncoder.encode(googleRedirectUri, StandardCharsets.UTF_8);
            String authUrl = String.format(
                "https://accounts.google.com/o/oauth2/v2/auth?client_id=%s&redirect_uri=%s&response_type=code&scope=email%%20profile&access_type=offline&prompt=select_account",
                URLEncoder.encode(googleClientId, StandardCharsets.UTF_8),
                encodedRedirectUri
            );
            
            log.info("구글 로그인 URL 생성: redirect_uri=" + googleRedirectUri);
            
            Map<String, String> response = new HashMap<>();
            response.put("authUrl", authUrl);
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            log.error("구글 로그인 URL 생성 실패: " + e.getMessage(), e);
            Map<String, String> errorResponse = new HashMap<>();
            errorResponse.put("error", "구글 로그인 URL 생성 실패: " + e.getMessage());
            return ResponseEntity.status(500).body(errorResponse);
        }
    }
    
    /**
     * 구글 OAuth 콜백 처리
     */
    @GetMapping("/google/callback")
    public ResponseEntity<?> googleCallback(@RequestParam(required = false) String code, 
                                           @RequestParam(required = false) String error) {
        // 에러 파라미터가 있으면 에러 처리
        if (error != null) {
            log.error("구글 OAuth 에러: " + error);
            String errorUrl = String.format("%s/login?error=%s", frontendUrl, URLEncoder.encode(error, StandardCharsets.UTF_8));
            return ResponseEntity.status(302)
                    .header("Location", errorUrl)
                    .build();
        }
        
        if (code == null || code.isEmpty()) {
            log.error("구글 OAuth 콜백에 code 파라미터가 없습니다.");
            String errorUrl = String.format("%s/login?error=no_code", frontendUrl);
            return ResponseEntity.status(302)
                    .header("Location", errorUrl)
                    .build();
        }
        
        try {
            log.info("구글 OAuth 콜백 수신: code=" + code.substring(0, Math.min(10, code.length())) + "...");
            
            // 인증 코드를 액세스 토큰으로 교환
            String accessToken = googleOAuthService.exchangeCodeForToken(code);
            log.info("액세스 토큰 획득 성공");
            
            // 사용자 정보 조회
            GoogleOAuthService.GoogleUserInfo userInfo = googleOAuthService.getUserInfo(accessToken);
            log.info("사용자 정보 조회 성공: email=" + userInfo.getEmail());
            
            // 로그인 또는 회원가입
            AuthResponse authResponse = googleOAuthService.loginOrRegister(userInfo);
            log.info("로그인/회원가입 완료: email=" + authResponse.getUser().getEmail());
            
            // 프론트엔드로 리디렉트 (토큰과 사용자 정보를 쿼리 파라미터로 전달)
            String redirectUrl = String.format(
                "%s/auth/google/success?token=%s&email=%s&name=%s&credits=%d&id=%d",
                frontendUrl,
                URLEncoder.encode(authResponse.getToken(), StandardCharsets.UTF_8),
                URLEncoder.encode(authResponse.getUser().getEmail(), StandardCharsets.UTF_8),
                URLEncoder.encode(authResponse.getUser().getName() != null ? authResponse.getUser().getName() : "", StandardCharsets.UTF_8),
                authResponse.getUser().getCredits() != null ? authResponse.getUser().getCredits() : 0,
                authResponse.getUser().getId() != null ? authResponse.getUser().getId() : 0
            );
            
            return ResponseEntity.status(302)
                    .header("Location", redirectUrl)
                    .build();
        } catch (IOException e) {
            log.error("구글 로그인 처리 중 오류 발생: " + e.getMessage(), e);
            String errorUrl = String.format("%s/login?error=%s", frontendUrl, URLEncoder.encode("구글 로그인 처리 중 오류가 발생했습니다: " + e.getMessage(), StandardCharsets.UTF_8));
            return ResponseEntity.status(302)
                    .header("Location", errorUrl)
                    .build();
        } catch (Exception e) {
            log.error("구글 로그인 처리 중 예상치 못한 오류 발생: " + e.getMessage(), e);
            String errorUrl = String.format("%s/login?error=%s", frontendUrl, URLEncoder.encode("구글 로그인 처리 중 오류가 발생했습니다.", StandardCharsets.UTF_8));
            return ResponseEntity.status(302)
                    .header("Location", errorUrl)
                    .build();
        }
    }
    
    /**
     * 이메일 인증
     */
    @GetMapping("/verify-email")
    public ResponseEntity<Map<String, String>> verifyEmail(@RequestParam String token) {
        try {
            User user = emailVerificationService.verifyEmail(token);
            Map<String, String> response = new HashMap<>();
            response.put("message", "이메일 인증이 완료되었습니다.");
            response.put("email", user.getEmail());
            return ResponseEntity.ok(response);
        } catch (RuntimeException e) {
            Map<String, String> response = new HashMap<>();
            response.put("error", e.getMessage());
            return ResponseEntity.badRequest().body(response);
        }
    }
    
    /**
     * 인증 이메일 재발송
     */
    @PostMapping("/resend-verification")
    public ResponseEntity<Map<String, String>> resendVerification(@RequestBody Map<String, String> request) {
        String email = request.get("email");
        User user = authService.findUserByEmail(email)
                .orElseThrow(() -> new RuntimeException("사용자를 찾을 수 없습니다."));
        
        if (user.getEmailVerified()) {
            Map<String, String> response = new HashMap<>();
            response.put("message", "이미 인증된 이메일입니다.");
            return ResponseEntity.ok(response);
        }
        
        emailVerificationService.sendVerificationEmail(user);
        
        Map<String, String> response = new HashMap<>();
        response.put("message", "인증 이메일이 재발송되었습니다.");
        return ResponseEntity.ok(response);
    }
    
    /**
     * 현재 로그인한 사용자 정보 조회
     * 
     * JWT 토큰을 검증하고 현재 로그인한 사용자의 정보를 반환합니다.
     * 프론트엔드에서 앱 시작 시 토큰 유효성을 검증하기 위해 사용됩니다.
     */
    @GetMapping("/me")
    public ResponseEntity<AuthResponse> getCurrentUser(
            org.springframework.security.core.Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            log.warn("인증되지 않은 사용자가 /auth/me에 접근했습니다.");
            return ResponseEntity.status(401).build();
        }
        
        String email = authentication.getName();
        log.info("현재 사용자 정보 조회 요청: {}", email);
        
        User user = authService.findUserByEmail(email)
                .orElseThrow(() -> new RuntimeException("사용자를 찾을 수 없습니다."));
        
        // 토큰은 재발급하지 않고 사용자 정보만 반환
        // 프론트엔드에서 기존 토큰을 계속 사용
        AuthResponse response = AuthResponse.builder()
                .token(null) // 토큰은 재발급하지 않음
                .user(AuthResponse.UserDto.builder()
                        .id(user.getId())
                        .email(user.getEmail())
                        .name(user.getName())
                        .credits(user.getCredits())
                        .build())
                .build();
        
        return ResponseEntity.ok(response);
    }
}

