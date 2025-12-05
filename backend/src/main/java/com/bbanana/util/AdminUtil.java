package com.bbanana.util;

import com.bbanana.entity.User;
import com.bbanana.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

/**
 * 관리자 권한 체크 유틸리티 클래스
 * 
 * 관리자 기능을 사용하기 전에 권한을 확인하는 공통 로직을 제공합니다.
 * - 관리자 권한 확인
 * - 관리자 권한 검증 및 예외 처리
 * - 현재 로그인한 사용자 정보 조회
 */
@Component
@RequiredArgsConstructor
public class AdminUtil {
    
    private final UserRepository userRepository;
    
    /**
     * 현재 로그인한 사용자가 관리자인지 확인
     * 
     * @param authentication 인증 정보 (JWT 토큰에서 추출된 사용자 정보)
     * @return 관리자이면 true, 아니면 false
     * 
     * 동작 방식:
     * 1. 인증 정보가 없으면 false 반환
     * 2. 인증 정보에서 이메일 추출
     * 3. 데이터베이스에서 사용자 조회
     * 4. 사용자의 role이 ADMIN인지 확인
     */
    public boolean isAdmin(Authentication authentication) {
        if (authentication == null) {
            return false;
        }
        
        // 인증 정보에서 이메일 추출 (JWT 토큰의 subject)
        String email = authentication.getName();
        User user = userRepository.findByEmail(email).orElse(null);
        
        // 사용자가 존재하고 역할이 ADMIN인지 확인
        return user != null && user.getRole() == User.UserRole.ADMIN;
    }
    
    /**
     * 관리자 권한 확인 및 예외 발생
     * 
     * 관리자 권한이 필요한 API에서 사용합니다.
     * 관리자가 아니면 RuntimeException을 발생시켜 요청을 차단합니다.
     * 
     * @param authentication 인증 정보
     * @throws RuntimeException 관리자가 아닌 경우 "관리자 권한이 필요합니다." 예외 발생
     * 
     * 사용 예시:
     * - FileController의 관리자 API에서 사용
     * - 관리자가 아닌 사용자가 접근 시 500 에러 반환
     */
    public void requireAdmin(Authentication authentication) {
        if (!isAdmin(authentication)) {
            throw new RuntimeException("관리자 권한이 필요합니다.");
        }
    }
    
    /**
     * 현재 로그인한 사용자 정보 가져오기
     * 
     * 인증 정보에서 이메일을 추출하여 데이터베이스에서 사용자 정보를 조회합니다.
     * 
     * @param authentication 인증 정보
     * @return User 엔티티 (사용자 정보)
     * @throws RuntimeException 로그인하지 않았거나 사용자를 찾을 수 없는 경우
     */
    public User getCurrentUser(Authentication authentication) {
        if (authentication == null) {
            throw new RuntimeException("로그인이 필요합니다.");
        }
        
        String email = authentication.getName();
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("사용자를 찾을 수 없습니다."));
    }
}

