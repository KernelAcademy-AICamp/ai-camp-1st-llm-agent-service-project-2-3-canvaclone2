// 동영상 업로드, 처리, 스트리밍, 다운로드 기능을 제공하는 컨트롤러
// docs/동영상업다운시스템.md의 전체 플로우를 구현하는 핵심 컨트롤러
// 클라이언트 ↔ 서버 ↔ Storage(Kafka) ↔ Worker(FFmpeg) 간의 모든 통신을 처리

package com.bbanana.controller;

import com.bbanana.entity.Asset;
import com.bbanana.entity.User;
import com.bbanana.event.VideoEncodingRequestEvent;
import com.bbanana.repository.AssetRepository;
import com.bbanana.repository.UserRepository;
import com.bbanana.service.AssetService;
import com.bbanana.service.S3Service;
import com.bbanana.service.VideoEventPublisher;
import com.bbanana.service.VideoUploadService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 동영상 관련 모든 기능을 처리하는 REST 컨트롤러
 *
 * docs/동영상업다운시스템.md의 전체 아키텍처 구현:
 * - 멀티파트 업로드 (클라이언트 → Storage 직접 업로드)
 * - Presigned URL 발급 및 관리
 * - Kafka 이벤트 기반 비동기 처리 트리거
 * - HLS 스트리밍 및 다운로드 지원
 * - 사용자별 권한 제어 및 데이터 관리
 *
 * @RestController: JSON/XML 응답 자동 처리
 * @RequestMapping("/videos"): /api/videos 경로 매핑
 * @RequiredArgsConstructor: final 필드 자동 주입 (Lombok)
 */
@RestController
@RequestMapping("/videos")
@RequiredArgsConstructor
public class VideoController {

    // 동영상 업로드 관련 비즈니스 로직 (멀티파트 업로드, Presigned URL)
    private final VideoUploadService videoUploadService;

    // Asset 관리 비즈니스 로직 (CRUD, 스트리밍, 다운로드)
    private final AssetService assetService;
    
    // Asset 리포지토리
    private final AssetRepository assetRepository;

    // 사용자 정보 조회를 위한 JPA 리포지토리
    private final UserRepository userRepository;
    
    // S3 서비스
    private final S3Service s3Service;
    
    // Kafka 이벤트 발행
    private final VideoEventPublisher videoEventPublisher;
    
    /**
     * 멀티파트 업로드 프로세스 시작
     *
     * docs/동영상업다운시스템.md의 플로우 "1. 클라이언트 → 서버: 업로드 요청" 구현:
     * - 클라이언트로부터 파일 메타데이터 수신
     * - Storage Provider(AWS S3/Cloudflare R2)에 멀티파트 업로드 초기화
     * - Presigned URL들을 생성하여 클라이언트에 반환
     *
     * @param fileName 업로드할 파일 이름
     * @param fileSize 파일 크기 (바이트 단위)
     * @param category 비디오 카테고리 (선택)
     * @param storageProvider 스토리지 제공자 ("aws" 또는 "cloudflare")
     * @param cdnProvider CDN 제공자 ("aws" 또는 "cloudflare")
     * @param authentication Spring Security 인증 객체
     * @return ResponseEntity: Presigned URL 정보 및 업로드 메타데이터
     */
    @PostMapping("/upload/initiate")
    public ResponseEntity<?> initiateUpload(
            @RequestParam("fileName") String fileName,
            @RequestParam("fileSize") Long fileSize,
            @RequestParam(value = "category", required = false) String category,
            @RequestParam(value = "storageProvider", required = false) String storageProvider,
            @RequestParam(value = "cdnProvider", required = false) String cdnProvider,
            Authentication authentication
    ) {
        // 인증 검증: 로그인된 사용자만 업로드 가능
        if (authentication == null) {
            return ResponseEntity.status(401).body("로그인이 필요합니다.");
        }

        // 사용자 정보 조회
        String email = authentication.getName();
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("사용자를 찾을 수 없습니다."));

