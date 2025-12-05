package com.bbanana.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity
@Table(name = "users")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class User {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    
    @Column(unique = true, nullable = false)
    private String email;
    
    @Column(nullable = true) // 구글 로그인 사용자는 비밀번호가 없을 수 있음
    private String password;
    
    private String name;
    
    /**
     * 구글 OAuth 관련 필드
     */
    @Column(name = "google_id", unique = true)
    private String googleId; // 구글 사용자 ID
    
    @Column(name = "auth_provider")
    @Enumerated(EnumType.STRING)
    @Builder.Default
    private AuthProvider authProvider = AuthProvider.LOCAL; // 로그인 제공자
    
    /**
     * 이메일 인증 관련 필드
     */
    @Column(name = "email_verified", nullable = false)
    @Builder.Default
    private Boolean emailVerified = false;
    
    @Column(name = "email_verification_token")
    private String emailVerificationToken;
    
    @Column(name = "email_verification_token_expires_at")
    private LocalDateTime emailVerificationTokenExpiresAt;
    
    @Column(name = "credits", columnDefinition = "INT DEFAULT 0")
    @Builder.Default
    private Integer credits = 0;
    
    /**
     * 사용자 역할 (권한)
     * - USER: 일반 사용자 (기본값)
     * - ADMIN: 관리자 (특정 유저의 리소스 조회 등 관리 기능 사용 가능)
     */
    @Column(name = "role", nullable = false)
    @Enumerated(EnumType.STRING)
    @Builder.Default
    private UserRole role = UserRole.USER;
    
    @Column(name = "created_at")
    private LocalDateTime createdAt;
    
    /**
     * 사용자 역할 열거형
     */
    public enum UserRole {
        USER,   // 일반 사용자 - 본인의 리소스만 조회 가능
        ADMIN   // 관리자 - 모든 사용자의 리소스 조회 가능
    }
    
    /**
     * 인증 제공자 열거형
     */
    public enum AuthProvider {
        LOCAL,  // 이메일/비밀번호 로그인
        GOOGLE  // 구글 OAuth 로그인
    }
    
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
    
    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
        updatedAt = LocalDateTime.now();
    }
    
    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }
}

