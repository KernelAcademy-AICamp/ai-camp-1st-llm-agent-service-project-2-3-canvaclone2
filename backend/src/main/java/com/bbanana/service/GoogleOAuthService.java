package com.bbanana.service;

import com.bbanana.dto.AuthResponse;
import com.bbanana.entity.User;
import com.bbanana.repository.UserRepository;
import com.bbanana.security.JwtUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;

import java.io.IOException;

/**
 * Google OAuth 서비스
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class GoogleOAuthService {
    
    private final UserRepository userRepository;
    private final JwtUtil jwtUtil;
    private final RestTemplate restTemplate = new RestTemplate();
    private final ObjectMapper objectMapper = new ObjectMapper();
    
    @Value("${google.oauth.client-id}")
    private String clientId;
    
    @Value("${google.oauth.client-secret}")
    private String clientSecret;
    
    @Value("${google.oauth.redirect-uri}")
    private String redirectUri;
    
    /**
     * 인증 코드를 액세스 토큰으로 교환
     */
    public String exchangeCodeForToken(String code) throws IOException {
        String tokenUrl = "https://oauth2.googleapis.com/token";
        
        MultiValueMap<String, String> params = new LinkedMultiValueMap<>();
        params.add("code", code);
        params.add("client_id", clientId);
        params.add("client_secret", clientSecret);
        params.add("redirect_uri", redirectUri);
        params.add("grant_type", "authorization_code");
        
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
        
        HttpEntity<MultiValueMap<String, String>> request = new HttpEntity<>(params, headers);
        
        try {
            ResponseEntity<String> response = restTemplate.postForEntity(tokenUrl, request, String.class);
            JsonNode jsonNode = objectMapper.readTree(response.getBody());
            return jsonNode.get("access_token").asText();
        } catch (Exception e) {
            log.error("토큰 교환 실패", e);
            throw new IOException("Google 토큰 교환 실패: " + e.getMessage());
        }
    }
    
    /**
     * 액세스 토큰으로 사용자 정보 조회
     */
    public GoogleUserInfo getUserInfo(String accessToken) throws IOException {
        String userInfoUrl = "https://www.googleapis.com/oauth2/v2/userinfo";
        
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(accessToken);
        
        HttpEntity<String> request = new HttpEntity<>(headers);
        
        try {
            ResponseEntity<String> response = restTemplate.exchange(
                userInfoUrl, 
                HttpMethod.GET, 
                request, 
                String.class
            );
            
            JsonNode jsonNode = objectMapper.readTree(response.getBody());
            
            GoogleUserInfo userInfo = new GoogleUserInfo();
            userInfo.setId(jsonNode.get("id").asText());
            userInfo.setEmail(jsonNode.get("email").asText());
            userInfo.setName(jsonNode.has("name") ? jsonNode.get("name").asText() : null);
            userInfo.setPicture(jsonNode.has("picture") ? jsonNode.get("picture").asText() : null);
            
            return userInfo;
        } catch (Exception e) {
            log.error("사용자 정보 조회 실패", e);
            throw new IOException("Google 사용자 정보 조회 실패: " + e.getMessage());
        }
    }
    
    /**
     * Google 로그인 또는 회원가입 처리
     */
    @Transactional
    public AuthResponse loginOrRegister(GoogleUserInfo userInfo) {
        // Google ID로 사용자 찾기
        User user = userRepository.findByGoogleId(userInfo.getId())
                .orElseGet(() -> {
                    // 이메일로 기존 사용자 찾기
                    return userRepository.findByEmail(userInfo.getEmail())
                            .map(existingUser -> {
                                // 기존 사용자가 있으면 Google ID 연결
                                existingUser.setGoogleId(userInfo.getId());
                                existingUser.setAuthProvider(User.AuthProvider.GOOGLE);
                                existingUser.setEmailVerified(true); // Google 인증은 이메일 인증으로 간주
                                return userRepository.save(existingUser);
                            })
                            .orElseGet(() -> {
                                // 새 사용자 생성
                                User newUser = User.builder()
                                        .email(userInfo.getEmail())
                                        .name(userInfo.getName())
                                        .googleId(userInfo.getId())
                                        .authProvider(User.AuthProvider.GOOGLE)
                                        .emailVerified(true) // Google 인증은 이메일 인증으로 간주
                                        .credits(0)
                                        .role(User.UserRole.USER)
                                        .build();
                                return userRepository.save(newUser);
                            });
                });
        
        // JWT 토큰 생성
        String token = jwtUtil.generateToken(user.getEmail());
        
        // 응답 생성
        return AuthResponse.builder()
                .token(token)
                .user(AuthResponse.UserDto.builder()
                        .id(user.getId())
                        .email(user.getEmail())
                        .name(user.getName())
                        .credits(user.getCredits())
                        .build())
                .build();
    }
    
    /**
     * Google 사용자 정보 DTO
     */
    @Data
    public static class GoogleUserInfo {
        private String id;
        private String email;
        private String name;
        private String picture;
    }
}

