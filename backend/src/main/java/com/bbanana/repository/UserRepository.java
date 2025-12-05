package com.bbanana.repository;

import com.bbanana.entity.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Optional;

@Repository
public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByEmail(String email);
    boolean existsByEmail(String email);
    
    // 이메일 인증 토큰으로 사용자 찾기
    Optional<User> findByEmailVerificationToken(String token);
    
    // Google ID로 사용자 찾기
    Optional<User> findByGoogleId(String googleId);
    
    Long countByCreatedAtAfter(LocalDateTime date);
    
    Page<User> findByEmailContainingOrNameContaining(String email, String name, Pageable pageable);
}