        // 파일 크기 제한 검증 (10GB)
        // docs/동영상업다운시스템.md의 "대용량 파일 지원" 구현
        long maxFileSize = 10L * 1024 * 1024 * 1024; // 10GB
        if (fileSize > maxFileSize) {
            return ResponseEntity.status(400).body("파일 크기가 너무 큽니다. 최대 10GB까지 업로드 가능합니다.");
        }

        // 멀티파트 업로드 초기화 및 Presigned URL 생성
        // docs/동영상업다운시스템.md의 "2. 서버 → 클라이언트: Presigned URL 발급" 구현
        Map<String, Object> response = videoUploadService.initiateMultipartUpload(
                user,
                fileName,
                fileSize,
                category != null ? category : "general",  // 기본값 "general"
                storageProvider,
                cdnProvider
        );

        return ResponseEntity.ok(response);
    }
    
    /**
     * 청크 업로드
     */
    @PostMapping("/upload/part")
    public ResponseEntity<?> uploadPart(
            @RequestParam("uploadId") String uploadId,
            @RequestParam("partNumber") Integer partNumber,
            @RequestParam("file") MultipartFile file,
            Authentication authentication
    ) {
        if (authentication == null) {
            return ResponseEntity.status(401).body("로그인이 필요합니다.");
        }
        
        try {
            String eTag = videoUploadService.uploadPart(
                    uploadId,
                    partNumber,
                    file.getInputStream(),
                    file.getSize()
            );
            
            Map<String, Object> response = new HashMap<>();
            response.put("partNumber", partNumber);
            response.put("eTag", eTag);
            
            return ResponseEntity.ok(response);
        } catch (IOException e) {
            return ResponseEntity.status(500).body("청크 업로드 실패: " + e.getMessage());
        }
    }
    
    /**
     * 멀티파트 업로드 완료 및 변환 프로세스 시작
     *
     * docs/동영상업다운시스템.md의 플로우 "3. 클라이언트 → 서버: 업로드 완료 알림" 구현:
     * - 클라이언트가 모든 청크 업로드 완료 후 호출
     * - Storage Provider에서 멀티파트 업로드 완료 처리
     * - Kafka 이벤트 발행으로 변환 서버에 처리 요청
     *
     * @param request 업로드 완료 요청 데이터 (uploadId, partETags)
     * @param authentication Spring Security 인증 객체
     * @return ResponseEntity: 완료된 비디오 엔티티 정보
     */
    @PostMapping("/upload/complete")
    public ResponseEntity<?> completeUpload(
            @RequestBody Map<String, Object> request,
            Authentication authentication
    ) {
        // 인증 검증
        if (authentication == null) {
            return ResponseEntity.status(401).body("로그인이 필요합니다.");
        }

        // 요청 데이터 추출
        String uploadId = (String) request.get("uploadId");
        @SuppressWarnings("unchecked")
        Map<Integer, String> partETags = (Map<Integer, String>) request.get("partETags");

        // 멀티파트 업로드 완료 및 Asset 엔티티 생성
        // docs/동영상업다운시스템.md의 "4. 서버 → Kafka: 업로드 완료 이벤트 발행" 구현
        Asset asset = videoUploadService.completeMultipartUpload(uploadId, partETags);

        // Kafka 이벤트는 videoUploadService.completeMultipartUpload() 내부에서 이미 발행됨
        // 따라서 여기서는 추가 처리 불필요 - 변환 서버(Worker)가 자동으로 처리 시작

        // 프론트엔드 호환성을 위해 videoId 필드 추가
        // URL은 CloudFront URL로 변환하여 반환
        Map<String, Object> response = new HashMap<>();
        response.put("id", asset.getId());
        response.put("videoId", asset.getId()); // 호환성
        response.put("assetId", asset.getId());
        response.put("title", asset.getTitle());
        response.put("status", asset.getStatus());
        response.put("originalFileUrl", asset.getOriginalFileUrl() != null ? 
                s3Service.convertS3UrlToCloudFront(asset.getOriginalFileUrl()) : null);
        response.put("hlsPlaylistUrl", asset.getHlsPlaylistUrl() != null ? 
                s3Service.convertS3UrlToCloudFront(asset.getHlsPlaylistUrl()) : null);
        response.put("thumbnailUrl", asset.getS3ThumbnailUrl() != null ? 
                s3Service.convertS3UrlToCloudFront(asset.getS3ThumbnailUrl()) : null);
        response.put("category", asset.getCategory());
        response.put("createdAt", asset.getCreatedAt());
        
        return ResponseEntity.ok(response);
    }
    
    /**
     * 업로드 취소
     */
    @PostMapping("/upload/cancel")
    public ResponseEntity<?> cancelUpload(
            @RequestParam("uploadId") String uploadId,
            Authentication authentication
    ) {
        if (authentication == null) {
            return ResponseEntity.status(401).body("로그인이 필요합니다.");
        }
        
        videoUploadService.cancelUpload(uploadId);
        return ResponseEntity.ok("업로드가 취소되었습니다.");
    }
    
    /**
     * 업로드 진행률 조회
     */
    @GetMapping("/upload/progress/{uploadId}")
    public ResponseEntity<?> getUploadProgress(
            @PathVariable String uploadId,
            Authentication authentication
    ) {
        if (authentication == null) {
            return ResponseEntity.status(401).body("로그인이 필요합니다.");
        }
        
        return assetService.getUploadProgress(uploadId, authentication.getName());
    }
    
    /**
     * 비디오 목록 조회 (유저별, 검색, 필터링)
     */
    @GetMapping
    public ResponseEntity<?> getVideos(
            @RequestParam(value = "category", required = false) String category,
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "search", required = false) String search, // search는 keyword의 별칭
            @RequestParam(value = "status", required = false) String status,
            Authentication authentication
    ) {
        if (authentication == null) {
            return ResponseEntity.status(401).body("로그인이 필요합니다.");
        }
        
        String email = authentication.getName();
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("사용자를 찾을 수 없습니다."));
        
        // search 파라미터가 있으면 keyword로 사용
        String searchKeyword = search != null ? search : keyword;
        
        List<Asset> videos = assetService.getVideos(user, category, searchKeyword, status);
        return ResponseEntity.ok(videos);
    }
    
    /**
     * 비디오 상세 조회
     */
    @GetMapping("/{id}")
    public ResponseEntity<?> getVideo(
            @PathVariable Long id,
            Authentication authentication
    ) {
        if (authentication == null) {
            return ResponseEntity.status(401).body("로그인이 필요합니다.");
        }
        
        return assetService.getVideo(id, authentication.getName());
    }
    
    /**
     * 비디오 업데이트 (제목, 설명, 카테고리 등)
     */
    @PutMapping("/{id}")
    public ResponseEntity<?> updateVideo(
            @PathVariable Long id,
            @RequestBody Map<String, Object> request,
            Authentication authentication
    ) {
        if (authentication == null) {
            return ResponseEntity.status(401).body("로그인이 필요합니다.");
        }
        
        return assetService.updateVideo(id, request, authentication.getName());
    }
    
    /**
     * 비디오 삭제
     */
    @DeleteMapping("/{id}")
    public ResponseEntity<?> deleteVideo(
            @PathVariable Long id,
            Authentication authentication
    ) {
        if (authentication == null) {
            return ResponseEntity.status(401).body("로그인이 필요합니다.");
        }
        
        assetService.deleteVideo(id, authentication.getName());
        return ResponseEntity.noContent().build();
    }
    
    /**
     * HLS 스트리밍을 위한 m3u8 플레이리스트 파일 제공
     *
     * docs/동영상업다운시스템.md의 변환 결과 활용:
     * - Worker가 변환한 HLS 파일들을 클라이언트에 제공
     * - 품질(quality) 파라미터로 특정 해상도 스트림 선택 가능
     * - CDN을 통해 최적화된 스트리밍 제공
     *
     * @param id 비디오 ID
     * @param quality 스트림 품질 (예: "1080p", "720p", 기본값: 최고 품질)
     * @param authentication Spring Security 인증 객체
     * @return ResponseEntity: m3u8 플레이리스트 파일 또는 에러 응답
     */
    @GetMapping("/{id}/stream")
    public ResponseEntity<?> streamVideo(
            @PathVariable Long id,
            @RequestParam(value = "quality", required = false) String quality,
            Authentication authentication
    ) {
        // 인증 검증: 로그인된 사용자만 스트리밍 가능
        if (authentication == null) {
            return ResponseEntity.status(401).body("로그인이 필요합니다.");
        }

        // AssetService를 통한 HLS 스트리밍 처리
        return assetService.streamVideo(id, quality, authentication.getName());
    }
    
    /**
     * 비디오 다운로드 (멀티파트)
     */
    @GetMapping("/{id}/download")
    public ResponseEntity<?> downloadVideo(
            @PathVariable Long id,
            @RequestHeader(value = "Range", required = false) String rangeHeader,
            Authentication authentication
    ) {
        if (authentication == null) {
            return ResponseEntity.status(401).body("로그인이 필요합니다.");
        }
        
        return assetService.downloadVideo(id, rangeHeader, authentication.getName());
    }
    
    /**
     * S3에서 사용자별 동영상 목록 조회
     * GET /api/videos/s3-list
     * 인코딩 상태 정보 포함
     */
    @GetMapping("/s3-list")
    public ResponseEntity<?> getS3VideoList(Authentication authentication) {
        if (authentication == null) {
            return ResponseEntity.status(401).body("로그인이 필요합니다.");
        }
        
        try {
            String email = authentication.getName();
            User user = userRepository.findByEmail(email)
                    .orElseThrow(() -> new RuntimeException("사용자를 찾을 수 없습니다."));
            
            // Asset에서 비디오 목록 조회
            List<Asset> videoAssets = assetRepository.findByUserAndModeOrderByCreatedAtDesc(user, "video");
            
            // 각 파일의 인코딩 상태 정보 포함
            List<Map<String, Object>> filesWithStatus = new ArrayList<>();
            for (Asset asset : videoAssets) {
                Map<String, Object> fileInfo = new HashMap<>();
                
                // 비디오 URL 선택 (HLS > 인코딩된 파일 > 원본)
                String videoUrl = assetService.getVideoUrl(asset);
                fileInfo.put("url", videoUrl);
                fileInfo.put("videoEncodingType", asset.getVideoEncodingType());
                fileInfo.put("isEncoded", "encoded".equals(asset.getVideoEncodingType()) || "hls".equals(asset.getVideoEncodingType()));
                
                // 파일명 추출
                if (videoUrl != null) {
                    String fileName = videoUrl.substring(videoUrl.lastIndexOf("/") + 1);
                    fileInfo.put("fileName", fileName);
                }
                
                filesWithStatus.add(fileInfo);
            }
            
            Map<String, Object> response = new HashMap<>();
            response.put("files", filesWithStatus);
            response.put("count", filesWithStatus.size());
            
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            return ResponseEntity.status(500).body("오류 발생: " + e.getMessage());
        }
    }
    
    /**
     * 동영상 인코딩 요청
     * POST /api/videos/encode
     */
    @PostMapping("/encode")
    public ResponseEntity<?> requestEncoding(
            @RequestBody Map<String, String> request,
            Authentication authentication
    ) {
        if (authentication == null) {
            return ResponseEntity.status(401).body("로그인이 필요합니다.");
        }
        
        try {
            String email = authentication.getName();
            User user = userRepository.findByEmail(email)
                    .orElseThrow(() -> new RuntimeException("사용자를 찾을 수 없습니다."));
            
            String s3Url = request.get("s3Url");
            if (s3Url == null || s3Url.isEmpty()) {
                return ResponseEntity.status(400).body("S3 URL이 필요합니다.");
            }
            
            // S3 URL에서 키 추출
            String s3Key = s3Service.extractKeyFromUrl(s3Url);
            String fileName = s3Key.substring(s3Key.lastIndexOf("/") + 1);
            
            // 기본 설정값
            String storageProvider = "aws";
            String cdnProvider = "aws";
            String outputBucket = "output-bucket"; // 설정에서 가져와야 함
            
            // 인코딩 요청 이벤트 생성
            VideoEncodingRequestEvent event = new VideoEncodingRequestEvent(
                    s3Url,
                    s3Key,
                    user.getId(),
                    fileName,
                    storageProvider,
                    outputBucket,
                    cdnProvider
            );
            
            // Kafka 이벤트 발행
            videoEventPublisher.publishEncodingRequest(event);
            
            Map<String, Object> response = new HashMap<>();
            response.put("message", "인코딩 요청이 전송되었습니다.");
            response.put("s3Url", s3Url);
            
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            return ResponseEntity.status(500).body("인코딩 요청 실패: " + e.getMessage());
        }
    }
    
    /**
     * 비디오 HLS 변환 요청
     * POST /api/videos/{id}/convert-hls
     */
    @PostMapping("/{id}/convert-hls")
    public ResponseEntity<?> convertVideoToHLS(
            @PathVariable Long id,
            Authentication authentication
    ) {
        if (authentication == null) {
            return ResponseEntity.status(401).body("로그인이 필요합니다.");
        }
        
        try {
            String email = authentication.getName();
            User user = userRepository.findByEmail(email)
                    .orElseThrow(() -> new RuntimeException("사용자를 찾을 수 없습니다."));
            
            Asset asset = assetRepository.findById(id)
                    .orElseThrow(() -> new RuntimeException("비디오를 찾을 수 없습니다."));
            
            // 권한 확인: 자신의 비디오만 변환 가능
            if (!asset.getUser().getId().equals(user.getId())) {
                return ResponseEntity.status(403).body("권한이 없습니다.");
            }
            
            if (!"video".equals(asset.getMode())) {
                return ResponseEntity.status(400).body("해당 Asset은 비디오가 아닙니다.");
            }
            
            // 이미 HLS 변환이 완료된 경우
            if (asset.getHlsPlaylistUrl() != null && !asset.getHlsPlaylistUrl().isEmpty() 
                && "hls".equals(asset.getVideoEncodingType())) {
                Map<String, Object> response = new HashMap<>();
                response.put("message", "이미 HLS 변환이 완료된 비디오입니다.");
                response.put("assetId", id);
                // CloudFront URL로 변환하여 반환
                response.put("hlsPlaylistUrl", s3Service.convertS3UrlToCloudFront(asset.getHlsPlaylistUrl()));
                return ResponseEntity.ok(response);
            }
            
            // 이미 처리 중인 경우
            if ("processing".equals(asset.getStatus())) {
                Map<String, Object> response = new HashMap<>();
                response.put("message", "이미 처리 중인 비디오입니다.");
                response.put("assetId", id);
                response.put("status", "processing");
                return ResponseEntity.ok(response);
            }
            
            // HLS 변환 요청
            assetService.requestHlsConversion(asset);
            
            Map<String, Object> response = new HashMap<>();
            response.put("message", "HLS 변환이 시작되었습니다.");
            response.put("assetId", id);
            response.put("status", "processing");
            
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            return ResponseEntity.status(500).body("HLS 변환 요청 실패: " + e.getMessage());
        }
    }
}

