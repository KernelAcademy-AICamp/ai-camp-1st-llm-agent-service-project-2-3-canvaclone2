package com.bbanana.service;

import com.bbanana.config.EmailVerificationConfig;
import com.bbanana.dto.AuthRequest;
import com.bbanana.dto.AuthResponse;
import com.bbanana.entity.User;
import com.bbanana.repository.UserRepository;
import com.bbanana.security.JwtUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.Optional;

@Service
@RequiredArgsConstructor
public class AuthService {
    
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;
    private final EmailVerificationConfig emailVerificationConfig;
    
    public AuthResponse register(AuthRequest request) {
        User user = userRepository.findByEmail(request.getEmail())
                .orElseGet(() -> {
                    User newUser = User.builder()
                            .email(request.getEmail())
                            .password(passwordEncoder.encode(request.getPassword()))
                            .name(request.getName())
                            .credits(100) // 가입 시 크레딧 100개 제공 (테스트용)
                            // 자동 이메일 인증 설정에 따라 인증 여부 결정
                            .emailVerified(emailVerificationConfig.isAutoVerifyEnabled())
                            .build();
                    return userRepository.save(newUser);
                });
        
        String token = jwtUtil.generateToken(user.getEmail());
        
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
    
    public AuthResponse login(AuthRequest request) {
        // 개발 모드: test@test.com은 항상 로그인 가능 (임시)
        User user;
        if ("test@test.com".equals(request.getEmail()) && "password123".equals(request.getPassword())) {
            // 기존 사용자 조회 또는 생성
            user = userRepository.findByEmail(request.getEmail())
                    .orElseGet(() -> {
                        User newUser = User.builder()
                                .email(request.getEmail())
                                .password(passwordEncoder.encode(request.getPassword()))
                                .name("테스트 사용자")
                                .credits(100) // 테스트용 크레딧 많이 설정
                                .build();
                        return userRepository.save(newUser);
                    });
        } else {
            user = userRepository.findByEmail(request.getEmail())
                    .orElseThrow(() -> new RuntimeException("이메일 또는 비밀번호가 올바르지 않습니다."));
            
            if (!passwordEncoder.matches(request.getPassword(), user.getPassword())) {
                throw new RuntimeException("이메일 또는 비밀번호가 올바르지 않습니다.");
            }
        }
        
        String token = jwtUtil.generateToken(user.getEmail());
        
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
    
    public Optional<User> findUserByEmail(String email) {
        return userRepository.findByEmail(email);
    }
}

