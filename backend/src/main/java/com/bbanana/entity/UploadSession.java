package com.bbanana.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity
@Table(name = "upload_sessions")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UploadSession {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    
    @ManyToOne
    @JoinColumn(name = "user_id", nullable = false)
    private User user;
    
    @Column(name = "upload_id", nullable = false, unique = true)
    private String uploadId; // S3 멀티파트 업로드 ID
    
    @Column(name = "asset_id")
    private Long assetId; // Asset 엔티티 ID (비디오 업로드 시 사용)
    
    @Column(name = "video_id")
    @Deprecated
    private Long videoId; // 레거시 호환성 (마이그레이션 후 제거 예정)
    
    @Column(name = "file_name", nullable = false)
    private String fileName;
    
    @Column(name = "file_size", nullable = false)
    private Long fileSize;
    
    @Column(name = "chunk_size")
    private Long chunkSize; // 청크 크기 (바이트)
    
    @Column(name = "total_chunks")
    private Integer totalChunks; // 전체 청크 수
    
    @Column(name = "uploaded_chunks")
    private Integer uploadedChunks = 0; // 업로드 완료된 청크 수
    
    @Column(name = "status")
    private String status; // uploading, completed, cancelled, failed
    
    @Column(name = "s3_key")
    private String s3Key; // S3 객체 키
    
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

