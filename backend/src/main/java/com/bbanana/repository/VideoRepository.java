package com.bbanana.repository;

import com.bbanana.entity.User;
import com.bbanana.entity.Video;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface VideoRepository extends JpaRepository<Video, Long> {
    List<Video> findByUserOrderByCreatedAtDesc(User user);
    List<Video> findByUserAndCategoryOrderByCreatedAtDesc(User user, String category);
    List<Video> findByUserAndStatusOrderByCreatedAtDesc(User user, String status);
    
    // DB 복구용 중복 체크
    boolean existsByOriginalFileUrl(String originalFileUrl);
    
    @Query("SELECT v FROM Video v WHERE v.user = :user AND " +
           "(LOWER(v.title) LIKE LOWER(CONCAT('%', :keyword, '%')) OR " +
           "LOWER(v.description) LIKE LOWER(CONCAT('%', :keyword, '%')) OR " +
           "LOWER(v.tags) LIKE LOWER(CONCAT('%', :keyword, '%'))) " +
           "ORDER BY v.createdAt DESC")
    List<Video> searchByUserAndKeyword(@Param("user") User user, @Param("keyword") String keyword);
    
    @Query("SELECT v FROM Video v WHERE v.user = :user AND " +
           "v.category = :category AND " +
           "(LOWER(v.title) LIKE LOWER(CONCAT('%', :keyword, '%')) OR " +
           "LOWER(v.description) LIKE LOWER(CONCAT('%', :keyword, '%')) OR " +
           "LOWER(v.tags) LIKE LOWER(CONCAT('%', :keyword, '%'))) " +
           "ORDER BY v.createdAt DESC")
    List<Video> searchByUserAndCategoryAndKeyword(
            @Param("user") User user,
            @Param("category") String category,
            @Param("keyword") String keyword
    );
}
