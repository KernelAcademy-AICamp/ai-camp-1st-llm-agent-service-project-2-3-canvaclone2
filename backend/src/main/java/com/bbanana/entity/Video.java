package com.bbanana.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity
@Table(name = "videos")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Video {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    
    @ManyToOne
    @JoinColumn(name = "user_id", nullable = false)
    private User user;
    
    @Column(name = "title", nullable = false)
    private String title;
    
    @Column(name = "description", columnDefinition = "TEXT")
    private String description;
    
    @Column(name = "category")
    private String category; // 예: entertainment, education, music, gaming 등
    
    @Column(name = "tags", columnDefinition = "TEXT")
    private String tags; // 쉼표로 구분된 태그
    
    @Column(name = "original_file_url", nullable = false)
    private String originalFileUrl; // 원본 파일 S3 URL
    
    @Column(name = "hls_playlist_url")
    private String hlsPlaylistUrl; // HLS m3u8 파일 URL
    
    @Column(name = "thumbnail_url")
    private String thumbnailUrl; // 썸네일 URL
    
    @Column(name = "duration") // 초 단위
    private Integer duration;
    
    @Column(name = "width")
    private Integer width; // 해상도
    
    @Column(name = "height")
    private Integer height; // 해상도
    
    @Column(name = "file_size") // 바이트
    private Long fileSize;
    
    @Column(name = "format")
    private String format; // mp4, mov 등
    
    @Column(name = "codec")
    private String codec; // h264, h265 등
    
    @Column(name = "status")
    private String status; // uploading, processing, ready, failed
    
    @Column(name = "upload_progress")
    private Integer uploadProgress; // 0-100
    
    @Column(name = "views", columnDefinition = "INT DEFAULT 0")
    private Integer views = 0;
    
    @Column(name = "likes", columnDefinition = "INT DEFAULT 0")
    private Integer likes = 0;
    
    @Column(name = "is_public", columnDefinition = "BOOLEAN DEFAULT FALSE")
    private Boolean isPublic = false;
    
    @Column(name = "storage_provider")
    private String storageProvider; // "aws" or "cloudflare"
    
    @Column(name = "cdn_provider")
    private String cdnProvider; // "aws" or "cloudflare"
    
    @Column(name = "input_bucket")
    private String inputBucket; // 원본 파일 저장 버킷
    
    @Column(name = "output_bucket")
    private String outputBucket; // 변환된 파일 저장 버킷
    
    @Column(name = "created_at")
    private LocalDateTime createdAt;
    
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
    
    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
        updatedAt = LocalDateTime.now();
        if (status == null) {
            status = "uploading";
        }
    }
    
    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }
}

