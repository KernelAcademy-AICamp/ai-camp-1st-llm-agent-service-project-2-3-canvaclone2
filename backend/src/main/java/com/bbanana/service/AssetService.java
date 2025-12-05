package com.bbanana.service;

import com.bbanana.entity.Asset;
import com.bbanana.entity.User;
import com.bbanana.entity.UploadSession;
import com.bbanana.event.VideoUploadCompletedEvent;
import com.bbanana.repository.AssetRepository;
import com.bbanana.repository.UserRepository;
import com.bbanana.repository.UploadSessionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Slf4j
public class AssetService {
    
    private final AssetRepository assetRepository;
    private final UploadSessionRepository uploadSessionRepository;
    private final UserRepository userRepository;
    private final S3Service s3Service;
    private final VideoEventPublisher videoEventPublisher;
    
    @Value("${aws.s3.bucket-name:}")
    private String defaultBucketName;
    
    @Value("${aws.s3.input-bucket:}")
    private String defaultInputBucket;
    
    @Value("${aws.s3.output-bucket:}")
    private String defaultOutputBucket;
    
    /**
     * 카테고리 가져오기 (null이면 "general" 반환)
     */
    private String getCategory(Asset asset) {
        return asset.getCategory() != null && !asset.getCategory().isEmpty() 
                ? asset.getCategory() : "general";
    }
    
    /**
     * assetId 기반으로 HLS 마스터 플레이리스트 URL 생성
     * S3 경로: users/{userId}/assets/{category}/{assetId}/hls/master.m3u8
     * 
     * ⚠️ HLS 변환이 완료되지 않은 경우 (status != "ready") null 반환
     * 이를 통해 프론트엔드가 변환 완료 전에 404 에러를 받는 것을 방지
     */
    public String getHlsPlaylistUrl(Asset asset) {
        if (asset == null || asset.getId() == null || asset.getUser() == null || asset.getUser().getId() == null) {
            return null;
        }
        
        // HLS 변환이 완료되지 않았으면 null 반환 (404 방지)
        // status가 "ready"이거나 videoEncodingType이 "hls"인 경우에만 HLS URL 반환
        String status = asset.getStatus();
        String encodingType = asset.getVideoEncodingType();
        if (!"ready".equals(status) && !"hls".equals(encodingType)) {
            log.debug("HLS not ready yet. AssetId: {}, Status: {}, EncodingType: {}", 
                    asset.getId(), status, encodingType);
            return null;
        }
        
        // DB에 저장된 hlsPlaylistUrl이 있으면 우선 사용 (CloudFront URL로 변환)
        if (asset.getHlsPlaylistUrl() != null && !asset.getHlsPlaylistUrl().isEmpty()) {
            return s3Service.convertS3UrlToCloudFront(asset.getHlsPlaylistUrl());
        }
        
        // DB에 hlsPlaylistUrl이 없지만 status가 ready면 assetId 기반으로 HLS URL 생성
        // (레거시 호환성 - DB에 URL이 저장되지 않은 경우)
        String category = getCategory(asset);
        String hlsKey = String.format("users/%d/assets/%s/%d/hls/master.m3u8", 
                asset.getUser().getId(), category, asset.getId());
        return s3Service.getFileUrl(hlsKey);
    }
    
    /**
     * assetId 기반으로 썸네일 URL 생성
     * S3 경로: users/{userId}/assets/{category}/{assetId}/thumbnails/{assetId}.jpg
     * s3_thumbnail_url만 사용
     */
    public String getThumbnailUrl(Asset asset) {
        if (asset == null || asset.getId() == null || asset.getUser() == null || asset.getUser().getId() == null) {
            return null;
        }
        
        // s3_thumbnail_url 사용 (CloudFront URL로 변환)
        if (asset.getS3ThumbnailUrl() != null && !asset.getS3ThumbnailUrl().isEmpty()) {
            return s3Service.convertS3UrlToCloudFront(asset.getS3ThumbnailUrl());
        }
        
        // assetId 기반으로 썸네일 URL 생성 (카테고리 포함)
        String category = getCategory(asset);
        String thumbnailKey = String.format("users/%d/assets/%s/%d/thumbnails/%d.jpg", 
                asset.getUser().getId(), category, asset.getId(), asset.getId());
        return s3Service.getFileUrl(thumbnailKey);
    }
    
