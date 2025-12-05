package com.bbanana.event;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 비디오 업로드 완료 이벤트
 * Kafka를 통해 변환 서버로 전송
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class VideoUploadCompletedEvent implements Serializable {
    
    private Long videoId; // 레거시 호환성 (deprecated, assetId 사용)
    private Long assetId; // Asset ID (우선 사용)
    private String originalFileUrl;
    private String inputBucket;
    private String outputBucket;
    private String storageProvider; // "aws" or "cloudflare"
    private String cdnProvider; // "aws" or "cloudflare"
    private String s3Key; // S3/R2 키
    private Long userId;
    private String fileName;
    private Long fileSize;
    private Boolean enableHlsConversion;
}

