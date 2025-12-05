package com.bbanana.service.storage;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.*;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PresignedGetObjectRequest;
import software.amazon.awssdk.services.s3.presigner.model.PresignedUploadPartRequest;
import software.amazon.awssdk.services.s3.presigner.model.UploadPartPresignRequest;

import java.io.InputStream;
import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Cloudflare R2 Storage Provider
 * R2는 S3 호환 API를 제공하므로 AWS SDK를 그대로 사용
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class CloudflareR2StorageProvider implements StorageProvider {
    
    @Value("${cloudflare.r2.account-id:}")
    private String accountId;
    
    @Value("${cloudflare.r2.access-key-id:}")
    private String accessKeyId;
    
    @Value("${cloudflare.r2.secret-access-key:}")
    private String secretAccessKey;
    
    @Value("${cloudflare.r2.endpoint:}")
    private String endpoint;
    
    private S3Client r2Client;
    private S3Presigner r2Presigner;
    
    private S3Client getR2Client() {
        if (r2Client == null) {
            AwsBasicCredentials awsCreds = AwsBasicCredentials.create(accessKeyId, secretAccessKey);
            r2Client = S3Client.builder()
                    .endpointOverride(URI.create(endpoint))
                    .region(Region.of("auto")) // R2는 region이 "auto"
                    .credentialsProvider(StaticCredentialsProvider.create(awsCreds))
                    .build();
        }
        return r2Client;
    }
    
    private S3Presigner getR2Presigner() {
        if (r2Presigner == null) {
            AwsBasicCredentials awsCreds = AwsBasicCredentials.create(accessKeyId, secretAccessKey);
            r2Presigner = S3Presigner.builder()
                    .endpointOverride(URI.create(endpoint))
                    .region(Region.of("auto"))
                    .credentialsProvider(StaticCredentialsProvider.create(awsCreds))
                    .build();
        }
        return r2Presigner;
    }
    
    @Override
    public String generatePresignedUploadUrl(String bucketName, String key, int expirationMinutes) {
        PutObjectRequest putObjectRequest = PutObjectRequest.builder()
                .bucket(bucketName)
                .key(key)
                .build();
        
        software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest presignRequest =
                software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest.builder()
                        .signatureDuration(Duration.ofMinutes(expirationMinutes))
                        .putObjectRequest(putObjectRequest)
                        .build();
        
        software.amazon.awssdk.services.s3.presigner.model.PresignedPutObjectRequest presignedRequest =
                getR2Presigner().presignPutObject(presignRequest);
        
        return presignedRequest.url().toString();
    }
    
    @Override
    public String generatePresignedDownloadUrl(String bucketName, String key, int expirationMinutes) {
        GetObjectRequest getObjectRequest = GetObjectRequest.builder()
                .bucket(bucketName)
                .key(key)
                .build();
        
        GetObjectPresignRequest presignRequest = GetObjectPresignRequest.builder()
                .signatureDuration(Duration.ofMinutes(expirationMinutes))
                .getObjectRequest(getObjectRequest)
                .build();
        
        PresignedGetObjectRequest presignedRequest = getR2Presigner().presignGetObject(presignRequest);
        return presignedRequest.url().toString();
    }
    
    @Override
    public String generatePresignedUrlForPart(String bucketName, String key, String uploadId, int partNumber, int expirationMinutes) {
        UploadPartRequest uploadPartRequest = UploadPartRequest.builder()
                .bucket(bucketName)
                .key(key)
                .uploadId(uploadId)
                .partNumber(partNumber)
                .build();
        
        UploadPartPresignRequest presignRequest = UploadPartPresignRequest.builder()
                .signatureDuration(Duration.ofMinutes(expirationMinutes))
                .uploadPartRequest(uploadPartRequest)
                .build();
        
        PresignedUploadPartRequest presignedRequest = getR2Presigner().presignUploadPart(presignRequest);
        return presignedRequest.url().toString();
    }
    
    @Override
    public String initiateMultipartUpload(String bucketName, String key) {
        CreateMultipartUploadRequest createRequest = CreateMultipartUploadRequest.builder()
                .bucket(bucketName)
                .key(key)
                .build();
        
        CreateMultipartUploadResponse response = getR2Client().createMultipartUpload(createRequest);
        return response.uploadId();
    }
    
    @Override
    public String uploadPart(String bucketName, String key, String uploadId, int partNumber, java.io.InputStream inputStream, long partSize) {
        try {
            UploadPartRequest uploadPartRequest = UploadPartRequest.builder()
                    .bucket(bucketName)
                    .key(key)
                    .uploadId(uploadId)
                    .partNumber(partNumber)
                    .build();
            
            UploadPartResponse response = getR2Client().uploadPart(uploadPartRequest, 
                    software.amazon.awssdk.core.sync.RequestBody.fromInputStream(inputStream, partSize));
            
            return response.eTag();
        } catch (Exception e) {
            throw new RuntimeException("Failed to upload part: " + e.getMessage(), e);
        }
    }
    
    @Override
    public String completeMultipartUpload(String bucketName, String key, String uploadId, Map<Integer, String> partETags) {
        List<CompletedPart> completedParts = new ArrayList<>();
        for (Map.Entry<Integer, String> entry : partETags.entrySet()) {
            completedParts.add(CompletedPart.builder()
                    .partNumber(entry.getKey())
                    .eTag(entry.getValue())
                    .build());
        }
        
        CompleteMultipartUploadRequest completeRequest = CompleteMultipartUploadRequest.builder()
                .bucket(bucketName)
                .key(key)
                .uploadId(uploadId)
                .multipartUpload(CompletedMultipartUpload.builder()
                        .parts(completedParts)
                        .build())
                .build();
        
        getR2Client().completeMultipartUpload(completeRequest);
        
        // R2 파일 URL 생성 (Public URL 또는 CDN URL)
        // 실제로는 CDN을 통해 제공되므로 CDN URL을 반환해야 함
        return String.format("https://%s.r2.dev/%s", bucketName, key);
    }
    
    @Override
    public InputStream downloadFile(String bucketName, String key) {
        GetObjectRequest getObjectRequest = GetObjectRequest.builder()
                .bucket(bucketName)
                .key(key)
                .build();
        
        ResponseInputStream<GetObjectResponse> response = getR2Client().getObject(getObjectRequest);
        return response;
    }
    
    @Override
    public String uploadFile(String bucketName, String key, Path filePath, String contentType) {
        // 파일 타입에 따라 캐시 시간 설정
        String cacheControl = getCacheControlForFile(key, contentType);
        
        PutObjectRequest.Builder requestBuilder = PutObjectRequest.builder()
                .bucket(bucketName)
                .key(key)
                .contentType(contentType);
        
        if (cacheControl != null) {
            requestBuilder.cacheControl(cacheControl);
        }
        
        PutObjectRequest putObjectRequest = requestBuilder.build();
        
        try {
            getR2Client().putObject(putObjectRequest, filePath);
            // R2 Public URL 또는 CDN URL 반환
            return String.format("https://%s.r2.dev/%s", bucketName, key);
        } catch (Exception e) {
            log.error("Failed to upload file to R2: {}", e.getMessage(), e);
            throw new RuntimeException("Failed to upload file to R2", e);
        }
    }
    
    /**
     * 파일 타입에 따라 적절한 Cache-Control 헤더 반환
     * HLS 세그먼트(.ts)는 변경되지 않으므로 긴 캐시 시간 설정
     * HLS 플레이리스트(.m3u8)는 짧은 캐시 시간 설정
     */
    private String getCacheControlForFile(String key, String contentType) {
        // HLS 세그먼트 파일 (.ts) - 1년 캐시 (변경되지 않음)
        if (key.endsWith(".ts") || "video/mp2t".equals(contentType)) {
            return "public, max-age=31536000, immutable"; // 1년
        }
        
        // HLS 플레이리스트 파일 (.m3u8) - 1시간 캐시
        if (key.endsWith(".m3u8") || "application/vnd.apple.mpegurl".equals(contentType)) {
            return "public, max-age=3600"; // 1시간
        }
        
        // 이미지 파일 - 1년 캐시
        if (contentType != null && contentType.startsWith("image/")) {
            return "public, max-age=31536000, immutable"; // 1년
        }
        
        // 비디오 파일 (MP4 등) - 1년 캐시
        if (contentType != null && contentType.startsWith("video/")) {
            return "public, max-age=31536000, immutable"; // 1년
        }
        
        // 기본값: 1시간 캐시
        return "public, max-age=3600";
    }
    
    @Override
    public String getProviderName() {
        return "cloudflare";
    }
    
    @Override
    public String getFileUrl(String bucketName, String key) {
        // Cloudflare R2 직접 URL 생성 (만료되지 않음, Public 접근 가능해야 함)
        return String.format("https://%s.r2.dev/%s", bucketName, key);
    }
    
    @Override
    public String getS3Url(String bucketName, String key) {
        // 순수 R2 URL 생성 (CloudFront/CDN URL 아님)
        return String.format("https://%s.r2.dev/%s", bucketName, key);
    }
}

