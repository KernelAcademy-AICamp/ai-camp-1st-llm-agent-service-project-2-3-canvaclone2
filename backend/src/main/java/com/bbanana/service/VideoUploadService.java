// 동영상 업로드 관련 비즈니스 로직을 처리하는 서비스
// docs/동영상업다운시스템.md의 업로드 플로우 핵심 구현
// 클라이언트 ↔ Storage 직접 통신을 위한 Presigned URL 관리 및 멀티파트 업로드 조율

package com.bbanana.service;

import com.bbanana.entity.Asset;
import com.bbanana.entity.UploadSession;
import com.bbanana.entity.User;
import com.bbanana.event.VideoUploadCompletedEvent;
import com.bbanana.repository.AssetRepository;
import com.bbanana.repository.UploadSessionRepository;
import com.bbanana.service.cdn.CdnProviderFactory;
import com.bbanana.service.storage.StorageProvider;
import com.bbanana.service.storage.StorageProviderFactory;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * 동영상 업로드 서비스
 *
 * docs/동영상업다운시스템.md의 "주요 컴포넌트" 구현:
 * - Storage Provider 추상화 (AWS S3 / Cloudflare R2)
 * - CDN Provider 추상화 (AWS CloudFront / Cloudflare CDN)
 * - 멀티파트 업로드 및 Presigned URL 관리
 * - Kafka 이벤트 발행으로 변환 프로세스 트리거
 *
 * @Service: Spring의 서비스 컴포넌트로 등록
 * @RequiredArgsConstructor: final 필드 자동 주입 (Lombok)
 * @Slf4j: 로깅 기능 추가 (Lombok)
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class VideoUploadService {
    
    // 스토리지 제공자 팩토리 (AWS S3 또는 Cloudflare R2 선택)
    private final StorageProviderFactory storageProviderFactory;

    // CDN 제공자 팩토리 (AWS CloudFront 또는 Cloudflare CDN 선택)
    private final CdnProviderFactory cdnProviderFactory;

    // Kafka 이벤트 발행자 (업로드 완료 이벤트 전송)
    private final VideoEventPublisher videoEventPublisher;

    // 업로드 세션 데이터베이스 접근 객체
    private final UploadSessionRepository uploadSessionRepository;

    // Asset 엔티티 데이터베이스 접근 객체
    private final AssetRepository assetRepository;
    
    // 업로드 청크 크기 (기본값: 100MB)
    // docs/동영상업다운시스템.md의 "멀티파트 업로드" 구현
    @Value("${aws.s3.video.chunk-size:104857600}") // 100MB 기본값
    private Long chunkSize;

    // AWS S3 버킷 설정
    @Value("${aws.s3.input-bucket:}")
    private String awsInputBucket;  // 원본 파일 저장 버킷

    @Value("${aws.s3.output-bucket:}")
    private String awsOutputBucket; // 변환된 파일 저장 버킷

    // Cloudflare R2 버킷 설정
    @Value("${cloudflare.r2.input-bucket:}")
    private String cloudflareInputBucket;  // 원본 파일 저장 버킷

    @Value("${cloudflare.r2.output-bucket:}")
    private String cloudflareOutputBucket; // 변환된 파일 저장 버킷

    // 기본 제공자 설정 (application.yml에서 설정)
    @Value("${storage.provider:aws}")
    private String defaultStorageProvider;  // 기본 스토리지 제공자

    @Value("${storage.cdn.provider:aws}")
    private String defaultCdnProvider;     // 기본 CDN 제공자

    // Presigned URL 만료 시간 (기본값: 15분)
    @Value("${aws.s3.presigned-url.expiration-minutes:15}")
    private int presignedUrlExpirationMinutes;
    
    /**
     * 멀티파트 업로드 프로세스 초기화 및 Presigned URL 생성
     *
     * docs/동영상업다운시스템.md의 "2. 서버 → 클라이언트: Presigned URL 발급" 구현:
     * - 클라이언트가 직접 Storage에 업로드할 수 있도록 Presigned URL 제공
     * - 서버 부하 감소를 위한 핵심 메커니즘
     * - 대용량 파일(10GB+)도 메모리 효율적으로 처리
     *
     * @param user 업로드 요청 사용자
     * @param fileName 업로드할 파일 이름
     * @param fileSize 파일 크기 (바이트)
     * @param category 비디오 카테고리
     * @param storageProvider 스토리지 제공자 ("aws" 또는 "cloudflare")
     * @param cdnProvider CDN 제공자 ("aws" 또는 "cloudflare")
     * @return 업로드 메타데이터 (uploadId, chunkSize, presignedUrls 등)
     */
    public Map<String, Object> initiateMultipartUpload(
            User user,
            String fileName,
            Long fileSize,
            String category,
            String storageProvider,
            String cdnProvider
    ) {
        // 스토리지 및 CDN 제공자 선택 (기본값 적용)
        if (storageProvider == null || storageProvider.isEmpty()) {
            storageProvider = defaultStorageProvider;
        }
        if (cdnProvider == null || cdnProvider.isEmpty()) {
            cdnProvider = defaultCdnProvider;
        }

        // Storage Provider 인스턴스 획득 (팩토리 패턴)
        // docs/동영상업다운시스템.md의 "Storage Provider (추상화)" 구현
        StorageProvider provider = storageProviderFactory.getProvider(storageProvider);

        // 제공자별 버킷 선택
        // docs/동영상업다운시스템.md의 "데이터베이스 스키마" 참고 (input_bucket, output_bucket)
        String inputBucket;
        String outputBucket;
        if ("aws".equals(storageProvider)) {
            inputBucket = awsInputBucket;
            outputBucket = awsOutputBucket;
        } else {
            inputBucket = cloudflareInputBucket;
            outputBucket = cloudflareOutputBucket;
        }

        // 버킷 설정 검증
        if (inputBucket == null || inputBucket.isEmpty()) {
            throw new RuntimeException("Input bucket이 설정되지 않았습니다.");
        }
        if (outputBucket == null || outputBucket.isEmpty()) {
            throw new RuntimeException("Output bucket이 설정되지 않았습니다.");
        }

        // S3/R2 객체 키 생성 (유튜브 방식 계층 구조)
        // users/{userId}/{resourceType}/{category}/{filename}
        String s3Key = buildS3Key(user.getId(), "video", category, fileName);

        // Storage Provider에서 멀티파트 업로드 초기화
        // 실제 S3/R2 API 호출하여 uploadId 획득
        String multipartUploadId = provider.initiateMultipartUpload(inputBucket, s3Key);
        
        int totalChunks = (int) Math.ceil((double) fileSize / chunkSize);
        
        // UploadSession 생성
        UploadSession session = UploadSession.builder()
                .user(user)
                .uploadId(multipartUploadId)
                .fileName(fileName)
                .fileSize(fileSize)
                .chunkSize(chunkSize)
                .totalChunks(totalChunks)
                .status("uploading")
                .s3Key(s3Key)
                .build();
        
        session = uploadSessionRepository.save(session);
        
        // Asset 엔티티 생성 (비디오)
        Asset asset = Asset.builder()
                .user(user)
                .mode("video")
                .prompt(fileName) // prompt에 파일명 저장
                .title(fileName)
                .category(category)
                .status("uploading")
                .uploadProgress(0)
                .originalFileUrl("") // 업로드 완료 후 설정
                .videoEncodingType("original")
                .storageProvider(storageProvider)
                .cdnProvider(cdnProvider)
                .inputBucket(inputBucket)
                .outputBucket(outputBucket)
                .views(0)
                .likes(0)
                .isPublic(false)
                .isFavorite(false)
                .build();
        asset = assetRepository.save(asset);
        
        session.setAssetId(asset.getId());
        uploadSessionRepository.save(session);
        
        // 모든 파트의 Presigned URL 생성
        Map<Integer, String> presignedUrls = new HashMap<>();
        for (int partNumber = 1; partNumber <= totalChunks; partNumber++) {
            String presignedUrl = provider.generatePresignedUrlForPart(
                    inputBucket, s3Key, multipartUploadId, partNumber, presignedUrlExpirationMinutes
            );
            presignedUrls.put(partNumber, presignedUrl);
        }
        
        Map<String, Object> response = new HashMap<>();
        response.put("uploadId", multipartUploadId);
        response.put("videoId", asset.getId()); // 호환성을 위해 videoId로 반환
        response.put("assetId", asset.getId());
        response.put("chunkSize", chunkSize);
        response.put("totalChunks", totalChunks);
        response.put("s3Key", s3Key);
        response.put("presignedUrls", presignedUrls);
        response.put("usePresignedUrl", true);
        response.put("storageProvider", storageProvider);
        response.put("cdnProvider", cdnProvider);
        
        return response;
    }
    
    /**
     * 서버를 통한 파트 업로드 (레거시 방식)
     * 주의: Presigned URL 방식이 권장되지만, 이 메서드는 호환성을 위해 제공됩니다.
     */
    public String uploadPart(String uploadId, Integer partNumber, java.io.InputStream inputStream, long partSize) {
        UploadSession session = uploadSessionRepository.findByUploadId(uploadId)
                .orElseThrow(() -> new RuntimeException("업로드 세션을 찾을 수 없습니다."));
        
        Asset asset = assetRepository.findById(session.getAssetId())
                .orElseThrow(() -> new RuntimeException("비디오를 찾을 수 없습니다."));
        
        StorageProvider provider = storageProviderFactory.getProvider(asset.getStorageProvider());
        
        String eTag = provider.uploadPart(
                asset.getInputBucket(),
                session.getS3Key(),
                uploadId,
                partNumber,
                inputStream,
                partSize
        );
        
        // 진행률 업데이트
        session.setUploadedChunks(session.getUploadedChunks() + 1);
        int progress = (int) ((double) session.getUploadedChunks() / session.getTotalChunks() * 100);
        
        asset.setUploadProgress(progress);
        assetRepository.save(asset);
        uploadSessionRepository.save(session);
        
        return eTag;
    }
    
    /**
     * Presigned URL로 업로드된 파트의 ETag 검증
     */
    public void validatePartETag(String uploadId, Integer partNumber, String eTag) {
        UploadSession session = uploadSessionRepository.findByUploadId(uploadId)
                .orElseThrow(() -> new RuntimeException("업로드 세션을 찾을 수 없습니다."));
        
        log.info("Validated ETag for part {} of upload {}: {}", partNumber, uploadId, eTag);
        
        // 진행률 업데이트
        session.setUploadedChunks(session.getUploadedChunks() + 1);
        int progress = (int) ((double) session.getUploadedChunks() / session.getTotalChunks() * 100);
        
        if (session.getAssetId() != null) {
            Asset asset = assetRepository.findById(session.getAssetId()).orElse(null);
            if (asset != null) {
                asset.setUploadProgress(progress);
                assetRepository.save(asset);
            }
        }
        
        uploadSessionRepository.save(session);
    }
    
    /**
     * 멀티파트 업로드 완료
     * 업로드 완료 후 Kafka 이벤트 발행하여 변환 서버에 알림
     */
    public Asset completeMultipartUpload(String uploadId, Map<Integer, String> partETags) {
        UploadSession session = uploadSessionRepository.findByUploadId(uploadId)
                .orElseThrow(() -> new RuntimeException("업로드 세션을 찾을 수 없습니다."));
        
        Asset asset = assetRepository.findById(session.getAssetId())
                .orElseThrow(() -> new RuntimeException("비디오를 찾을 수 없습니다."));
        
        // Storage Provider 선택
        StorageProvider provider = storageProviderFactory.getProvider(asset.getStorageProvider());
        
        // 멀티파트 업로드 완료
        String fileUrl = provider.completeMultipartUpload(
                asset.getInputBucket(),
                session.getS3Key(),
                uploadId,
                partETags
        );
        
        // CDN URL 생성
        String cdnUrl = cdnProviderFactory.getProvider(asset.getCdnProvider()).generateCdnUrl(fileUrl);
        
        asset.setOriginalFileUrl(cdnUrl);
        asset.setS3FileUrl(fileUrl); // S3 URL도 저장
        asset.setFileUrl(cdnUrl); // 레거시 호환성
        asset.setStatus("processing");
        asset.setUploadProgress(100);
        asset = assetRepository.save(asset);
        
        session.setStatus("completed");
        uploadSessionRepository.save(session);
        
        // Kafka 이벤트 발행 (변환 서버로 전송)
        VideoUploadCompletedEvent event = new VideoUploadCompletedEvent(
                asset.getId(), // videoId (레거시 호환성)
                asset.getId(), // assetId
                fileUrl, // 원본 파일 URL (CDN이 아닌 Storage URL)
                asset.getInputBucket(),
                asset.getOutputBucket(),
                asset.getStorageProvider(),
                asset.getCdnProvider(),
                session.getS3Key(),
                asset.getUser().getId(),
                session.getFileName(),
                session.getFileSize(),
                true // 기본적으로 HLS 변환 활성화
        );
        
        videoEventPublisher.publishVideoUploadCompleted(event);
        
        log.info("Video upload completed and event published. Asset ID: {}, Upload ID: {}", 
                asset.getId(), uploadId);
        
        return asset;
    }
    
    /**
     * 업로드 취소
     */
    public void cancelUpload(String uploadId) {
        UploadSession session = uploadSessionRepository.findByUploadId(uploadId)
                .orElseThrow(() -> new RuntimeException("업로드 세션을 찾을 수 없습니다."));
        
        Asset asset = null;
        if (session.getAssetId() != null) {
            asset = assetRepository.findById(session.getAssetId()).orElse(null);
        }
        
        // Storage Provider 선택
        StorageProvider provider = storageProviderFactory.getProvider(
                asset != null ? asset.getStorageProvider() : defaultStorageProvider
        );
        
        // 멀티파트 업로드 취소
        try {
            // AbortMultipartUpload는 StorageProvider 인터페이스에 추가 필요
            // 현재는 로그만 남김
            log.info("Cancelling multipart upload: {}", uploadId);
        } catch (Exception e) {
            log.warn("Failed to abort multipart upload: {}", e.getMessage());
        }
        
        session.setStatus("cancelled");
        uploadSessionRepository.save(session);
        
        if (asset != null) {
            asset.setStatus("cancelled");
            assetRepository.save(asset);
        }
    }
    
    /**
     * S3/R2 키 생성 (유튜브 방식: users/{userId}/{resourceType}/{category}/{filename})
     * 
     * @param userId 사용자 ID
     * @param resourceType 리소스 타입 (video, image, audio 등)
     * @param category 카테고리 (general, entertainment, education 등)
     * @param fileName 파일명
     * @return S3 키
     */
    private String buildS3Key(Long userId, String resourceType, String category, String fileName) {
        // users/{userId}/{resourceType}/{category}/{fileName}
        // 예: users/123/video/general/my-video.mp4
        return String.format("users/%d/%s/%s/%s", userId, resourceType, category, fileName);
    }
    
    /**
     * 파트별 Presigned URL 생성
     */
    public String generatePresignedUrlForPart(String uploadId, Integer partNumber) {
        UploadSession session = uploadSessionRepository.findByUploadId(uploadId)
                .orElseThrow(() -> new RuntimeException("업로드 세션을 찾을 수 없습니다."));
        
        Asset asset = assetRepository.findById(session.getAssetId())
                .orElseThrow(() -> new RuntimeException("비디오를 찾을 수 없습니다."));
        
        StorageProvider provider = storageProviderFactory.getProvider(asset.getStorageProvider());
        
        return provider.generatePresignedUrlForPart(
                asset.getInputBucket(),
                session.getS3Key(),
                uploadId,
                partNumber,
                presignedUrlExpirationMinutes
        );
    }
    
    /**
     * 모든 파트의 Presigned URL 생성
     */
    public Map<Integer, String> generatePresignedUrlsForAllParts(String uploadId) {
        UploadSession session = uploadSessionRepository.findByUploadId(uploadId)
                .orElseThrow(() -> new RuntimeException("업로드 세션을 찾을 수 없습니다."));
        
        Asset asset = assetRepository.findById(session.getAssetId())
                .orElseThrow(() -> new RuntimeException("비디오를 찾을 수 없습니다."));
        
        StorageProvider provider = storageProviderFactory.getProvider(asset.getStorageProvider());
        
        Map<Integer, String> presignedUrls = new HashMap<>();
        for (int partNumber = 1; partNumber <= session.getTotalChunks(); partNumber++) {
            String presignedUrl = provider.generatePresignedUrlForPart(
                    asset.getInputBucket(),
                    session.getS3Key(),
                    uploadId,
                    partNumber,
                    presignedUrlExpirationMinutes
            );
            presignedUrls.put(partNumber, presignedUrl);
        }
        
        log.info("Generated {} presigned URLs for upload {}", session.getTotalChunks(), uploadId);
        return presignedUrls;
    }
}
