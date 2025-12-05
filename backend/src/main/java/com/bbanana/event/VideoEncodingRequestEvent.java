package com.bbanana.event;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 동영상 인코딩 요청 이벤트
 * Kafka를 통해 인코딩 Worker로 전송
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class VideoEncodingRequestEvent implements Serializable {
    
    private String s3Url; // S3에 저장된 동영상 URL
    private String s3Key; // S3 키
    private Long userId;
    private String fileName;
    private String storageProvider; // "aws" or "cloudflare"
    private String outputBucket; // 인코딩된 파일 저장 버킷
    private String cdnProvider; // "aws" or "cloudflare"
}

