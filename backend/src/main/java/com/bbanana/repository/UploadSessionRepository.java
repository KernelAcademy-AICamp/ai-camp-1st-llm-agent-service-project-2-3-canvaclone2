package com.bbanana.repository;

import com.bbanana.entity.UploadSession;
import com.bbanana.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface UploadSessionRepository extends JpaRepository<UploadSession, Long> {
    Optional<UploadSession> findByUploadId(String uploadId);
    List<UploadSession> findByUserAndStatusOrderByCreatedAtDesc(User user, String status);
    List<UploadSession> findByUserOrderByCreatedAtDesc(User user);
}

