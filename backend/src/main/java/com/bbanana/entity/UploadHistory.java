package com.bbanana.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity
@Table(name = "upload_history")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UploadHistory {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    
    @ManyToOne
    @JoinColumn(name = "user_id", nullable = false)
    private User user;
    
    @Column(name = "file_url", nullable = false)
    private String fileUrl;
    
    @Column(name = "resource_type")
    private String resourceType; // image, video, other (리소스 타입)
    
    @Column(name = "category")
    private String category; // modern, fantasy, romance, other (카테고리)
    
    @Column(name = "file_type")
    @Deprecated
    private String fileType; // 기존 호환성을 위해 유지 (deprecated)
    
    @Column(name = "created_at")
    private LocalDateTime createdAt;
    
    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
    }
}