    /**
     * 비디오 URL 선택 로직: HLS > 인코딩된 파일 > 원본 (MP4)
     * HLS가 없으면 자동으로 HLS 변환 요청
     * HLS URL은 assetId 기반으로 동적 생성
     */
    public String getVideoUrl(Asset asset) {
        if (asset == null) {
            return null;
        }
        
        // 비디오인 경우 HLS URL을 assetId 기반으로 가져오기
        if ("video".equals(asset.getMode())) {
            String hlsUrl = getHlsPlaylistUrl(asset);
            if (hlsUrl != null && !hlsUrl.isEmpty()) {
                return hlsUrl;
            }
            
            // HLS가 없고 원본 파일이 있으면 HLS 변환 요청 (failed 상태도 포함)
            if (asset.getOriginalFileUrl() != null && !asset.getOriginalFileUrl().isEmpty() 
                && !"processing".equals(asset.getStatus()) && !"uploading".equals(asset.getStatus())) {
                requestHlsConversion(asset);
            }
        }
        
        // 인코딩된 파일이 있으면 인코딩된 파일 (CloudFront URL로 변환)
        if (asset.getEncodedFileUrl() != null && !asset.getEncodedFileUrl().isEmpty()) {
            return s3Service.convertS3UrlToCloudFront(asset.getEncodedFileUrl());
        }
        
        // 원본 파일 (MP4) (CloudFront URL로 변환)
        if (asset.getOriginalFileUrl() != null && !asset.getOriginalFileUrl().isEmpty()) {
            return s3Service.convertS3UrlToCloudFront(asset.getOriginalFileUrl());
        }
        
        // 레거시 호환성: s3FileUrl 또는 fileUrl (MP4) (CloudFront URL로 변환)
        if (asset.getS3FileUrl() != null && !asset.getS3FileUrl().isEmpty()) {
            return s3Service.convertS3UrlToCloudFront(asset.getS3FileUrl());
        }
        
        String fileUrl = asset.getFileUrl();
        return fileUrl != null ? s3Service.convertS3UrlToCloudFront(fileUrl) : null;
    }
    
    /**
     * 편집용 비디오 URL 반환 (MP4만, HLS 제외)
     * 우선순위: 인코딩된 파일 (MP4) > 원본 파일 (MP4) > S3 파일 (MP4) > 레거시 파일 (MP4)
     * HLS URL은 제외하여 편집 화면에서 사용 가능한 MP4 파일만 반환
     */
    public String getVideoUrlForEditing(Asset asset) {
        if (asset == null) {
            log.warn("getVideoUrlForEditing: asset is null");
            return null;
        }
        
        // 비디오가 아니면 null 반환
        if (!"video".equals(asset.getMode())) {
            log.warn("getVideoUrlForEditing: asset is not video. Asset ID: {}, Mode: {}", asset.getId(), asset.getMode());
            return null;
        }
        
        log.info("getVideoUrlForEditing: Checking Asset ID: {}, EncodedFileUrl: {}, OriginalFileUrl: {}, S3FileUrl: {}, FileUrl: {}", 
                asset.getId(), asset.getEncodedFileUrl(), asset.getOriginalFileUrl(), asset.getS3FileUrl(), asset.getFileUrl());
        
        // 인코딩된 파일이 있고 MP4인 경우 (HLS 제외)
        if (asset.getEncodedFileUrl() != null && !asset.getEncodedFileUrl().isEmpty()) {
            String encodedUrl = asset.getEncodedFileUrl();
            // HLS 파일이 아닌 경우만 반환
            if (!encodedUrl.contains(".m3u8")) {
                String result = s3Service.convertS3UrlToCloudFront(encodedUrl);
                log.info("getVideoUrlForEditing: Using encodedFileUrl. Asset ID: {}, URL: {}", asset.getId(), result);
                return result;
            }
        }
        
        // 원본 파일 (MP4) (HLS 제외)
        if (asset.getOriginalFileUrl() != null && !asset.getOriginalFileUrl().isEmpty()) {
            String originalUrl = asset.getOriginalFileUrl();
            // HLS 파일이 아닌 경우만 반환
            if (!originalUrl.contains(".m3u8")) {
                String result = s3Service.convertS3UrlToCloudFront(originalUrl);
                log.info("getVideoUrlForEditing: Using originalFileUrl. Asset ID: {}, URL: {}", asset.getId(), result);
                return result;
            }
        }
        
        // S3 파일 URL (MP4) (HLS 제외) - 가장 일반적인 경우
        if (asset.getS3FileUrl() != null && !asset.getS3FileUrl().isEmpty()) {
            String s3FileUrl = asset.getS3FileUrl();
            // HLS 파일이 아닌 경우만 반환
            if (!s3FileUrl.contains(".m3u8")) {
                String result = s3Service.convertS3UrlToCloudFront(s3FileUrl);
                log.info("getVideoUrlForEditing: Using s3FileUrl. Asset ID: {}, URL: {}", asset.getId(), result);
                return result;
            } else {
                log.warn("getVideoUrlForEditing: s3FileUrl is HLS. Asset ID: {}, URL: {}", asset.getId(), s3FileUrl);
            }
        }
        
        // 레거시 호환성: fileUrl (MP4) (HLS 제외)
        String fileUrl = asset.getFileUrl();
        if (fileUrl != null && !fileUrl.isEmpty() && !fileUrl.contains(".m3u8")) {
            String result = s3Service.convertS3UrlToCloudFront(fileUrl);
            log.info("getVideoUrlForEditing: Using fileUrl. Asset ID: {}, URL: {}", asset.getId(), result);
            return result;
        }
        
        log.warn("getVideoUrlForEditing: No valid MP4 URL found. Asset ID: {}, EncodedFileUrl: {}, OriginalFileUrl: {}, S3FileUrl: {}, FileUrl: {}", 
                asset.getId(), asset.getEncodedFileUrl(), asset.getOriginalFileUrl(), asset.getS3FileUrl(), asset.getFileUrl());
        return null;
    }
    
