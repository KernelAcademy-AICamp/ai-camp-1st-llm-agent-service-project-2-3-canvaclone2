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
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Slf4j
public class AwsS3StorageProvider implements StorageProvider {
    
    @Value("${aws.s3.access-key:}")
    private String accessKey;
    
    @Value("${aws.s3.secret-key:}")
    private String secretKey;
    
    @Value("${aws.s3.region:ap-northeast-2}")
    private String region;
    
    @Value("${aws.cloudfront.domain:}")
    private String cloudfrontDomain;
    
    private S3Client s3Client;
    private S3Presigner s3Presigner;
    
    private S3Client getS3Client() {
        if (s3Client == null) {
            AwsBasicCredentials awsCreds = AwsBasicCredentials.create(accessKey, secretKey);
            s3Client = S3Client.builder()
                    .region(Region.of(region))
                    .credentialsProvider(StaticCredentialsProvider.create(awsCreds))
                    .build();
        }
        return s3Client;
    }
    
    private S3Presigner getS3Presigner() {
        if (s3Presigner == null) {
            AwsBasicCredentials awsCreds = AwsBasicCredentials.create(accessKey, secretKey);
            s3Presigner = S3Presigner.builder()
                    .region(Region.of(region))
                    .credentialsProvider(StaticCredentialsProvider.create(awsCreds))
                    .build();
        }
        return s3Presigner;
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
                getS3Presigner().presignPutObject(presignRequest);
        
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
        
        PresignedGetObjectRequest presignedRequest = getS3Presigner().presignGetObject(presignRequest);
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
        
        PresignedUploadPartRequest presignedRequest = getS3Presigner().presignUploadPart(presignRequest);
        return presignedRequest.url().toString();
    }
    
    @Override
    public String initiateMultipartUpload(String bucketName, String key) {
        CreateMultipartUploadRequest createRequest = CreateMultipartUploadRequest.builder()
                .bucket(bucketName)
                .key(key)
                .build();
        
        CreateMultipartUploadResponse response = getS3Client().createMultipartUpload(createRequest);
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
            
            UploadPartResponse response = getS3Client().uploadPart(uploadPartRequest, 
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
        
        getS3Client().completeMultipartUpload(completeRequest);
        
        // 파일 업로드 후 S3 URL 반환 (클라이언트용)
        return getS3Url(bucketName, key);
    }
    
    @Override
    public InputStream downloadFile(String bucketName, String key) {
        GetObjectRequest getObjectRequest = GetObjectRequest.builder()
                .bucket(bucketName)
                .key(key)
                .build();
        
        ResponseInputStream<GetObjectResponse> response = getS3Client().getObject(getObjectRequest);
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
            getS3Client().putObject(putObjectRequest, filePath);
            // 파일 업로드 후 S3 URL 반환 (클라이언트용)
            return getS3Url(bucketName, key);
        } catch (Exception e) {
            log.error("Failed to upload file to S3: {}", e.getMessage(), e);
            throw new RuntimeException("Failed to upload file to S3", e);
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
        return "aws";
    }
    
    @Override
    public String getFileUrl(String bucketName, String key) {
        // CloudFront 도메인이 설정되어 있으면 CloudFront URL 사용
        if (cloudfrontDomain != null && !cloudfrontDomain.isEmpty()) {
            return String.format("https://%s/%s", cloudfrontDomain, key);
        }
        
        // CloudFront가 없으면 기존 S3 URL 사용 (하위 호환성)
        return String.format("https://%s.s3.%s.amazonaws.com/%s", bucketName, region, key);
    }
    
    @Override
    public String getS3Url(String bucketName, String key) {
        // 순수 S3 URL 생성 (CloudFront URL 아님)
        return String.format("https://%s.s3.%s.amazonaws.com/%s", bucketName, region, key);
    }
}

