package com.bbanana.repository;

import com.bbanana.entity.Asset;
import com.bbanana.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface AssetRepository extends JpaRepository<Asset, Long> {
    List<Asset> findByUserOrderByCreatedAtDesc(User user);
    List<Asset> findByUserAndModeOrderByCreatedAtDesc(User user, String mode);
    List<Asset> findByUserAndIsFavoriteTrueOrderByCreatedAtDesc(User user);
    List<Asset> findByUserIdOrderByCreatedAtDesc(Long userId);
    List<Asset> findAllByOrderByCreatedAtDesc();
    List<Asset> findByModeOrderByCreatedAtDesc(String mode);
    
    // 비디오 관련 필터링
    List<Asset> findByUserAndModeAndCategoryOrderByCreatedAtDesc(User user, String mode, String category);
    List<Asset> findByUserAndModeAndStatusOrderByCreatedAtDesc(User user, String mode, String status);
    List<Asset> findByUserAndModeAndVideoEncodingTypeOrderByCreatedAtDesc(User user, String mode, String videoEncodingType);
    
    // 검색 쿼리 (제목, 설명, 태그로 검색)
    @Query("SELECT a FROM Asset a WHERE a.user = :user AND a.mode = :mode AND " +
           "(LOWER(a.title) LIKE LOWER(CONCAT('%', :keyword, '%')) OR " +
           "LOWER(a.description) LIKE LOWER(CONCAT('%', :keyword, '%')) OR " +
           "LOWER(a.tags) LIKE LOWER(CONCAT('%', :keyword, '%')) OR " +
           "LOWER(a.prompt) LIKE LOWER(CONCAT('%', :keyword, '%'))) " +
           "ORDER BY a.createdAt DESC")
    List<Asset> searchByUserAndModeAndKeyword(@Param("user") User user, @Param("mode") String mode, @Param("keyword") String keyword);
    
    @Query("SELECT a FROM Asset a WHERE a.user = :user AND a.mode = :mode AND " +
           "a.category = :category AND " +
           "(LOWER(a.title) LIKE LOWER(CONCAT('%', :keyword, '%')) OR " +
           "LOWER(a.description) LIKE LOWER(CONCAT('%', :keyword, '%')) OR " +
           "LOWER(a.tags) LIKE LOWER(CONCAT('%', :keyword, '%')) OR " +
           "LOWER(a.prompt) LIKE LOWER(CONCAT('%', :keyword, '%'))) " +
           "ORDER BY a.createdAt DESC")
    List<Asset> searchByUserAndModeAndCategoryAndKeyword(
            @Param("user") User user,
            @Param("mode") String mode,
            @Param("category") String category,
            @Param("keyword") String keyword
    );
    
    // DB 복구용 중복 체크
    boolean existsByS3FileUrl(String s3FileUrl);
    boolean existsByFileUrl(String fileUrl);
    boolean existsByOriginalFileUrl(String originalFileUrl);
    List<Asset> findByFileUrl(String fileUrl);
    List<Asset> findByS3FileUrl(String s3FileUrl);
    List<Asset> findByOriginalFileUrl(String originalFileUrl);

    // Paged variants for infinite scrolling
    Page<Asset> findByUserOrderByCreatedAtDesc(User user, Pageable pageable);
    Page<Asset> findByUserAndModeOrderByCreatedAtDesc(User user, String mode, Pageable pageable);
    Page<Asset> findByUserAndIsFavoriteTrueOrderByCreatedAtDesc(User user, Pageable pageable);
    Page<Asset> findAllByOrderByCreatedAtDesc(Pageable pageable);
    Page<Asset> findByModeOrderByCreatedAtDesc(String mode, Pageable pageable);
    Page<Asset> findByUserAndModeAndCategoryOrderByCreatedAtDesc(User user, String mode, String category, Pageable pageable);
    Page<Asset> findByUserAndModeAndStatusOrderByCreatedAtDesc(User user, String mode, String status, Pageable pageable);
    
    // Creator Lounge용 - 모든 유저의 즐겨찾기한 Asset 조회
    Page<Asset> findByIsFavoriteTrueOrderByCreatedAtDesc(Pageable pageable);
    Page<Asset> findByIsFavoriteTrueAndModeOrderByCreatedAtDesc(String mode, Pageable pageable);
    
    // 통계용
    long countByMode(String mode);
}