    /**
     * HLS 변환 요청 (HLS가 없을 때 자동 호출)
     * 관리자 페이지에서 수동으로 호출 가능하도록 public으로 변경
     */
    public void requestHlsConversion(Asset asset) {
        log.info("requestHlsConversion 시작. Asset ID: {}, Status: {}", asset.getId(), asset.getStatus());
        try {
            // 이미 처리 중이면 요청하지 않음
            if ("processing".equals(asset.getStatus()) || "uploading".equals(asset.getStatus())) {
                log.info("Asset is already processing. Asset ID: {}, Status: {}", asset.getId(), asset.getStatus());
                return;
            }
            
            // 원본 파일 URL이 없으면 변환 불가
            String originalFileUrl = asset.getOriginalFileUrl() != null ? asset.getOriginalFileUrl() : 
                                    (asset.getS3FileUrl() != null ? asset.getS3FileUrl() : asset.getFileUrl());
            log.info("원본 파일 URL 확인. Asset ID: {}, OriginalFileUrl: {}, S3FileUrl: {}, FileUrl: {}", 
                    asset.getId(), asset.getOriginalFileUrl(), asset.getS3FileUrl(), asset.getFileUrl());
            
            if (originalFileUrl == null || originalFileUrl.isEmpty()) {
                log.error("Cannot request HLS conversion: no original file URL. Asset ID: {}", asset.getId());
                throw new RuntimeException("원본 파일 URL이 없어 HLS 변환을 요청할 수 없습니다.");
            }
            
            // S3 키 추출
            log.info("S3 키 추출 시도. Asset ID: {}, OriginalFileUrl: {}", asset.getId(), originalFileUrl);
            String s3Key = s3Service.extractKeyFromUrl(originalFileUrl);
            if (s3Key == null || s3Key.isEmpty()) {
                log.error("Cannot extract S3 key from URL: {}. Asset ID: {}", originalFileUrl, asset.getId());
                throw new RuntimeException("S3 키를 추출할 수 없어 HLS 변환을 요청할 수 없습니다. URL: " + originalFileUrl);
            }
            log.info("S3 키 추출 성공. Asset ID: {}, S3Key: {}", asset.getId(), s3Key);
            
            // inputBucket 결정: Asset의 inputBucket > 기본 input 버킷 > 기본 버킷 순서
            String inputBucket = asset.getInputBucket();
            if (inputBucket == null || inputBucket.isEmpty()) {
                // S3 키에서 버킷 추출 시도 (URL에서 추출)
                if (originalFileUrl.contains("amazonaws.com")) {
                    // URL 형식: https://bucket-name.s3.region.amazonaws.com/key
                    try {
                        String urlPart = originalFileUrl.substring(originalFileUrl.indexOf("://") + 3);
                        String bucketPart = urlPart.substring(0, urlPart.indexOf("."));
                        inputBucket = bucketPart;
                        log.info("버킷을 URL에서 추출. Asset ID: {}, InputBucket: {}", asset.getId(), inputBucket);
                    } catch (Exception e) {
                        log.warn("URL에서 버킷 추출 실패. Asset ID: {}, URL: {}", asset.getId(), originalFileUrl);
                        inputBucket = defaultInputBucket;
                    }
                } else {
                    inputBucket = defaultInputBucket;
                }
            }
            
            // outputBucket 결정: Asset의 outputBucket > inputBucket > 기본 output 버킷 > 기본 버킷 순서
            String outputBucket = asset.getOutputBucket();
            if (outputBucket == null || outputBucket.isEmpty()) {
                outputBucket = inputBucket; // inputBucket과 동일하게 사용
            }
            if (outputBucket == null || outputBucket.isEmpty()) {
                outputBucket = defaultOutputBucket;
            }
            if (outputBucket == null || outputBucket.isEmpty()) {
                outputBucket = defaultBucketName; // 최후의 수단
            }
            
            log.info("버킷 결정 완료. Asset ID: {}, InputBucket: {}, OutputBucket: {}", 
                    asset.getId(), inputBucket, outputBucket);
            
            // 버킷 정보가 없었으면 DB에 저장 (다음번에는 DB에서 바로 사용)
            boolean updated = false;
            if (asset.getInputBucket() == null || asset.getInputBucket().isEmpty()) {
                asset.setInputBucket(inputBucket);
                updated = true;
            }
            if (asset.getOutputBucket() == null || asset.getOutputBucket().isEmpty()) {
                asset.setOutputBucket(outputBucket);
                updated = true;
            }
            
            // 상태를 processing으로 변경 (failed 상태도 processing으로 변경)
            asset.setStatus("processing");
            assetRepository.save(asset);
            
            if (updated) {
                log.info("Asset 버킷 정보 업데이트 완료. Asset ID: {}, InputBucket: {}, OutputBucket: {}", 
                        asset.getId(), inputBucket, outputBucket);
            }
            
            // HLS 변환 이벤트 발행
            VideoUploadCompletedEvent event = new VideoUploadCompletedEvent(
                    asset.getId(), // videoId (레거시 호환성)
                    asset.getId(), // assetId
                    originalFileUrl,
                    inputBucket,
                    outputBucket,
                    asset.getStorageProvider() != null ? asset.getStorageProvider() : "aws",
                    asset.getCdnProvider() != null ? asset.getCdnProvider() : "aws",
                    s3Key,
                    asset.getUser().getId(),
                    s3Key.substring(s3Key.lastIndexOf("/") + 1),
                    asset.getFileSize(),
                    true // HLS 변환 활성화
            );
            
            log.info("HLS 변환 이벤트 발행 시도. Asset ID: {}, OutputBucket: {}, InputBucket: {}", 
                    asset.getId(), outputBucket, asset.getInputBucket());
            videoEventPublisher.publishVideoUploadCompleted(event);
            log.info("HLS conversion requested successfully. Asset ID: {}, OutputBucket: {}", asset.getId(), outputBucket);
            
        } catch (Exception e) {
            log.error("Failed to request HLS conversion. Asset ID: {}, Error: {}", asset.getId(), e.getMessage(), e);
            // 실패 시 원래 상태로 복구
            String originalStatus = asset.getStatus();
            asset.setStatus("ready");
            assetRepository.save(asset);
            log.info("Asset 상태 복구. Asset ID: {}, OriginalStatus: {}, NewStatus: ready", 
                    asset.getId(), originalStatus);
            // 예외를 다시 throw하여 호출자에게 전달
            throw new RuntimeException("HLS 변환 요청 실패: " + e.getMessage(), e);
        }
    }
    
