package com.bbanana.repository;

import com.bbanana.entity.UploadHistory;
import com.bbanana.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface UploadHistoryRepository extends JpaRepository<UploadHistory, Long> {
    // 전체 조회
    List<UploadHistory> findByUserOrderByCreatedAtDesc(User user);
    
    // 리소스 타입별 조회
    List<UploadHistory> findByUserAndResourceTypeOrderByCreatedAtDesc(User user, String resourceType);
    
    // 카테고리별 조회
    List<UploadHistory> findByUserAndCategoryOrderByCreatedAtDesc(User user, String category);
    
    // 리소스 타입 + 카테고리별 조회
    List<UploadHistory> findByUserAndResourceTypeAndCategoryOrderByCreatedAtDesc(
            User user, String resourceType, String category);
    
    // 기존 호환성을 위한 메서드 (deprecated)
    @Deprecated
    List<UploadHistory> findByUserAndFileTypeOrderByCreatedAtDesc(User user, String fileType);
}

