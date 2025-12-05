package com.bbanana.config;

import lombok.Getter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;

/**
 * 이메일 인증 설정
 * - required: true일 경우 이메일 인증이 필수 (기본값: false - 테스트 편의)
 * - autoVerify: true일 경우 회원가입 시 자동으로 이메일 인증 완료 (기본값: true - 테스트 편의)
 */
@Configuration
@Getter
public class EmailVerificationConfig {
    
    @Value("${email.verification.required:false}")
    private boolean required;
    
    @Value("${email.verification.auto-verify:true}")
    private boolean autoVerify;
    
    /**
     * 이메일 인증이 필수인지 확인
     */
    public boolean isEmailVerificationRequired() {
        return required;
    }
    
    /**
     * 자동 이메일 인증 여부 확인
     */
    public boolean isAutoVerifyEnabled() {
        return autoVerify;
    }
}