    /**
     * 비디오 목록 조회 (유저별, 검색, 필터링)
     * HLS 변환이 완료된 동영상만 반환 (hlsPlaylistUrl이 있고 videoEncodingType이 "hls"인 경우)
     */
    public List<Asset> getVideos(User user, String category, String keyword, String status) {
        List<Asset> videos;
        
        if (keyword != null && !keyword.isEmpty()) {
            if (category != null && !category.isEmpty()) {
                videos = assetRepository.searchByUserAndModeAndCategoryAndKeyword(user, "video", category, keyword);
            } else {
                videos = assetRepository.searchByUserAndModeAndKeyword(user, "video", keyword);
            }
        } else if (category != null && !category.isEmpty()) {
            videos = assetRepository.findByUserAndModeAndCategoryOrderByCreatedAtDesc(user, "video", category);
        } else if (status != null && !status.isEmpty()) {
            videos = assetRepository.findByUserAndModeAndStatusOrderByCreatedAtDesc(user, "video", status);
        } else {
            videos = assetRepository.findByUserAndModeOrderByCreatedAtDesc(user, "video");
        }
        
        // assetId 기반으로 HLS와 썸네일 URL 설정
        videos = videos.stream().map(video -> {
            String hlsUrl = getHlsPlaylistUrl(video);
            if (hlsUrl != null && !hlsUrl.isEmpty()) {
                video.setHlsPlaylistUrl(hlsUrl);
            }
            
            String thumbnailUrl = getThumbnailUrl(video);
            if (thumbnailUrl != null && !thumbnailUrl.isEmpty()) {
                // s3_thumbnail_url에 저장
                video.setS3ThumbnailUrl(thumbnailUrl);
            }
            return video;
        }).collect(java.util.stream.Collectors.toList());
        
        // HLS 변환 완료 여부와 관계없이 모든 비디오 반환 (관리자 페이지에서 변환 버튼 노출을 위해)
        return videos;
    }
    
