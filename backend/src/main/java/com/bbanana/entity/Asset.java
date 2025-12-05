package com.bbanana.entity;

import com.fasterxml.jackson.annotation.JsonGetter;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity
@Table(name = "assets")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Asset {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    
    @ManyToOne
    @JoinColumn(name = "user_id", nullable = false)
    private User user;
    
    @Column(nullable = false)
    private String mode; // image, video, lipsync, transform
    
    @Column(nullable = false, columnDefinition = "TEXT")
    private String prompt;
    
    @Column(name = "model_id")
    private String modelId;
    
    @Column(name = "file_url")
    private String fileUrl; // 레거시 호환성 (S3 URL 우선, 없으면 Replicate URL)
    
    @Column(name = "thumbnail_url")
    @JsonIgnore // JSON 응답에서는 사용하지 않음 (s3ThumbnailUrl 사용)
    private String thumbnailUrl; // 레거시 호환성 (더 이상 사용하지 않음)
    
    @Column(name = "s3_file_url")
    private String s3FileUrl; // S3 파일 URL
    
    @Column(name = "s3_thumbnail_url")
    private String s3ThumbnailUrl; // S3 썸네일 URL
    
    /**
     * JSON 응답에서 thumbnailUrl로 매핑 (s3ThumbnailUrl 값 반환)
     */
    @JsonGetter("thumbnailUrl")
    public String getThumbnailUrlForJson() {
        return s3ThumbnailUrl;
    }
    
    @Column(name = "aspect_ratio")
    private String aspectRatio; // 비디오/이미지 가로세로 비율 (예: "16:9", "1:1")
    
    @Column(name = "hls_playlist_url")
    private String hlsPlaylistUrl; // HLS 멀티비트레이트 플레이리스트 URL (비디오 전용)
    
    @Column(name = "is_favorite", columnDefinition = "BOOLEAN DEFAULT FALSE")
    @Builder.Default
    private Boolean isFavorite = false;
    
    // 비디오 관련 필드
    @Column(name = "video_encoding_type")
    private String videoEncodingType; // "original", "encoded", "hls"
    
    @Column(name = "category")
    private String category; // 비디오/이미지 카테고리
    
    @Column(name = "original_file_url")
    private String originalFileUrl; // 비디오 원본 파일 URL
    
    @Column(name = "encoded_file_url")
    private String encodedFileUrl; // 인코딩된 비디오 파일 URL
    
    @Column(name = "duration")
    private Integer duration; // 비디오 길이 (초)
    
    @Column(name = "width")
    private Integer width; // 해상도 너비
    
    @Column(name = "height")
    private Integer height; // 해상도 높이
    
    @Column(name = "file_size")
    private Long fileSize; // 파일 크기 (바이트)
    
    @Column(name = "format")
    private String format; // 파일 포맷 (mp4, mov 등)
    
    @Column(name = "codec")
    private String codec; // 코덱 (h264, h265 등)
    
    @Column(name = "status")
    private String status; // 상태 (uploading, processing, ready, failed)
    
    @Column(name = "upload_progress")
    private Integer uploadProgress; // 업로드 진행률 (0-100)
    
    @Column(name = "views", columnDefinition = "INT DEFAULT 0")
    @Builder.Default
    private Integer views = 0; // 조회수
    
    @Column(name = "likes", columnDefinition = "INT DEFAULT 0")
    @Builder.Default
    private Integer likes = 0; // 좋아요 수
    
    @Column(name = "is_public", columnDefinition = "BOOLEAN DEFAULT FALSE")
    @Builder.Default
    private Boolean isPublic = false; // 공개 여부
    
    @Column(name = "storage_provider")
    private String storageProvider; // 스토리지 제공자
    
    @Column(name = "cdn_provider")
    private String cdnProvider; // CDN 제공자
    
    @Column(name = "input_bucket")
    private String inputBucket; // 원본 파일 버킷
    
    @Column(name = "output_bucket")
    private String outputBucket; // 변환된 파일 버킷
    
    @Column(name = "title")
    private String title; // 제목 (비디오용, 이미지는 prompt 사용)
    
    @Column(name = "description", columnDefinition = "TEXT")
    private String description; // 설명
    
    @Column(name = "tags", columnDefinition = "TEXT")
    private String tags; // 태그
    
    @Column(name = "created_at")
    private LocalDateTime createdAt;
    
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

