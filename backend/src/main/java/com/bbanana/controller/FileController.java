package com.bbanana.controller;

import com.bbanana.entity.Asset;
import com.bbanana.entity.UploadHistory;
import com.bbanana.entity.User;
import com.bbanana.repository.AssetRepository;
import com.bbanana.repository.UploadHistoryRepository;
import com.bbanana.repository.UserRepository;
import com.bbanana.service.S3Service;
import com.bbanana.service.VideoProcessingService;
import com.bbanana.util.AdminUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;

/**
 * 파일 업로드 및 조회를 담당하는 컨트롤러
 * - 파일은 리소스 타입(image, video, other)과 카테고리(modern, fantasy, romance, other)로 분류되어 저장됩니다
 * - 폴더 구조: uploads/resourceType/category/filename
 * - S3가 설정되어 있으면 S3에 저장, 없으면 로컬 uploads/ 폴더에 저장
 */
@RestController
@RequestMapping("/files")
@RequiredArgsConstructor
@Slf4j
public class FileController {
    
    private final S3Service s3Service;
    private final UploadHistoryRepository historyRepository;
    private final UserRepository userRepository;
    private final AdminUtil adminUtil;
    private final AssetRepository assetRepository;
    private final VideoProcessingService videoProcessingService;
    
    /**
     * 파일 업로드 API
     * POST /api/files/upload
     * 
     * @param file 업로드할 파일
     * @param resourceType 리소스 타입 (image, video, other). 필수
     * @param category 카테고리 (modern, fantasy, romance, other). 필수
     * @param authentication 인증 정보 (JWT 토큰)
     * @return 업로드된 파일의 URL과 파일명
     * 
     * 폴더 구조:
     * - S3: bucket/resourceType/category/uuid.jpg
     * - 로컬: uploads/resourceType/category/uuid.jpg
     */
    @PostMapping("/upload")
    public ResponseEntity<?> uploadFile(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "resourceType", required = false, defaultValue = "image") String resourceType,
            @RequestParam(value = "category", required = false, defaultValue = "other") String category,
            @RequestParam(value = "skipS3", required = false, defaultValue = "false") boolean skipS3,
            Authentication authentication
    ) {
        try {
            if (file.isEmpty()) {
                return ResponseEntity.badRequest().body("파일이 비어있습니다.");
            }
            
            // 리소스 타입 검증
            if (!isValidResourceType(resourceType)) {
                return ResponseEntity.badRequest().body(
                    "유효하지 않은 리소스 타입입니다. (image, video, other 중 하나를 선택하세요)");
            }
            
            // 카테고리 검증
            if (!isValidCategory(category)) {
                return ResponseEntity.badRequest().body(
                    "유효하지 않은 카테고리입니다. (modern, fantasy, romance, other 중 하나를 선택하세요)");
            }
            
            // 유튜브 방식: users/{userId}/{resourceType}/{category}/{filename}
            // 사용자 정보 가져오기
            Long userId = 0L;
            User user = null;
            if (authentication != null) {
                String email = authentication.getName();
                user = userRepository.findByEmail(email).orElse(null);
                if (user != null) {
                    userId = user.getId();
                }
            }
            
            // S3Service가 자동으로 S3 또는 로컬에 저장
            // - skipS3=true인 경우: 로컬에만 저장 (참조 이미지용)
            // - S3 설정이 있고 use-local-fallback=false면 S3에 저장 시도
            // - S3 실패 시 또는 use-local-fallback=true면 로컬 uploads/ 폴더에 저장
            String fileUrl = s3Service.uploadFile(file, userId, resourceType, category, skipS3);
            
            // S3 URL인지 로컬 URL인지 확인
            String s3FileUrl = null;
            if (fileUrl != null && (fileUrl.contains("amazonaws.com") || fileUrl.contains("s3.") || fileUrl.startsWith("https://"))) {
                s3FileUrl = fileUrl;
            }
            
            // 업로드 히스토리를 데이터베이스에 저장 (로그인한 사용자인 경우)
            if (user != null) {
                UploadHistory history = UploadHistory.builder()
                        .user(user)
                        .fileUrl(fileUrl)
                        .resourceType(resourceType)
                        .category(category)
                        .build();
                historyRepository.save(history);
            }
            
            // Asset 엔티티 생성 (로그인한 사용자인 경우만)
            Long assetId = null;
            if (user != null && (resourceType.equals("image") || resourceType.equals("video"))) {
                try {
                    // 파일명을 prompt로 사용
                    String fileName = file.getOriginalFilename();
                    String prompt = fileName != null ? fileName : "Uploaded file";
                    
                    // 이미지/비디오 모드 결정
                    String mode = resourceType.equals("video") ? "video" : "image";
                    
                    // 상태 결정: 이미지는 ready, 비디오는 processing (HLS 변환 필요)
                    String status = mode.equals("video") ? "processing" : "ready";
                    
                    // Asset 생성
                    Asset asset = Asset.builder()
                            .user(user)
                            .mode(mode)
                            .prompt(prompt)
                            .fileUrl(fileUrl) // 레거시 호환성
                            .s3FileUrl(s3FileUrl != null ? s3FileUrl : fileUrl)
                            .s3ThumbnailUrl(s3FileUrl != null ? s3FileUrl : fileUrl) // 썸네일은 파일 URL과 동일하게 설정 (이미지는 동일, 비디오는 나중에 썸네일 생성)
                            .category(category)
                            .status(status)
                            .build();
                    
                    Asset savedAsset = assetRepository.save(asset);
                    assetId = savedAsset.getId();
                    
                    log.info("Asset created successfully. AssetId: {}, Mode: {}, FileUrl: {}", 
                            assetId, mode, fileUrl);
                    
                    // 비디오인 경우 HLS 변환 트리거
                    if (mode.equals("video") && s3FileUrl != null) {
                        try {
                            log.info("Triggering HLS conversion for AssetId: {}", assetId);
                            videoProcessingService.processAsset(savedAsset);
                        } catch (Exception e) {
                            log.error("Failed to trigger HLS conversion for AssetId: {}", assetId, e);
                            // HLS 변환 실패해도 Asset 저장은 성공으로 처리
                        }
                    }
                } catch (Exception e) {
                    log.error("Failed to create Asset for uploaded file. FileUrl: {}, Error: {}", 
                            fileUrl, e.getMessage(), e);
                    // Asset 생성 실패해도 파일 업로드는 성공으로 처리
                }
            }
            
            // 응답용 파일명 추출
            String filename = fileUrl.substring(fileUrl.lastIndexOf("/") + 1);
            return ResponseEntity.ok(new FileResponse(fileUrl, filename, assetId));
        } catch (IOException e) {
            return ResponseEntity.internalServerError().body("파일 업로드 실패: " + e.getMessage());
        }
    }
    
    /**
     * 리소스 타입 검증
     */
    private boolean isValidResourceType(String resourceType) {
        return resourceType != null && 
               (resourceType.equals("image") || resourceType.equals("video") || resourceType.equals("other"));
    }
    
    /**
     * 카테고리 검증
     */
    private boolean isValidCategory(String category) {
        return category != null && 
               (category.equals("modern") || category.equals("fantasy") || 
                category.equals("romance") || category.equals("other"));
    }
    
    /**
     * 업로드 히스토리 조회 API
     * GET /api/files/history?resourceType=image&category=modern
     * 
     * @param resourceType 조회할 리소스 타입 (image, video, other). 없으면 전체 조회
     * @param category 조회할 카테고리 (modern, fantasy, romance, other). 없으면 전체 조회
     * @param authentication 인증 정보
     * @return 해당 사용자의 업로드 히스토리 목록
     */
    @GetMapping("/history")
    public ResponseEntity<?> getHistory(
            @RequestParam(value = "resourceType", required = false) String resourceType,
            @RequestParam(value = "category", required = false) String category,
            Authentication authentication
    ) {
        if (authentication == null || !authentication.isAuthenticated()) {
            return ResponseEntity.ok(List.of());
        }
        
        String email = authentication.getName();
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("사용자를 찾을 수 없습니다."));
        
        // 리소스 타입과 카테고리 조합에 따라 조회
        List<UploadHistory> history;
        if (resourceType != null && !resourceType.isEmpty() && 
            category != null && !category.isEmpty()) {
            // 리소스 타입 + 카테고리 모두 지정
            history = historyRepository.findByUserAndResourceTypeAndCategoryOrderByCreatedAtDesc(
                    user, resourceType, category);
        } else if (resourceType != null && !resourceType.isEmpty()) {
            // 리소스 타입만 지정
            history = historyRepository.findByUserAndResourceTypeOrderByCreatedAtDesc(user, resourceType);
        } else if (category != null && !category.isEmpty()) {
            // 카테고리만 지정
            history = historyRepository.findByUserAndCategoryOrderByCreatedAtDesc(user, category);
        } else {
            // 전체 조회
            history = historyRepository.findByUserOrderByCreatedAtDesc(user);
        }
        
        return ResponseEntity.ok(history);
    }
    
    /**
     * 관리자용 - 특정 유저의 업로드 히스토리 조회 API
     * GET /api/files/admin/history?userId=1&resourceType=image&category=modern
     * 
     * 관리자만 접근 가능합니다. 일반 사용자는 본인의 리소스만 조회할 수 있지만,
     * 관리자는 userId를 지정하여 특정 유저의 리소스를 조회할 수 있습니다.
     * 
     * @param userId 조회할 사용자 ID (필수)
     *               - 관리자 페이지에서 특정 유저를 선택하여 조회할 때 사용
     * @param resourceType 조회할 리소스 타입 (image, video, other). 없으면 전체 조회
     * @param category 조회할 카테고리 (modern, fantasy, romance, other). 없으면 전체 조회
     * @param authentication 인증 정보 (관리자 권한 필요)
     *                      - AdminUtil.requireAdmin()으로 권한 확인
     *                      - 관리자가 아니면 RuntimeException 발생
     * @return 해당 사용자의 업로드 히스토리 목록
     * 
     * 사용 예시:
     * - GET /api/files/admin/history?userId=1 (유저 1의 전체 리소스)
     * - GET /api/files/admin/history?userId=1&resourceType=image (유저 1의 이미지만)
     * - GET /api/files/admin/history?userId=1&resourceType=image&category=modern (유저 1의 이미지 중 현대물만)
     */
    @GetMapping("/admin/history")
    public ResponseEntity<?> getHistoryByAdmin(
            @RequestParam("userId") Long userId,
            @RequestParam(value = "resourceType", required = false) String resourceType,
            @RequestParam(value = "category", required = false) String category,
            Authentication authentication
    ) {
        // 1단계: 관리자 권한 확인
        // 관리자가 아니면 RuntimeException 발생하여 요청 차단
        adminUtil.requireAdmin(authentication);
        
        // 2단계: 조회할 대상 사용자 정보 가져오기
        // userId로 사용자를 찾고, 없으면 예외 발생
        User targetUser = userRepository.findById(userId)
                .orElseThrow(() -> new RuntimeException("사용자를 찾을 수 없습니다."));
        
        // 3단계: 리소스 타입과 카테고리 조합에 따라 조회
        // 파라미터 조합에 따라 적절한 Repository 메서드 호출
        List<UploadHistory> history;
        if (resourceType != null && !resourceType.isEmpty() && 
            category != null && !category.isEmpty()) {
            // 리소스 타입 + 카테고리 모두 지정된 경우
            // 예: 이미지 + 현대물
            history = historyRepository.findByUserAndResourceTypeAndCategoryOrderByCreatedAtDesc(
                    targetUser, resourceType, category);
        } else if (resourceType != null && !resourceType.isEmpty()) {
            // 리소스 타입만 지정된 경우
            // 예: 이미지만
            history = historyRepository.findByUserAndResourceTypeOrderByCreatedAtDesc(targetUser, resourceType);
        } else if (category != null && !category.isEmpty()) {
            // 카테고리만 지정된 경우
            // 예: 현대물만
            history = historyRepository.findByUserAndCategoryOrderByCreatedAtDesc(targetUser, category);
        } else {
            // 파라미터가 없는 경우 - 전체 조회
            history = historyRepository.findByUserOrderByCreatedAtDesc(targetUser);
        }
        
        return ResponseEntity.ok(history);
    }
    
    /**
     * 파일 다운로드 API (리소스 타입/카테고리 포함)
     * GET /api/files/{resourceType}/{category}/{filename}
     * 
     * @param resourceType 리소스 타입 (image, video, other)
     * @param category 카테고리 (modern, fantasy, romance, other)
     * @param filename 파일명 (UUID 형식)
     * @return 파일 바이너리 데이터
     * 
     * S3Service가 자동으로 S3 또는 로컬에서 파일을 찾아 반환합니다
     */
    @GetMapping("/{resourceType}/{category}/{filename:.+}")
    public ResponseEntity<?> getFile(
            @PathVariable String resourceType,
            @PathVariable String category,
            @PathVariable String filename
    ) {
        try {
            // 파일 URL 구성: resourceType/category/filename
            // S3Service가 이 URL을 기반으로 S3 또는 로컬에서 파일 찾음
            String folder = resourceType + "/" + category;
            String fileUrl = "/api/files/" + folder + "/" + filename;
            byte[] fileContent = s3Service.downloadFile(fileUrl);
            
            // 파일 확장자에 따라 Content-Type 자동 설정
            String contentType = "application/octet-stream";
            if (filename.contains(".")) {
                String extension = filename.substring(filename.lastIndexOf(".") + 1).toLowerCase();
                switch (extension) {
                    case "jpg":
                    case "jpeg":
                        contentType = "image/jpeg";
                        break;
                    case "png":
                        contentType = "image/png";
                        break;
                    case "gif":
                        contentType = "image/gif";
                        break;
                    case "mp4":
                        contentType = "video/mp4";
                        break;
                    case "webm":
                        contentType = "video/webm";
                        break;
                }
            }
            
            return ResponseEntity.ok()
                    .header("Content-Type", contentType)
                    .body(fileContent);
        } catch (IOException e) {
            return ResponseEntity.notFound().build();
        }
    }
    
    /**
     * 파일 다운로드 API (레거시 - 기존 호환성)
     * GET /api/files/{folder}/{filename}
     * 
     * 기존 호환성을 위한 엔드포인트
     * @deprecated 새로운 구조에서는 /api/files/{resourceType}/{category}/{filename} 사용 권장
     */
    @Deprecated
    @GetMapping("/{folder}/{filename:.+}")
    public ResponseEntity<?> getFileLegacy(
            @PathVariable String folder,
            @PathVariable String filename
    ) {
        try {
            // 기존 방식: folder를 그대로 사용
            String fileUrl = "/api/files/" + folder + "/" + filename;
            byte[] fileContent = s3Service.downloadFile(fileUrl);
            
            String contentType = "application/octet-stream";
            if (filename.contains(".")) {
                String extension = filename.substring(filename.lastIndexOf(".") + 1).toLowerCase();
                switch (extension) {
                    case "jpg":
                    case "jpeg":
                        contentType = "image/jpeg";
                        break;
                    case "png":
                        contentType = "image/png";
                        break;
                    case "gif":
                        contentType = "image/gif";
                        break;
                    case "mp4":
                        contentType = "video/mp4";
                        break;
                    case "webm":
                        contentType = "video/webm";
                        break;
                }
            }
            
            return ResponseEntity.ok()
                    .header("Content-Type", contentType)
                    .body(fileContent);
        } catch (IOException e) {
            return ResponseEntity.notFound().build();
        }
    }
    
    /**
     * 파일 업로드 응답 DTO
     */
    public static class FileResponse {
        private String url;      // 파일 접근 URL (S3 URL 또는 /api/files/folder/filename 형식)
        private String filename; // 파일명 (UUID.확장자)
        private Long assetId;    // 생성된 Asset ID (있는 경우)
        
        public FileResponse(String url, String filename) {
            this.url = url;
            this.filename = filename;
            this.assetId = null;
        }
        
        public FileResponse(String url, String filename, Long assetId) {
            this.url = url;
            this.filename = filename;
            this.assetId = assetId;
        }
        
        public String getUrl() {
            return url;
        }
        
        public String getFilename() {
            return filename;
        }
        
        public Long getAssetId() {
            return assetId;
        }
        
        // 레거시 호환성을 위한 fileUrl getter
        public String getFileUrl() {
            return url;
        }
    }
}