    /**
     * 비디오 상세 조회
     */
    public ResponseEntity<?> getVideo(Long id, String email) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("사용자를 찾을 수 없습니다."));
        
        Asset asset = assetRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("비디오를 찾을 수 없습니다."));
        
        if (!asset.getUser().getId().equals(user.getId())) {
            return ResponseEntity.status(403).body("권한이 없습니다.");
        }
        
        if (!"video".equals(asset.getMode())) {
            return ResponseEntity.status(400).body("해당 에셋은 비디오가 아닙니다.");
        }
        
        // 조회수 증가
        asset.setViews(asset.getViews() != null ? asset.getViews() + 1 : 1);
        assetRepository.save(asset);
        
        // assetId 기반으로 HLS와 썸네일 URL 설정
        String hlsUrl = getHlsPlaylistUrl(asset);
        if (hlsUrl != null && !hlsUrl.isEmpty()) {
            asset.setHlsPlaylistUrl(hlsUrl);
        }
        
        String thumbnailUrl = getThumbnailUrl(asset);
        if (thumbnailUrl != null && !thumbnailUrl.isEmpty()) {
            // s3_thumbnail_url에 저장하고, thumbnail_url도 동일하게 설정 (호환성 유지)
            asset.setS3ThumbnailUrl(thumbnailUrl);
            asset.setThumbnailUrl(thumbnailUrl);
        }
        
        return ResponseEntity.ok(asset);
    }
    
    /**
     * 비디오 업데이트
     */
    public ResponseEntity<?> updateVideo(Long id, Map<String, Object> request, String email) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("사용자를 찾을 수 없습니다."));
        
        Asset asset = assetRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("비디오를 찾을 수 없습니다."));
        
        if (!asset.getUser().getId().equals(user.getId())) {
            return ResponseEntity.status(403).body("권한이 없습니다.");
        }
        
        if (!"video".equals(asset.getMode())) {
            return ResponseEntity.status(400).body("해당 에셋은 비디오가 아닙니다.");
        }
        
        if (request.containsKey("title")) {
            asset.setTitle((String) request.get("title"));
        }
        if (request.containsKey("description")) {
            asset.setDescription((String) request.get("description"));
        }
        if (request.containsKey("category")) {
            asset.setCategory((String) request.get("category"));
        }
        if (request.containsKey("tags")) {
            asset.setTags((String) request.get("tags"));
        }
        if (request.containsKey("isPublic")) {
            asset.setIsPublic((Boolean) request.get("isPublic"));
        }
        
        asset = assetRepository.save(asset);
        return ResponseEntity.ok(asset);
    }
    
    /**
     * 비디오 삭제
     */
    public void deleteVideo(Long id, String email) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("사용자를 찾을 수 없습니다."));
        
        Asset asset = assetRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("비디오를 찾을 수 없습니다."));
        
        if (!asset.getUser().getId().equals(user.getId())) {
            throw new RuntimeException("권한이 없습니다.");
        }
        
        if (!"video".equals(asset.getMode())) {
            throw new RuntimeException("해당 에셋은 비디오가 아닙니다.");
        }
        
        Long userId = asset.getUser().getId();
        String category = getCategory(asset);
        
        // 1. MP4 파일 삭제: users/{userId}/videos/{category}/{assetId}/mp4
        String videoPrefix = String.format("users/%d/videos/%s/%d/", userId, category, id);
        try {
            s3Service.deleteDirectory(videoPrefix);
            log.info("S3 video directory deleted successfully. AssetId: {}, Prefix: {}", id, videoPrefix);
        } catch (Exception e) {
            log.warn("Failed to delete S3 video directory, but continuing. AssetId: {}, Prefix: {}, Error: {}", 
                    id, videoPrefix, e.getMessage());
        }
        
        // 2. HLS 폴더 전체 삭제: users/{userId}/assets/{category}/{assetId}/hls/
        String hlsPrefix = String.format("users/%d/assets/%s/%d/hls/", userId, category, id);
        try {
            s3Service.deleteDirectory(hlsPrefix);
            log.info("S3 HLS directory deleted successfully. AssetId: {}, Prefix: {}", id, hlsPrefix);
        } catch (Exception e) {
            log.warn("Failed to delete S3 HLS directory, but continuing. AssetId: {}, Prefix: {}, Error: {}", 
                    id, hlsPrefix, e.getMessage());
        }
        
        // 3. 썸네일 폴더 전체 삭제: users/{userId}/assets/{category}/{assetId}/thumbnails/
        String thumbnailPrefix = String.format("users/%d/assets/%s/%d/thumbnails/", userId, category, id);
        try {
            s3Service.deleteDirectory(thumbnailPrefix);
            log.info("S3 thumbnail directory deleted successfully. AssetId: {}, Prefix: {}", id, thumbnailPrefix);
        } catch (Exception e) {
            log.warn("Failed to delete S3 thumbnail directory, but continuing. AssetId: {}, Prefix: {}, Error: {}", 
                    id, thumbnailPrefix, e.getMessage());
        }
        
        // 레거시 경로 지원: 기존 URL 기반 삭제도 시도
        String originalFileUrl = getVideoUrl(asset);
        if (originalFileUrl != null && 
            (originalFileUrl.contains("amazonaws.com") || originalFileUrl.contains("s3."))) {
            try {
                s3Service.deleteFile(originalFileUrl);
                log.info("S3 legacy video file deleted successfully. AssetId: {}, FileUrl: {}", id, originalFileUrl);
            } catch (Exception e) {
                log.debug("Failed to delete legacy S3 video file (may not exist). AssetId: {}, FileUrl: {}, Error: {}", 
                        id, originalFileUrl, e.getMessage());
            }
        }
        
        assetRepository.delete(asset);
        log.info("Asset deleted successfully. AssetId: {}", id);
    }
    
    /**
     * 업로드 진행률 조회
     */
    public ResponseEntity<?> getUploadProgress(String uploadId, String email) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("사용자를 찾을 수 없습니다."));
        
        UploadSession session = uploadSessionRepository.findByUploadId(uploadId)
                .orElseThrow(() -> new RuntimeException("업로드 세션을 찾을 수 없습니다."));
        
        if (!session.getUser().getId().equals(user.getId())) {
            return ResponseEntity.status(403).body("권한이 없습니다.");
        }
        
        int progress = (int) ((double) session.getUploadedChunks() / session.getTotalChunks() * 100);
        
        Map<String, Object> response = new java.util.HashMap<>();
        response.put("uploadId", uploadId);
        response.put("progress", progress);
        response.put("uploadedChunks", session.getUploadedChunks());
        response.put("totalChunks", session.getTotalChunks());
        response.put("status", session.getStatus());
        
        return ResponseEntity.ok(response);
    }
    
    /**
     * HLS 스트리밍
     */
    public ResponseEntity<?> streamVideo(Long id, String quality, String email) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("사용자를 찾을 수 없습니다."));
        
        Asset asset = assetRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("비디오를 찾을 수 없습니다."));
        
        if (!asset.getUser().getId().equals(user.getId()) && !Boolean.TRUE.equals(asset.getIsPublic())) {
            return ResponseEntity.status(403).body("권한이 없습니다.");
        }
        
        if (!"video".equals(asset.getMode())) {
            return ResponseEntity.status(400).body("해당 에셋은 비디오가 아닙니다.");
        }
        
        String playlistUrl = asset.getHlsPlaylistUrl();
        if (playlistUrl == null || playlistUrl.isEmpty()) {
            return ResponseEntity.status(404).body("HLS 스트림을 사용할 수 없습니다.");
        }
        
        // HLS 플레이리스트 파일을 S3에서 가져와서 반환
        try {
            byte[] playlistData = s3Service.downloadFile(playlistUrl);
            
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.parseMediaType("application/vnd.apple.mpegurl"));
            headers.set("Access-Control-Allow-Origin", "*");
            // HLS 플레이리스트 캐시 설정 (1시간)
            headers.set("Cache-Control", "public, max-age=3600");
            headers.set("Accept-Ranges", "bytes");
            
            return ResponseEntity.ok()
                    .headers(headers)
                    .body(playlistData);
        } catch (IOException e) {
            log.error("Failed to stream video: {}", e.getMessage(), e);
            return ResponseEntity.status(500).body("스트림을 로드할 수 없습니다.");
        }
    }
    
    /**
     * 비디오 다운로드 (멀티파트)
     */
    public ResponseEntity<?> downloadVideo(Long id, String rangeHeader, String email) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("사용자를 찾을 수 없습니다."));
        
        Asset asset = assetRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("비디오를 찾을 수 없습니다."));
        
        if (!asset.getUser().getId().equals(user.getId())) {
            return ResponseEntity.status(403).body("권한이 없습니다.");
        }
        
        if (!"video".equals(asset.getMode())) {
            return ResponseEntity.status(400).body("해당 에셋은 비디오가 아닙니다.");
        }
        
        // 다운로드할 URL 선택 (원본 우선)
        String downloadUrl = asset.getOriginalFileUrl();
        if (downloadUrl == null || downloadUrl.isEmpty()) {
            downloadUrl = asset.getS3FileUrl();
        }
        if (downloadUrl == null || downloadUrl.isEmpty()) {
            downloadUrl = asset.getFileUrl();
        }
        
        if (downloadUrl == null || downloadUrl.isEmpty()) {
            return ResponseEntity.status(404).body("다운로드할 파일을 찾을 수 없습니다.");
        }
        
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.parseMediaType("video/mp4"));
            headers.set("Accept-Ranges", "bytes");
            headers.set("Cache-Control", "public, max-age=3600");
            
            Long fileSize = asset.getFileSize();
            if (fileSize == null) {
                fileSize = 0L;
            }
            
            // Range 요청 지원 (멀티파트 다운로드)
            if (rangeHeader != null && rangeHeader.startsWith("bytes=")) {
                String[] ranges = rangeHeader.substring(6).split("-");
                long start = Long.parseLong(ranges[0]);
                long end = ranges.length > 1 && !ranges[1].isEmpty() 
                        ? Long.parseLong(ranges[1]) 
                        : fileSize - 1;
                
                // Range 파라미터를 S3Service에 전달
                String range = String.format("bytes=%d-%d", start, end);
                ResponseInputStream<GetObjectResponse> inputStream = 
                        (ResponseInputStream<GetObjectResponse>) s3Service.downloadFileStream(downloadUrl, range);
                
                headers.set("Content-Range", String.format("bytes %d-%d/%d", start, end, fileSize));
                headers.setContentLength(end - start + 1);
                
                return ResponseEntity.status(HttpStatus.PARTIAL_CONTENT)
                        .headers(headers)
                        .body(inputStream);
            }
            
            // 전체 파일 다운로드
            ResponseInputStream<GetObjectResponse> inputStream = 
                    (ResponseInputStream<GetObjectResponse>) s3Service.downloadFileStream(downloadUrl);
            
            headers.setContentLength(fileSize);
            
            return ResponseEntity.ok()
                    .headers(headers)
                    .body(inputStream);
        } catch (IOException e) {
            log.error("Failed to download video: {}", e.getMessage(), e);
            return ResponseEntity.status(500).body("다운로드할 수 없습니다.");
        }
    }
    
    /**
     * Asset 구매
     * 구매자의 크레딧을 차감하고 판매자의 크레딧을 증가시키며, S3 파일을 복사하고 DB에 새 Asset을 생성합니다.
     * 
     * @param assetId 구매할 Asset ID
     * @param buyerEmail 구매자 이메일
     * @return 구매된 Asset
     */
    @Transactional
    public Asset purchaseAsset(Long assetId, String buyerEmail) {
        log.info("Asset purchase started. AssetId: {}, BuyerEmail: {}", assetId, buyerEmail);
        
        // 1. 원본 Asset 조회
        Asset sourceAsset = assetRepository.findById(assetId)
                .orElseThrow(() -> new RuntimeException("에셋을 찾을 수 없습니다."));
        
        // 2. 구매자 조회
        User buyer = userRepository.findByEmail(buyerEmail)
                .orElseThrow(() -> new RuntimeException("구매자를 찾을 수 없습니다."));
        
        // 3. 판매자 조회
        User seller = sourceAsset.getUser();
        if (seller == null) {
            throw new RuntimeException("판매자 정보를 찾을 수 없습니다.");
        }
        
        // 4. 본인 작품 구매 방지
        if (seller.getId().equals(buyer.getId())) {
            throw new RuntimeException("본인이 만든 작품은 구매할 수 없습니다.");
        }
        
        // 5. 크레딧 비용 계산
        int creditCost = "video".equals(sourceAsset.getMode()) ? 10 : 5; // 비디오: 10, 이미지: 5
        int sellerCredit = creditCost; // 판매자는 구매 가격만큼 받음
        
        log.info("Credit calculation. Mode: {}, Cost: {}, SellerCredit: {}", 
                sourceAsset.getMode(), creditCost, sellerCredit);
        
        // 6. 구매자 크레딧 확인 및 차감
        if (buyer.getCredits() < creditCost) {
            throw new RuntimeException("크레딧이 부족합니다. 필요: " + creditCost + ", 보유: " + buyer.getCredits());
        }
        buyer.setCredits(buyer.getCredits() - creditCost);
        userRepository.save(buyer);
        log.info("Buyer credit deducted. BuyerId: {}, RemainingCredits: {}", buyer.getId(), buyer.getCredits());
        
        // 7. 판매자 크레딧 증가
        seller.setCredits(seller.getCredits() + sellerCredit);
        userRepository.save(seller);
        log.info("Seller credit increased. SellerId: {}, NewCredits: {}", seller.getId(), seller.getCredits());
        
        // 8. S3 파일 복사
        String category = getCategory(sourceAsset);
        Map<String, String> copiedUrls = new HashMap<>();
        
        try {
            if ("video".equals(sourceAsset.getMode())) {
                // 비디오의 경우 모든 관련 파일 복사
                copiedUrls = s3Service.copyVideoFiles(sourceAsset, buyer.getId(), category);
            } else {
                // 이미지의 경우 단일 파일 복사
                String sourceFileUrl = sourceAsset.getS3FileUrl() != null ? sourceAsset.getS3FileUrl() : sourceAsset.getFileUrl();
                if (sourceFileUrl != null && !sourceFileUrl.isEmpty()) {
                    String copiedFileUrl = s3Service.copyFile(sourceFileUrl, buyer.getId(), "image", category);
                    copiedUrls.put("fileUrl", copiedFileUrl);
                    copiedUrls.put("s3FileUrl", copiedFileUrl);
                }
                
                // 썸네일 복사
                if (sourceAsset.getS3ThumbnailUrl() != null && !sourceAsset.getS3ThumbnailUrl().isEmpty()) {
                    String thumbnailUrl = s3Service.copyFile(sourceAsset.getS3ThumbnailUrl(), buyer.getId(), "image", category);
                    copiedUrls.put("thumbnailUrl", thumbnailUrl);
                    copiedUrls.put("s3ThumbnailUrl", thumbnailUrl);
                }
            }
            log.info("Files copied successfully. CopiedUrls: {}", copiedUrls);
        } catch (IOException e) {
            log.error("Failed to copy files. AssetId: {}, Error: {}", assetId, e.getMessage(), e);
            // 파일 복사 실패 시 크레딧 롤백
            buyer.setCredits(buyer.getCredits() + creditCost);
            seller.setCredits(seller.getCredits() - sellerCredit);
            userRepository.save(buyer);
            userRepository.save(seller);
            throw new RuntimeException("파일 복사 실패: " + e.getMessage(), e);
        }
        
        // 9. 새 Asset 생성 (구매자 소유)
        Asset purchasedAsset = Asset.builder()
                .user(buyer)
                .mode(sourceAsset.getMode())
                .prompt(sourceAsset.getPrompt())
                .modelId(sourceAsset.getModelId())
                .aspectRatio(sourceAsset.getAspectRatio())
                .category(category)
                .title(sourceAsset.getTitle())
                .description(sourceAsset.getDescription())
                .tags(sourceAsset.getTags())
                .isFavorite(false) // 구매한 작품은 기본적으로 즐겨찾기 아님
                .isPublic(false) // 기본적으로 비공개
                .status("ready")
                .build();
        
        // 복사된 URL 설정
        if (copiedUrls.containsKey("fileUrl")) {
            purchasedAsset.setFileUrl(copiedUrls.get("fileUrl"));
        }
        if (copiedUrls.containsKey("s3FileUrl")) {
            purchasedAsset.setS3FileUrl(copiedUrls.get("s3FileUrl"));
        }
        if (copiedUrls.containsKey("originalFileUrl")) {
            purchasedAsset.setOriginalFileUrl(copiedUrls.get("originalFileUrl"));
        }
        if (copiedUrls.containsKey("encodedFileUrl")) {
            purchasedAsset.setEncodedFileUrl(copiedUrls.get("encodedFileUrl"));
        }
        if (copiedUrls.containsKey("hlsPlaylistUrl")) {
            purchasedAsset.setHlsPlaylistUrl(copiedUrls.get("hlsPlaylistUrl"));
            purchasedAsset.setVideoEncodingType("hls");
        }
        if (copiedUrls.containsKey("s3ThumbnailUrl")) {
            purchasedAsset.setS3ThumbnailUrl(copiedUrls.get("s3ThumbnailUrl"));
        }
        
        // 비디오 메타데이터 복사
        if ("video".equals(sourceAsset.getMode())) {
            purchasedAsset.setDuration(sourceAsset.getDuration());
            purchasedAsset.setWidth(sourceAsset.getWidth());
            purchasedAsset.setHeight(sourceAsset.getHeight());
            purchasedAsset.setFileSize(sourceAsset.getFileSize());
            purchasedAsset.setFormat(sourceAsset.getFormat());
            purchasedAsset.setCodec(sourceAsset.getCodec());
            purchasedAsset.setVideoEncodingType(sourceAsset.getVideoEncodingType());
            purchasedAsset.setStorageProvider(sourceAsset.getStorageProvider());
            purchasedAsset.setCdnProvider(sourceAsset.getCdnProvider());
            purchasedAsset.setInputBucket(sourceAsset.getInputBucket());
            purchasedAsset.setOutputBucket(sourceAsset.getOutputBucket());
        }
        
        // 10. DB에 저장
        purchasedAsset = assetRepository.save(purchasedAsset);
        log.info("Asset purchased successfully. NewAssetId: {}, BuyerId: {}, SellerId: {}", 
                purchasedAsset.getId(), buyer.getId(), seller.getId());
        
        return purchasedAsset;
    }
}

