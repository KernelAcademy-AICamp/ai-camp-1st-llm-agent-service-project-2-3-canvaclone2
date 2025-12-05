package com.bbanana.controller;

import com.bbanana.dto.AdminDashboardResponse;
import com.bbanana.dto.AuthRequest;
import com.bbanana.dto.AuthResponse;
import com.bbanana.entity.Asset;
import com.bbanana.entity.PaymentHistory;
import com.bbanana.entity.User;
import com.bbanana.repository.*;
import com.bbanana.security.JwtUtil;
import com.bbanana.service.AssetService;
import com.bbanana.service.S3Service;
import com.bbanana.service.VideoProcessingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;
import software.amazon.awssdk.services.s3.model.S3Object;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/admin")
@RequiredArgsConstructor
@Slf4j
@CrossOrigin(origins = "*")
public class AdminController {

    private final UserRepository userRepository;
    private final AssetRepository assetRepository;
    private final PaymentHistoryRepository paymentHistoryRepository;
    private final S3Service s3Service;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;
    private final VideoProcessingService videoProcessingService;
    private final AssetService assetService;

    /**
     * 관리자 로그인
     * 관리자 권한이 있는 사용자만 로그인 가능
     */
    @PostMapping("/login")
    public ResponseEntity<?> adminLogin(@RequestBody AuthRequest request) {
        try {
            log.info("관리자 로그인 시도: email={}", request.getEmail());
            
            User user = userRepository.findByEmail(request.getEmail())
                    .orElseThrow(() -> {
                        log.warn("관리자 로그인 실패: 사용자를 찾을 수 없음 - email={}", request.getEmail());
                        return new RuntimeException("이메일 또는 비밀번호가 올바르지 않습니다.");
                    });
            
            log.info("사용자 찾음: id={}, email={}, role={}", user.getId(), user.getEmail(), user.getRole());
            
            // 비밀번호 확인
            if (!passwordEncoder.matches(request.getPassword(), user.getPassword())) {
                log.warn("관리자 로그인 실패: 비밀번호 불일치 - email={}", request.getEmail());
                throw new RuntimeException("이메일 또는 비밀번호가 올바르지 않습니다.");
            }
            
            // 관리자 권한 확인
            if (user.getRole() != User.UserRole.ADMIN) {
                log.warn("관리자 로그인 실패: 관리자 권한 없음 - email={}, role={}", request.getEmail(), user.getRole());
                throw new RuntimeException("관리자 권한이 없습니다.");
            }
            
            String token = jwtUtil.generateToken(user.getEmail());
            log.info("관리자 로그인 성공: email={}, id={}", user.getEmail(), user.getId());
            
            return ResponseEntity.ok(AuthResponse.builder()
                    .token(token)
                    .user(AuthResponse.UserDto.builder()
                            .id(user.getId())
                            .email(user.getEmail())
                            .name(user.getName())
                            .credits(user.getCredits())
                            .role(user.getRole().name())
                            .build())
                    .build());
        } catch (RuntimeException e) {
            log.error("관리자 로그인 에러: {}", e.getMessage(), e);
            Map<String, String> errorResponse = new HashMap<>();
            errorResponse.put("message", e.getMessage());
            return ResponseEntity.status(401).body(errorResponse);
        } catch (Exception e) {
            log.error("관리자 로그인 예상치 못한 에러: {}", e.getMessage(), e);
            Map<String, String> errorResponse = new HashMap<>();
            errorResponse.put("message", "로그인 처리 중 오류가 발생했습니다.");
            return ResponseEntity.status(500).body(errorResponse);
        }
    }
    
    /**
     * 현재 로그인한 관리자 정보 조회
     */
    @GetMapping("/me")
    public ResponseEntity<?> getCurrentAdmin(
            org.springframework.security.core.Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            return ResponseEntity.status(401).build();
        }
        
        String email = authentication.getName();
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("사용자를 찾을 수 없습니다."));
        
        // 관리자 권한 확인
        if (user.getRole() != User.UserRole.ADMIN) {
            return ResponseEntity.status(403).build();
        }
        
        return ResponseEntity.ok(AuthResponse.builder()
                .user(AuthResponse.UserDto.builder()
                        .id(user.getId())
                        .email(user.getEmail())
                        .name(user.getName())
                        .credits(user.getCredits())
                        .role(user.getRole().name())
                        .build())
                .build());
    }

    /**
     * 관리자 대시보드 통계
     */
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/dashboard")
    public ResponseEntity<AdminDashboardResponse> getDashboard() {
        try {
            LocalDateTime now = LocalDateTime.now();
            LocalDateTime todayStart = now.toLocalDate().atStartOfDay();
            LocalDateTime weekStart = now.minusDays(7);
            LocalDateTime monthStart = now.minusDays(30);

            // 사용자 통계
            Long totalUsers = userRepository.count();
            Long activeUsers = totalUsers; // 모든 사용자를 활성 사용자로 간주
            Long todayNewUsers = userRepository.countByCreatedAtAfter(todayStart);
            Long weekNewUsers = userRepository.countByCreatedAtAfter(weekStart);
            Long monthNewUsers = userRepository.countByCreatedAtAfter(monthStart);

            // 에셋 및 비디오 통계
            Long totalAssets = assetRepository.count();
            Long totalVideos = assetRepository.countByMode("video");

            // 결제 통계
            Long totalPayments = paymentHistoryRepository.count();
            BigDecimal totalRevenue = paymentHistoryRepository.getTotalRevenue();
            BigDecimal todayRevenue = paymentHistoryRepository.getTotalRevenueSince(todayStart);
            BigDecimal weekRevenue = paymentHistoryRepository.getTotalRevenueSince(weekStart);
            BigDecimal monthRevenue = paymentHistoryRepository.getTotalRevenueSince(monthStart);

            // 스토리지 사용량
            long storageBytes = calculateStorageUsage();
            String storageFormatted = formatBytes(storageBytes);

            AdminDashboardResponse response = AdminDashboardResponse.builder()
                    .totalUsers(totalUsers)
                    .activeUsers(activeUsers)
                    .totalAssets(totalAssets)
                    .totalVideos(totalVideos)
                    .totalPayments(totalPayments)
                    .totalRevenue(totalRevenue != null ? totalRevenue : BigDecimal.ZERO)
                    .todayRevenue(todayRevenue != null ? todayRevenue : BigDecimal.ZERO)
                    .weekRevenue(weekRevenue != null ? weekRevenue : BigDecimal.ZERO)
                    .monthRevenue(monthRevenue != null ? monthRevenue : BigDecimal.ZERO)
                    .todayNewUsers(todayNewUsers)
                    .weekNewUsers(weekNewUsers)
                    .monthNewUsers(monthNewUsers)
                    .storageUsedBytes(storageBytes)
                    .storageUsedFormatted(storageFormatted)
                    .build();

            return ResponseEntity.ok(response);
        } catch (Exception e) {
            log.error("Failed to get dashboard", e);
            return ResponseEntity.internalServerError().build();
        }
    }

    /**
     * 사용자 목록 조회 (페이징)
     */
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/users")
    public ResponseEntity<Page<User>> getUsers(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String search) {
        try {
            Pageable pageable = PageRequest.of(page, size, Sort.by("createdAt").descending());
            Page<User> users;

            if (search != null && !search.isEmpty()) {
                users = userRepository.findByEmailContainingOrNameContaining(search, search, pageable);
            } else {
                users = userRepository.findAll(pageable);
            }

            return ResponseEntity.ok(users);
        } catch (Exception e) {
            log.error("Failed to get users", e);
            return ResponseEntity.internalServerError().build();
        }
    }

    /**
     * 사용자 상세 조회
     */
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/users/{id}")
    public ResponseEntity<Map<String, Object>> getUserDetail(@PathVariable Long id) {
        try {
            User user = userRepository.findById(id)
                    .orElseThrow(() -> new RuntimeException("User not found"));

            List<Asset> assets = assetRepository.findByUserIdOrderByCreatedAtDesc(id);
            List<PaymentHistory> payments = paymentHistoryRepository.findByUserIdOrderByCreatedAtDesc(id);

            Map<String, Object> response = new HashMap<>();
            response.put("user", user);
            response.put("assets", assets);
            response.put("payments", payments);
            response.put("totalAssets", assets.size());
            response.put("totalPayments", payments.size());

            return ResponseEntity.ok(response);
        } catch (Exception e) {
            log.error("Failed to get user detail", e);
            return ResponseEntity.internalServerError().build();
        }
    }

    /**
     * 사용자 수정
     */
    @PreAuthorize("hasRole('ADMIN')")
    @PutMapping("/users/{id}")
    public ResponseEntity<User> updateUser(@PathVariable Long id, @RequestBody Map<String, Object> updates) {
        try {
            User user = userRepository.findById(id)
                    .orElseThrow(() -> new RuntimeException("User not found"));

            if (updates.containsKey("name")) {
                user.setName((String) updates.get("name"));
            }
            if (updates.containsKey("credits")) {
                user.setCredits((Integer) updates.get("credits"));
            }
            // isActive 필드가 없으므로 제거됨
            if (updates.containsKey("role")) {
                String role = (String) updates.get("role");
                user.setRole(User.UserRole.valueOf(role));
            }

            User savedUser = userRepository.save(user);
            return ResponseEntity.ok(savedUser);
        } catch (Exception e) {
            log.error("Failed to update user", e);
            return ResponseEntity.internalServerError().build();
        }
    }

    /**
     * 사용자 삭제
     */
    @PreAuthorize("hasRole('ADMIN')")
    @DeleteMapping("/users/{id}")
    public ResponseEntity<Void> deleteUser(@PathVariable Long id) {
        try {
            userRepository.deleteById(id);
            return ResponseEntity.ok().build();
        } catch (Exception e) {
            log.error("Failed to delete user", e);
            return ResponseEntity.internalServerError().build();
        }
    }

    /**
     * 결제 내역 목록
     */
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/payments")
    public ResponseEntity<Page<PaymentHistory>> getPayments(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        try {
            Pageable pageable = PageRequest.of(page, size, Sort.by("createdAt").descending());
            Page<PaymentHistory> payments = paymentHistoryRepository.findAll(pageable);
            return ResponseEntity.ok(payments);
        } catch (Exception e) {
            log.error("Failed to get payments", e);
            return ResponseEntity.internalServerError().build();
        }
    }

    /**
     * 에셋 목록 조회
     */
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/assets")
    public ResponseEntity<Page<Asset>> getAssets(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        try {
            Pageable pageable = PageRequest.of(page, size, Sort.by("createdAt").descending());
            Page<Asset> assets = assetRepository.findAll(pageable);
            return ResponseEntity.ok(assets);
        } catch (Exception e) {
            log.error("Failed to get assets", e);
            return ResponseEntity.internalServerError().build();
        }
    }

    /**
     * 에셋 삭제
     */
    @PreAuthorize("hasRole('ADMIN')")
    @DeleteMapping("/assets/{id}")
    public ResponseEntity<Void> deleteAsset(@PathVariable Long id) {
        try {
            Asset asset = assetRepository.findById(id)
                    .orElseThrow(() -> new RuntimeException("에셋을 찾을 수 없습니다."));
            
            // S3 파일 삭제 (s3FileUrl 우선, 없으면 fileUrl 확인)
            String s3FileUrlToDelete = asset.getS3FileUrl() != null ? asset.getS3FileUrl() : asset.getFileUrl();
            String s3ThumbnailUrlToDelete = asset.getS3ThumbnailUrl() != null ? asset.getS3ThumbnailUrl() : asset.getThumbnailUrl();
            
            // S3 URL 또는 CloudFront URL인 경우에만 삭제 시도
            if (s3FileUrlToDelete != null && s3Service.isS3OrCloudFrontUrl(s3FileUrlToDelete)) {
                try {
                    s3Service.deleteFile(s3FileUrlToDelete);
                    log.info("S3 file deleted successfully. AssetId: {}, FileUrl: {}", id, s3FileUrlToDelete);
                } catch (Exception e) {
                    log.error("Failed to delete S3 file, but continuing with asset deletion. AssetId: {}, FileUrl: {}, Error: {}", 
                            id, s3FileUrlToDelete, e.getMessage(), e);
                }
            }
            
            // 썸네일 URL이 다르고 S3 URL 또는 CloudFront URL인 경우 썸네일도 삭제
            if (s3ThumbnailUrlToDelete != null && 
                !s3ThumbnailUrlToDelete.equals(s3FileUrlToDelete) &&
                s3Service.isS3OrCloudFrontUrl(s3ThumbnailUrlToDelete)) {
                try {
                    s3Service.deleteFile(s3ThumbnailUrlToDelete);
                    log.info("S3 thumbnail deleted successfully. AssetId: {}, ThumbnailUrl: {}", id, s3ThumbnailUrlToDelete);
                } catch (Exception e) {
                    log.warn("Failed to delete S3 thumbnail, but continuing with asset deletion. AssetId: {}, Error: {}", 
                            id, e.getMessage());
                }
            }
            
            // DB 삭제
            assetRepository.delete(asset);
            log.info("Asset deleted successfully. AssetId: {}", id);
            return ResponseEntity.ok().build();
        } catch (Exception e) {
            log.error("Failed to delete asset", e);
            return ResponseEntity.internalServerError().build();
        }
    }

    /**
     * 비디오 목록 조회
     */
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/videos")
    public ResponseEntity<Page<Asset>> getVideos(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        try {
            Pageable pageable = PageRequest.of(page, size, Sort.by("createdAt").descending());
            Page<Asset> videos = assetRepository.findByModeOrderByCreatedAtDesc("video", pageable);
            
            // assetId 기반으로 HLS와 썸네일 URL 설정
            List<Asset> updatedVideos = videos.getContent().stream().map(video -> {
                String hlsUrl = assetService.getHlsPlaylistUrl(video);
                if (hlsUrl != null && !hlsUrl.isEmpty()) {
                    video.setHlsPlaylistUrl(hlsUrl);
                }
                
                String thumbnailUrl = assetService.getThumbnailUrl(video);
                if (thumbnailUrl != null && !thumbnailUrl.isEmpty()) {
                    video.setThumbnailUrl(thumbnailUrl);
                    video.setS3ThumbnailUrl(thumbnailUrl);
                }
                return video;
            }).collect(java.util.stream.Collectors.toList());
            
            Page<Asset> updatedPage = new PageImpl<>(updatedVideos, videos.getPageable(), videos.getTotalElements());
            return ResponseEntity.ok(updatedPage);
        } catch (Exception e) {
            log.error("Failed to get videos", e);
            return ResponseEntity.internalServerError().build();
        }
    }
    
    /**
     * 비디오 단일 조회 (상태 확인용)
     */
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/videos/{id}")
    public ResponseEntity<Asset> getVideo(@PathVariable Long id) {
        try {
            Asset asset = assetRepository.findById(id)
                    .orElseThrow(() -> new RuntimeException("비디오를 찾을 수 없습니다."));
            
            if (!"video".equals(asset.getMode())) {
                throw new RuntimeException("해당 Asset은 비디오가 아닙니다.");
            }
            
            // assetId 기반으로 HLS와 썸네일 URL 설정
            String hlsUrl = assetService.getHlsPlaylistUrl(asset);
            if (hlsUrl != null && !hlsUrl.isEmpty()) {
                asset.setHlsPlaylistUrl(hlsUrl);
            }
            
            String thumbnailUrl = assetService.getThumbnailUrl(asset);
            if (thumbnailUrl != null && !thumbnailUrl.isEmpty()) {
                asset.setThumbnailUrl(thumbnailUrl);
                asset.setS3ThumbnailUrl(thumbnailUrl);
            }
            
            return ResponseEntity.ok(asset);
        } catch (Exception e) {
            log.error("Failed to get video. AssetId: {}", id, e);
            return ResponseEntity.notFound().build();
        }
    }

    /**
     * 비디오 썸네일 생성
     */
    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/videos/{id}/generate-thumbnail")
    public ResponseEntity<Map<String, Object>> generateVideoThumbnail(@PathVariable Long id) {
        try {
            Asset asset = assetRepository.findById(id)
                    .orElseThrow(() -> new RuntimeException("비디오를 찾을 수 없습니다."));
            
            if (!"video".equals(asset.getMode())) {
                throw new RuntimeException("해당 Asset은 비디오가 아닙니다.");
            }
            
            // 썸네일 생성 요청 (비동기)
            videoProcessingService.generateThumbnailForAsset(id);
            
            Map<String, Object> response = new HashMap<>();
            response.put("message", "썸네일 생성이 시작되었습니다.");
            response.put("assetId", id);
            response.put("status", "processing");
            
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            log.error("Failed to generate thumbnail for video. AssetId: {}", id, e);
            Map<String, Object> errorResponse = new HashMap<>();
            errorResponse.put("error", e.getMessage());
            return ResponseEntity.status(500).body(errorResponse);
        }
    }
    
    /**
     * S3 버킷 CORS 설정
     */
    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/system/configure-s3-cors")
    public ResponseEntity<Map<String, Object>> configureS3Cors(@RequestParam(required = false) String bucketName) {
        log.info("S3 CORS 설정 요청 받음. BucketName: {}", bucketName);
        try {
            s3Service.configureBucketCors(bucketName);
            
            Map<String, Object> response = new HashMap<>();
            response.put("message", "S3 CORS 설정이 성공적으로 적용되었습니다.");
            response.put("status", "success");
            
            log.info("S3 CORS 설정 성공.");
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            log.error("Failed to configure S3 CORS.", e);
            Map<String, Object> errorResponse = new HashMap<>();
            errorResponse.put("error", e.getMessage());
            errorResponse.put("status", "error");
            return ResponseEntity.status(500).body(errorResponse);
        }
    }

    /**
     * 비디오 HLS 변환 요청
     */
    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/videos/{id}/convert-hls")
    public ResponseEntity<Map<String, Object>> convertVideoToHLS(@PathVariable Long id) {
        log.info("HLS 변환 요청 받음. AssetId: {}", id);
        try {
            Asset asset = assetRepository.findById(id)
                    .orElseThrow(() -> {
                        log.error("비디오를 찾을 수 없습니다. AssetId: {}", id);
                        return new RuntimeException("비디오를 찾을 수 없습니다. AssetId: " + id);
                    });
            
            log.info("Asset 찾음. AssetId: {}, Mode: {}, Status: {}, OriginalFileUrl: {}", 
                    asset.getId(), asset.getMode(), asset.getStatus(), asset.getOriginalFileUrl());
            
            if (!"video".equals(asset.getMode())) {
                log.error("해당 Asset은 비디오가 아닙니다. AssetId: {}, Mode: {}", id, asset.getMode());
                throw new RuntimeException("해당 Asset은 비디오가 아닙니다. Mode: " + asset.getMode());
            }
            
            // HLS 변환 요청
            log.info("HLS 변환 요청 시작. AssetId: {}", id);
            assetService.requestHlsConversion(asset);
            
            Map<String, Object> response = new HashMap<>();
            response.put("message", "HLS 변환이 시작되었습니다.");
            response.put("assetId", id);
            response.put("status", "processing");
            
            log.info("HLS 변환 요청 성공. AssetId: {}", id);
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            log.error("Failed to request HLS conversion for video. AssetId: {}", id, e);
            Map<String, Object> errorResponse = new HashMap<>();
            errorResponse.put("error", e.getMessage());
            errorResponse.put("assetId", id);
            errorResponse.put("status", "error");
            return ResponseEntity.status(500).body(errorResponse);
        }
    }
    
    /**
     * 비디오 썸네일 삭제 (썸네일만 삭제, 동영상은 유지)
     */
    @PreAuthorize("hasRole('ADMIN')")
    @DeleteMapping("/videos/{id}/thumbnail")
    public ResponseEntity<Map<String, Object>> deleteVideoThumbnail(@PathVariable Long id) {
        try {
            Asset asset = assetRepository.findById(id)
                    .orElseThrow(() -> new RuntimeException("비디오를 찾을 수 없습니다."));
            
            if (!"video".equals(asset.getMode())) {
                throw new RuntimeException("해당 Asset은 비디오가 아닙니다.");
            }
            
            // 썸네일 URL 가져오기
            String thumbnailUrl = asset.getS3ThumbnailUrl() != null ? asset.getS3ThumbnailUrl() : asset.getThumbnailUrl();
            
            if (thumbnailUrl == null || thumbnailUrl.isEmpty()) {
                Map<String, Object> response = new HashMap<>();
                response.put("message", "삭제할 썸네일이 없습니다.");
                return ResponseEntity.ok(response);
            }
            
            // S3에서 썸네일 파일 삭제
            if (s3Service.isS3OrCloudFrontUrl(thumbnailUrl)) {
                try {
                    s3Service.deleteFile(thumbnailUrl);
                    log.info("S3 thumbnail deleted successfully. AssetId: {}, ThumbnailUrl: {}", id, thumbnailUrl);
                } catch (Exception e) {
                    log.warn("Failed to delete S3 thumbnail. AssetId: {}, Error: {}", id, e.getMessage());
                }
            }
            
            // DB에서 썸네일 URL 제거 (파일은 삭제했지만 DB는 업데이트)
            asset.setS3ThumbnailUrl(null);
            asset.setThumbnailUrl(null);
            assetRepository.save(asset);
            
            log.info("Video thumbnail deleted successfully. AssetId: {}", id);
            
            Map<String, Object> response = new HashMap<>();
            response.put("message", "썸네일이 삭제되었습니다.");
            response.put("assetId", id);
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            log.error("Failed to delete video thumbnail. AssetId: {}", id, e);
            Map<String, Object> errorResponse = new HashMap<>();
            errorResponse.put("error", e.getMessage());
            return ResponseEntity.status(500).body(errorResponse);
        }
    }
    
    /**
     * 비디오 삭제 (동영상 전체 삭제: S3 파일 + DB 레코드 모두 삭제)
     */
    @PreAuthorize("hasRole('ADMIN')")
    @DeleteMapping("/videos/{id}")
    public ResponseEntity<Void> deleteVideo(@PathVariable Long id) {
        try {
            Asset asset = assetRepository.findById(id)
                    .orElseThrow(() -> new RuntimeException("비디오를 찾을 수 없습니다."));
            
            if (!"video".equals(asset.getMode())) {
                throw new RuntimeException("해당 Asset은 비디오가 아닙니다.");
            }
            
            Long userId = asset.getUser().getId();
            // category 추출 (null이면 "general" 사용)
            String category = asset.getCategory() != null && !asset.getCategory().isEmpty() 
                    ? asset.getCategory() : "general";
            
            // 1. HLS 폴더 전체 삭제: users/{userId}/assets/{category}/{assetId}/hls/
            String hlsPrefix = String.format("users/%d/assets/%s/%d/hls/", userId, category, id);
            try {
                s3Service.deleteDirectory(hlsPrefix);
                log.info("S3 HLS directory deleted successfully. AssetId: {}, Prefix: {}", id, hlsPrefix);
            } catch (Exception e) {
                log.warn("Failed to delete S3 HLS directory, but continuing. AssetId: {}, Prefix: {}, Error: {}", 
                        id, hlsPrefix, e.getMessage());
            }
            
            // 2. 썸네일 폴더 전체 삭제: users/{userId}/assets/{category}/{assetId}/thumbnails/
            String thumbnailPrefix = String.format("users/%d/assets/%s/%d/thumbnails/", userId, category, id);
            try {
                s3Service.deleteDirectory(thumbnailPrefix);
                log.info("S3 thumbnail directory deleted successfully. AssetId: {}, Prefix: {}", id, thumbnailPrefix);
            } catch (Exception e) {
                log.warn("Failed to delete S3 thumbnail directory, but continuing. AssetId: {}, Prefix: {}, Error: {}", 
                        id, thumbnailPrefix, e.getMessage());
            }
            
            // 3. MP4 파일 삭제: users/{userId}/videos/{category}/{assetId}/
            String videoPrefix = String.format("users/%d/videos/%s/%d/", userId, category, id);
            try {
                s3Service.deleteDirectory(videoPrefix);
                log.info("S3 video directory deleted successfully. AssetId: {}, Prefix: {}", id, videoPrefix);
            } catch (Exception e) {
                log.warn("Failed to delete S3 video directory, but continuing. AssetId: {}, Prefix: {}, Error: {}", 
                        id, videoPrefix, e.getMessage());
            }
            
            // 레거시 경로 지원: 기존 URL 기반 삭제도 시도
            String originalFileUrl = asset.getOriginalFileUrl() != null ? asset.getOriginalFileUrl() : 
                                    (asset.getS3FileUrl() != null ? asset.getS3FileUrl() : asset.getFileUrl());
            if (originalFileUrl != null && 
                s3Service.isS3OrCloudFrontUrl(originalFileUrl)) {
                try {
                    s3Service.deleteFile(originalFileUrl);
                    log.info("S3 legacy video file deleted successfully. AssetId: {}, FileUrl: {}", id, originalFileUrl);
                } catch (Exception e) {
                    log.debug("Failed to delete legacy S3 video file (may not exist). AssetId: {}, FileUrl: {}, Error: {}", 
                            id, originalFileUrl, e.getMessage());
                }
            }
            
            // 4. DB 삭제
            assetRepository.delete(asset);
            log.info("Video deleted successfully. AssetId: {}", id);
            return ResponseEntity.ok().build();
        } catch (Exception e) {
            log.error("Failed to delete video", e);
            return ResponseEntity.internalServerError().build();
        }
    }

    /**
     * S3와 DB 동기화
     */
    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/sync-assets")
    public ResponseEntity<Map<String, Object>> syncAssets() {
        try {
            log.info("S3 동기화 시작...");
            List<S3Object> objects = new ArrayList<>();
            String errorMessage = null;
            
            // S3에서 객체 조회 시도
            try {
                objects = s3Service.listObjects("users/"); // users/ 폴더 아래 모든 객체 조회
                log.info("S3에서 총 {}개의 객체를 찾았습니다.", objects.size());
            } catch (RuntimeException e) {
                String errorMsg = e.getMessage();
                log.error("S3에서 객체를 가져오는데 실패했습니다. Error: {}", errorMsg, e);
                
                // S3 설정 관련 에러인지 확인
                if (errorMsg != null && errorMsg.contains("S3가 설정되지 않았습니다")) {
                    errorMessage = "S3가 설정되지 않았습니다. application.properties에서 AWS S3 설정을 확인해주세요.";
                } else if (errorMsg != null && errorMsg.contains("Failed to list objects from S3")) {
                    errorMessage = "S3 연결에 실패했습니다. AWS 자격 증명 및 네트워크 연결을 확인해주세요. 상세 에러: " + errorMsg;
                } else {
                    errorMessage = "S3 동기화 중 오류가 발생했습니다: " + errorMsg;
                }
                
                // 에러가 발생했지만 로컬 파일 시스템 확인은 시도
                log.info("로컬 파일 시스템 확인을 시도합니다...");
            } catch (Exception e) {
                String errorMsg = e.getMessage();
                log.error("예상치 못한 오류가 발생했습니다. Error: {}", errorMsg, e);
                errorMessage = "예상치 못한 오류가 발생했습니다: " + (errorMsg != null ? errorMsg : e.getClass().getSimpleName());
            }
            
            // 로컬 파일 시스템도 확인 (S3가 없거나 실패한 경우)
            // 주의: 로컬 파일은 S3Object로 변환하기 어려우므로, 
            // 현재는 S3에서만 동기화하고, 로컬 파일은 별도 API로 처리하는 것을 권장합니다.
            if (objects.isEmpty() && errorMessage == null) {
                try {
                    Path uploadsDir = Paths.get("uploads/users/");
                    if (Files.exists(uploadsDir)) {
                        log.info("로컬 파일 시스템에서 파일을 찾는 중... (현재는 S3만 지원)");
                        // TODO: 로컬 파일 시스템 동기화 구현
                    }
                } catch (Exception localEx) {
                    log.warn("로컬 파일 시스템 확인 실패: {}", localEx.getMessage());
                }
            }
            
            // S3 연결 실패 시 에러 응답 반환
            if (errorMessage != null && objects.isEmpty()) {
                Map<String, Object> errorResponse = new HashMap<>();
                errorResponse.put("success", false);
                errorResponse.put("error", errorMessage);
                errorResponse.put("totalObjects", 0);
                errorResponse.put("processedCount", 0);
                errorResponse.put("syncedCount", 0);
                errorResponse.put("errorCount", 0);
                errorResponse.put("skippedCount", 0);
                log.warn("S3 동기화 실패: {}", errorMessage);
                return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(errorResponse);
            }
            
            log.info("총 {}개의 객체를 처리합니다.", objects.size());
            
            int syncedCount = 0;
            int errorCount = 0;
            int skippedCount = 0;
            int processedCount = 0;

            for (S3Object object : objects) {
                String key = object.key();
                processedCount++;
                
                // 디렉토리는 건너뛰기
                if (key.endsWith("/")) {
                    skippedCount++;
                    continue;
                }
                
                // 패턴 1: users/{userId}/image/general/{filename} (이미지)
                // 패턴 2: users/{userId}/videos/{assetId}/{filename} (동영상 MP4 - 새 경로)
                // 패턴 3: users/{userId}/video/{category}/{filename} (동영상 MP4 - 레거시 경로)
                // 패턴 4: users/{userId}/assets/{category}/{assetId}/hls/master.m3u8 (HLS 마스터 플레이리스트 - DB 생성/업데이트)
                // 패턴 5: users/{userId}/assets/{category}/{assetId}/hls/... (HLS 세그먼트 파일 - 건너뛰기)
                // 패턴 6: users/{userId}/assets/{category}/{assetId}/thumbnails/... (썸네일 - 건너뛰기)
                
                // HLS 마스터 플레이리스트 파일 처리: users/{userId}/assets/{category}/{assetId}/hls/master.m3u8
                Pattern hlsMasterPattern = Pattern.compile("users/(\\d+)/assets/([^/]+)/(\\d+)/hls/master\\.m3u8");
                Matcher hlsMasterMatcher = hlsMasterPattern.matcher(key);
                
                if (hlsMasterMatcher.find()) {
                    try {
                        Long userId = Long.parseLong(hlsMasterMatcher.group(1));
                        String category = hlsMasterMatcher.group(2);
                        Long assetId = Long.parseLong(hlsMasterMatcher.group(3));
                        
                        log.debug("HLS 마스터 플레이리스트 발견: Key={}, UserId={}, Category={}, AssetId={}", key, userId, category, assetId);
                        // CloudFront URL로 생성 (이미 getFileUrl이 CloudFront URL 반환)
                        String hlsPlaylistUrl = s3Service.getFileUrl(key);
                        
                        // Asset 조회 또는 생성
                        Asset videoAsset = assetRepository.findById(assetId).orElse(null);
                        
                        if (videoAsset != null && "video".equals(videoAsset.getMode())) {
                            // 기존 Asset 업데이트
                            boolean needsUpdate = false;
                            
                            // hlsPlaylistUrl 업데이트
                            if (videoAsset.getHlsPlaylistUrl() == null || !videoAsset.getHlsPlaylistUrl().equals(hlsPlaylistUrl)) {
                                videoAsset.setHlsPlaylistUrl(hlsPlaylistUrl);
                                needsUpdate = true;
                            }
                            
                            // videoEncodingType 업데이트
                            if (!"hls".equals(videoAsset.getVideoEncodingType())) {
                                videoAsset.setVideoEncodingType("hls");
                                needsUpdate = true;
                            }
                            
                            // status를 ready로 업데이트 (HLS 파일이 있으면 ready 상태)
                            if (!"ready".equals(videoAsset.getStatus()) && !"processing".equals(videoAsset.getStatus())) {
                                videoAsset.setStatus("ready");
                                needsUpdate = true;
                            }
                            
                            // 원본 MP4 파일 경로 확인 및 업데이트
                            String mp4Prefix = String.format("users/%d/video/%s/%d/", userId, category, assetId);
                            try {
                                List<S3Object> mp4Files = s3Service.listObjects(mp4Prefix).stream()
                                    .filter(obj -> obj.key().toLowerCase().endsWith(".mp4"))
                                    .collect(Collectors.toList());
                                
                                if (!mp4Files.isEmpty()) {
                                    String mp4Key = mp4Files.get(0).key();
                                    String mp4Url = s3Service.getFileUrl(mp4Key);
                                    
                                    if (videoAsset.getOriginalFileUrl() == null || !videoAsset.getOriginalFileUrl().equals(mp4Url)) {
                                        videoAsset.setOriginalFileUrl(mp4Url);
                                        videoAsset.setS3FileUrl(mp4Url);
                                        videoAsset.setFileUrl(mp4Url);
                                        needsUpdate = true;
                                        log.info("원본 MP4 파일 발견 및 업데이트: AssetId={}, MP4={}", assetId, mp4Key);
                                    }
                                }
                            } catch (Exception e) {
                                log.warn("원본 MP4 파일 검색 실패: AssetId={}, Prefix={}, Error={}", assetId, mp4Prefix, e.getMessage());
                            }
                            
                            if (needsUpdate) {
                                videoAsset = assetRepository.save(videoAsset);
                                syncedCount++;
                                log.info("HLS 마스터 플레이리스트로 Asset 업데이트 완료. AssetId: {}, HlsPlaylistUrl: {}, Status: ready", 
                                        videoAsset.getId(), hlsPlaylistUrl);
                            }
                        } else if (videoAsset == null) {
                            // Asset이 없으면 새로 생성
                            log.info("HLS 파일로부터 새로운 Video Asset 생성 시도: AssetId={}, UserId={}, Category={}", assetId, userId, category);
                            
                            // User 조회
                            User user = userRepository.findById(userId).orElse(null);
                            if (user == null) {
                                log.warn("User not found for HLS asset. UserId: {}, AssetId: {}", userId, assetId);
                                errorCount++;
                                continue;
                            }
                            
                            // 원본 MP4 파일 검색
                            String mp4Prefix = String.format("users/%d/video/%s/%d/", userId, category, assetId);
                            String mp4Url = null;
                            try {
                                List<S3Object> mp4Files = s3Service.listObjects(mp4Prefix).stream()
                                    .filter(obj -> obj.key().toLowerCase().endsWith(".mp4"))
                                    .collect(Collectors.toList());
                                
                                if (!mp4Files.isEmpty()) {
                                    String mp4Key = mp4Files.get(0).key();
                                    mp4Url = s3Service.getFileUrl(mp4Key);
                                    log.info("원본 MP4 파일 발견: AssetId={}, MP4={}", assetId, mp4Key);
                                }
                            } catch (Exception e) {
                                log.warn("원본 MP4 파일 검색 실패: AssetId={}, Prefix={}, Error={}", assetId, mp4Prefix, e.getMessage());
                            }
                            
                            // 새 Asset 생성 (ID는 자동 생성)
                            Asset newAsset = Asset.builder()
                                    .user(user)
                                    .mode("video")
                                    .category(category)
                                    .prompt("Restored from HLS")
                                    .title("Restored Video")
                                    .description("Restored from S3 HLS file")
                                    .originalFileUrl(mp4Url)
                                    .s3FileUrl(mp4Url)
                                    .fileUrl(mp4Url)
                                    .hlsPlaylistUrl(hlsPlaylistUrl)
                                    .videoEncodingType("hls")
                                    .status("ready")
                                    .views(0)
                                    .likes(0)
                                    .isPublic(false)
                                    .isFavorite(false)
                                    .createdAt(LocalDateTime.ofInstant(object.lastModified(), ZoneId.systemDefault()))
                                    .build();
                            
                            Asset savedAsset = assetRepository.save(newAsset);
                            syncedCount++;
                            log.info("HLS로부터 새로운 Video Asset 생성 완료. Generated AssetId: {}, Requested AssetId: {}, HlsPlaylistUrl: {}", 
                                    savedAsset.getId(), assetId, hlsPlaylistUrl);
                        } else {
                            log.warn("Asset exists but is not a video. AssetId: {}, Mode: {}", assetId, videoAsset.getMode());
                        }
                    } catch (Exception e) {
                        log.error("Error syncing HLS master playlist: {}", key, e);
                        errorCount++;
                    }
                    continue; // HLS 마스터 플레이리스트는 처리했으므로 다음으로
                }
                
                // HLS 세그먼트 파일과 썸네일은 건너뛰기 (마스터 플레이리스트만 처리)
                if (key.contains("/hls/") || key.contains("/thumbnails/")) {
                    skippedCount++;
                    continue;
                }
                
                // 이미지 패턴: users/{userId}/image/general/{filename}
                Pattern imagePattern = Pattern.compile("users/(\\d+)/image/([^/]+)/(.+)");
                Matcher imageMatcher = imagePattern.matcher(key);
                
                // 동영상 MP4 패턴 (새 경로): users/{userId}/videos/{category}/{assetId}/mp4
                Pattern videoNewPattern = Pattern.compile("users/(\\d+)/videos/([^/]+)/(\\d+)/mp4");
                Matcher videoNewMatcher = videoNewPattern.matcher(key);
                
                // 동영상 MP4 패턴 (레거시): users/{userId}/video/{category}/{filename}
                Pattern videoLegacyPattern = Pattern.compile("users/(\\d+)/video/([^/]+)/(.+)");
                Matcher videoLegacyMatcher = videoLegacyPattern.matcher(key);
                
                if (imageMatcher.find()) {
                    try {
                        Long userId = Long.parseLong(imageMatcher.group(1));
                        String category = imageMatcher.group(2); // 카테고리 정보 (사용하지 않지만 추출은 필요)
                        String filename = imageMatcher.group(3);
                        String mode = "image";

                        // 썸네일은 제외 (보통 _thumbnail.jpg 등의 접미사가 있음, 또는 원본과 매칭해야 함)
                        // 여기서는 단순하게 원본 파일만 Asset으로 복구 시도
                        // 비디오의 경우 .mp4 등, 이미지는 .png, .jpg 등
                        
                        // 파일 확장자 체크 (대소문자 무시)
                        String lowerFilename = filename.toLowerCase();
                        boolean isImage = (
                            lowerFilename.endsWith(".png") || 
                            lowerFilename.endsWith(".jpg") || 
                            lowerFilename.endsWith(".jpeg") || 
                            lowerFilename.endsWith(".webp") ||
                            lowerFilename.endsWith(".gif")
                        );

                        if (isImage) {
                            log.debug("처리 중: Key={}, Mode={}, Filename={}", key, mode, filename);
                            // CloudFront URL로 생성 (이미 getFileUrl이 CloudFront URL 반환)
                            String fileUrl = s3Service.getFileUrl(key);
                            
                            // 사용자 찾기 (없으면 건너뜀)
                            User user = userRepository.findById(userId).orElse(null);
                            if (user == null) {
                                log.warn("User not found for userId: {}, skipping key: {}", userId, key);
                                continue; 
                            }

                            if (isImage) {
                                // DB에 이미 존재하는지 확인 (모든 URL 필드 확인: s3FileUrl, fileUrl, originalFileUrl)
                                List<Asset> existingAssets = assetRepository.findByS3FileUrl(fileUrl);
                                if (existingAssets.isEmpty()) {
                                    existingAssets = assetRepository.findByFileUrl(fileUrl);
                                }
                                if (existingAssets.isEmpty()) {
                                    existingAssets = assetRepository.findByOriginalFileUrl(fileUrl);
                                }
                                
                                if (existingAssets.isEmpty()) {
                                    // 새로 생성
                                    Asset asset = Asset.builder()
                                            .user(user)
                                            .mode(mode)
                                            .prompt("Recovered from S3") // 프롬프트 정보는 S3 키에 없으므로 임시 값
                                            .modelId("unknown")
                                            .fileUrl(fileUrl)
                                            .s3FileUrl(fileUrl)
                                            .createdAt(LocalDateTime.ofInstant(object.lastModified(), ZoneId.systemDefault()))
                                            .isFavorite(false)
                                            .build();
                                    assetRepository.save(asset);
                                    syncedCount++;
                                    log.info("Created new asset from S3. Key: {}, FileUrl: {}", key, fileUrl);
                                } else {
                                    // 기존 데이터가 있으면 s3FileUrl 업데이트
                                    Asset existingAsset = existingAssets.get(0);
                                    boolean needsUpdate = false;
                                    
                                    if (existingAsset.getS3FileUrl() == null || !existingAsset.getS3FileUrl().equals(fileUrl)) {
                                        existingAsset.setS3FileUrl(fileUrl);
                                        needsUpdate = true;
                                    }
                                    if (existingAsset.getFileUrl() == null || !existingAsset.getFileUrl().equals(fileUrl)) {
                                        existingAsset.setFileUrl(fileUrl);
                                        needsUpdate = true;
                                    }
                                    // originalFileUrl도 업데이트 (비디오가 아닌 경우)
                                    if (!"video".equals(existingAsset.getMode()) && 
                                        (existingAsset.getOriginalFileUrl() == null || !existingAsset.getOriginalFileUrl().equals(fileUrl))) {
                                        existingAsset.setOriginalFileUrl(fileUrl);
                                        needsUpdate = true;
                                    }
                                    
                                    if (needsUpdate) {
                                        assetRepository.save(existingAsset);
                                        syncedCount++;
                                        log.info("Updated existing asset with S3 URL. AssetId: {}, Key: {}, FileUrl: {}", 
                                                existingAsset.getId(), key, fileUrl);
                                    }
                                }
                            }
                        }
                    } catch (Exception e) {
                        log.error("Error syncing image object: {}", key, e);
                        errorCount++;
                    }
                } else if (videoNewMatcher.find() || videoLegacyMatcher.find()) {
                    // 비디오는 별도로 처리하지 않고 건너뛰기 (이미지 동기화 후 별도로 처리)
                    skippedCount++;
                    continue;
                } else {
                    // 패턴에 맞지 않는 키는 건너뛰기
                    skippedCount++;
                    if (processedCount <= 10 || processedCount % 100 == 0) {
                        log.debug("패턴에 맞지 않는 키 건너뛰기: {}", key);
                    }
                }
            }
            
            // 이미지 동기화 완료 후 비디오 동기화 수행
            log.info("이미지 동기화 완료. 이제 비디오 동기화를 시작합니다...");
            int videoRestoredCount = 0;
            int videoUpdatedCount = 0;
            int videoErrorCount = 0;
            
            // S3의 videos 폴더 스캔 (이미 가져온 objects 재사용)
            List<S3Object> videoObjects = objects; // 이미 가져온 객체 재사용
            
            log.info("비디오 동기화: S3에서 총 {}개의 객체를 찾았습니다.", videoObjects.size());
            int videoMatchedCount = 0;
            int videoSkippedCount = 0;
            
            // 디버깅: videos 또는 video 경로를 가진 파일들 확인
            List<String> videoKeys = new ArrayList<>();
            for (S3Object obj : videoObjects) {
                String key = obj.key();
                if ((key.contains("/videos/") || key.contains("/video/")) && !key.endsWith("/")) {
                    videoKeys.add(key);
                }
            }
            log.info("비디오 동기화: /videos/ 또는 /video/ 경로를 가진 파일 {}개 발견", videoKeys.size());
            if (!videoKeys.isEmpty() && videoKeys.size() <= 20) {
                log.info("비디오 파일 목록 (최대 20개): {}", videoKeys);
            } else if (videoKeys.size() > 20) {
                log.info("비디오 파일 목록 (처음 20개): {}", videoKeys.subList(0, 20));
            }
            
            for (S3Object videoObject : videoObjects) {
                String videoKey = videoObject.key();
                
                // 디렉토리는 건너뛰기
                if (videoKey.endsWith("/")) {
                    continue;
                }
                
                // 비디오 파일인지 확인: /videos/ 또는 /video/ 경로를 포함하고 mp4로 끝나는지
                boolean isVideoPath = videoKey.contains("/videos/") || videoKey.contains("/video/");
                boolean isMp4 = videoKey.endsWith("/mp4") || videoKey.endsWith(".mp4");
                
                if (!isVideoPath || !isMp4) {
                    continue;
                }
                
                // 경로 파싱: users/{userId}/videos/{category}/{assetId}/mp4
                // 또는 users/{userId}/video/{category}/{assetId}.mp4
                try {
                    String[] parts = videoKey.split("/");
                    if (parts.length < 5 || !parts[0].equals("users")) {
                        log.warn("비디오 경로 형식이 올바르지 않음: {}", videoKey);
                        videoSkippedCount++;
                        continue;
                    }
                    
                    // users/{userId}/videos/{category}/{assetId}/mp4 형식
                    Long userId = null;
                    String category = null;
                    Long assetId = null;
                    
                    try {
                        userId = Long.parseLong(parts[1]);
                        String pathType = parts[2];
                        
                        if (pathType.equals("videos") || pathType.equals("video")) {
                            category = parts[3];
                            // 마지막 부분이 "mp4"이거나 "{assetId}.mp4" 형식
                            String lastPart = parts[parts.length - 1];
                            
                            if (lastPart.equals("mp4")) {
                                // users/{userId}/videos/{category}/{assetId}/mp4
                                // assetId는 뒤에서 두 번째
                                assetId = Long.parseLong(parts[parts.length - 2]);
                            } else if (lastPart.endsWith(".mp4")) {
                                // users/{userId}/video/{category}/{assetId}.mp4 시도
                                String assetIdStr = lastPart.substring(0, lastPart.length() - 4);
                                try {
                                    assetId = Long.parseLong(assetIdStr);
                                } catch (NumberFormatException e) {
                                    // 실패 시, users/{userId}/video/{category}/{assetId}/{filename}.mp4 형식 시도
                                    // parts[4]가 assetId일 수 있음 (length가 6 이상인 경우)
                                    if (parts.length >= 6) {
                                        try {
                                            assetId = Long.parseLong(parts[4]);
                                            log.info("상위 폴더에서 Asset ID 추출 성공: {}, Key: {}", assetId, videoKey);
                                        } catch (NumberFormatException ex) {
                                            log.warn("비디오 경로에서 Asset ID 추출 실패: {}", videoKey);
                                            videoSkippedCount++;
                                            continue;
                                        }
                                    } else {
                                        log.warn("비디오 파일명에서 Asset ID 추출 실패: {}", lastPart);
                                        videoSkippedCount++;
                                        continue;
                                    }
                                }
                            } else {
                                log.warn("비디오 파일 확장자가 올바르지 않음: {}", videoKey);
                                videoSkippedCount++;
                                continue;
                            }
                        } else {
                            log.warn("비디오 경로에 videos 또는 video 폴더가 없음: {}", videoKey);
                            videoSkippedCount++;
                            continue;
                        }
                    } catch (NumberFormatException e) {
                        log.warn("비디오 경로에서 숫자 파싱 실패: {}, Error: {}", videoKey, e.getMessage());
                        videoSkippedCount++;
                        continue;
                    }
                    
                    if (userId == null || category == null || assetId == null) {
                        log.warn("비디오 경로 파싱 실패: {}", videoKey);
                        videoSkippedCount++;
                        continue;
                    }
                    
                    videoMatchedCount++;
                    log.info("비디오 파일 발견: userId={}, category={}, assetId={}, key={}", userId, category, assetId, videoKey);
                        
                        // 사용자 찾기
                        User user = userRepository.findById(userId).orElse(null);
                        if (user == null) {
                            log.warn("User not found for userId: {}, skipping key: {}", userId, videoKey);
                            videoErrorCount++;
                            continue;
                        }
                        
                        // CloudFront URL로 생성 (이미 getFileUrl이 CloudFront URL 반환)
                        String fileUrl = s3Service.getFileUrl(videoKey);
                        
                        // 기존 레코드 확인
                        Asset existingAsset = assetRepository.findById(assetId).orElse(null);
                        
                        if (existingAsset != null) {
                            // 기존 레코드가 있으면 업데이트
                            boolean needsUpdate = false;
                            
                            // file_url 업데이트
                            if (existingAsset.getFileUrl() == null || !existingAsset.getFileUrl().equals(fileUrl)) {
                                existingAsset.setFileUrl(fileUrl);
                                needsUpdate = true;
                            }
                            
                            // s3_file_url 업데이트
                            if (existingAsset.getS3FileUrl() == null || !existingAsset.getS3FileUrl().equals(fileUrl)) {
                                existingAsset.setS3FileUrl(fileUrl);
                                needsUpdate = true;
                            }
                            
                            // original_file_url 업데이트
                            if (existingAsset.getOriginalFileUrl() == null || !existingAsset.getOriginalFileUrl().equals(fileUrl)) {
                                existingAsset.setOriginalFileUrl(fileUrl);
                                needsUpdate = true;
                            }
                            
                            // category 업데이트
                            if (existingAsset.getCategory() == null || !existingAsset.getCategory().equals(category)) {
                                existingAsset.setCategory(category);
                                needsUpdate = true;
                            }
                            
                            // mode 확인
                            if (!"video".equals(existingAsset.getMode())) {
                                existingAsset.setMode("video");
                                needsUpdate = true;
                            }
                            
                            // assets 경로에 HLS와 썸네일이 있는지 확인
                            String hlsKey = String.format("users/%d/assets/%s/%d/hls/master.m3u8", userId, category, assetId);
                            String thumbnailKey = String.format("users/%d/assets/%s/%d/thumbnails/%d.jpg", userId, category, assetId, assetId);
                            
                            boolean hlsExists = s3Service.fileExists(hlsKey);
                            boolean thumbnailExists = s3Service.fileExists(thumbnailKey);
                            
                            if (hlsExists && thumbnailExists) {
                                if (!"ready".equals(existingAsset.getStatus())) {
                                    existingAsset.setStatus("ready");
                                    needsUpdate = true;
                                }
                                if (!"hls".equals(existingAsset.getVideoEncodingType())) {
                                    existingAsset.setVideoEncodingType("hls");
                                    needsUpdate = true;
                                }
                                String hlsUrl = s3Service.getFileUrl(hlsKey);
                                if (existingAsset.getHlsPlaylistUrl() == null || !existingAsset.getHlsPlaylistUrl().equals(hlsUrl)) {
                                    existingAsset.setHlsPlaylistUrl(hlsUrl);
                                    needsUpdate = true;
                                }
                                String thumbUrl = s3Service.getFileUrl(thumbnailKey);
                                if (existingAsset.getS3ThumbnailUrl() == null || !existingAsset.getS3ThumbnailUrl().equals(thumbUrl)) {
                                    existingAsset.setS3ThumbnailUrl(thumbUrl);
                                    needsUpdate = true;
                                }
                            }
                            
                            if (needsUpdate) {
                                assetRepository.save(existingAsset);
                                videoUpdatedCount++;
                                syncedCount++;
                                log.info("✅ Updated video asset. AssetId: {}, Key: {}, FileUrl: {}", assetId, videoKey, fileUrl);
                            } else {
                                log.debug("Video asset already up to date. AssetId: {}, Key: {}", assetId, videoKey);
                            }
                        } else {
                            // 기존 레코드가 없으면 새로 생성
                            Asset videoAsset = Asset.builder()
                                    .user(user)
                                    .mode("video")
                                    .category(category)
                                    .prompt("Restored Video")
                                    .title("Restored Video")
                                    .description("Restored from S3")
                                    .status("ready")
                                    .originalFileUrl(fileUrl)
                                    .s3FileUrl(fileUrl)
                                    .fileUrl(fileUrl)
                                    .videoEncodingType("original")
                                    .views(0)
                                    .likes(0)
                                    .isPublic(false)
                                    .isFavorite(false)
                                    .createdAt(LocalDateTime.ofInstant(videoObject.lastModified(), ZoneId.systemDefault()))
                                    .build();
                            
                            // assets 경로에 HLS와 썸네일이 있는지 확인
                            String hlsKey = String.format("users/%d/assets/%s/%d/hls/master.m3u8", userId, category, assetId);
                            String thumbnailKey = String.format("users/%d/assets/%s/%d/thumbnails/%d.jpg", userId, category, assetId, assetId);
                            
                            boolean hlsExists = s3Service.fileExists(hlsKey);
                            boolean thumbnailExists = s3Service.fileExists(thumbnailKey);
                            
                            if (hlsExists && thumbnailExists) {
                                videoAsset.setStatus("ready");
                                videoAsset.setVideoEncodingType("hls");
                                videoAsset.setHlsPlaylistUrl(s3Service.getFileUrl(hlsKey));
                                String thumbUrl = s3Service.getFileUrl(thumbnailKey);
                                videoAsset.setS3ThumbnailUrl(thumbUrl);
                            }
                            
                            Asset savedAsset = assetRepository.save(videoAsset);
                            videoRestoredCount++;
                            syncedCount++;
                            log.info("✅ Restored video asset. AssetId: {}, Key: {}, FileUrl: {}", savedAsset.getId(), videoKey, fileUrl);
                        }
                } catch (Exception e) {
                    log.error("비디오 파일 처리 중 오류 발생: {}, Error: {}", videoKey, e.getMessage(), e);
                    videoSkippedCount++;
                    videoErrorCount++;
                    errorCount++;
                }
            }
            
            log.info("비디오 동기화 완료: 총 객체: {}, 매칭된 비디오: {}, 건너뛴 비디오: {}, 복원: {}, 업데이트: {}, 오류: {}", 
                    videoObjects.size(), videoMatchedCount, videoSkippedCount, videoRestoredCount, videoUpdatedCount, videoErrorCount);
            
            log.info("S3 동기화 완료. 처리됨: {}, 동기화: {}, 오류: {}, 건너뜀: {}, 비디오 복원: {}, 비디오 업데이트: {}, 비디오 오류: {}", 
                    processedCount, syncedCount, errorCount, skippedCount, videoRestoredCount, videoUpdatedCount, videoErrorCount);

            Map<String, Object> response = new HashMap<>();
            response.put("success", true);
            response.put("totalObjects", objects.size());
            response.put("processedCount", processedCount);
            response.put("syncedCount", syncedCount);
            response.put("errorCount", errorCount);
            response.put("skippedCount", skippedCount);
            response.put("videoRestoredCount", videoRestoredCount);
            response.put("videoUpdatedCount", videoUpdatedCount);
            response.put("videoErrorCount", videoErrorCount);
            
            // 경고 메시지가 있으면 포함
            if (errorMessage != null) {
                response.put("warning", errorMessage);
            }
            
            return ResponseEntity.ok(response);

        } catch (Exception e) {
            log.error("Failed to sync assets", e);
            Map<String, Object> errorResponse = new HashMap<>();
            errorResponse.put("success", false);
            errorResponse.put("error", "동기화 처리 중 예상치 못한 오류가 발생했습니다: " + e.getMessage());
            errorResponse.put("totalObjects", 0);
            errorResponse.put("processedCount", 0);
            errorResponse.put("syncedCount", 0);
            errorResponse.put("errorCount", 0);
            errorResponse.put("skippedCount", 0);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(errorResponse);
        }
    }

    /**
     * 스토리지 사용량 계산
     */
    private long calculateStorageUsage() {
        try {
            Path uploadDir = Paths.get("uploads/");
            if (Files.exists(uploadDir)) {
                return Files.walk(uploadDir)
                        .filter(Files::isRegularFile)
                        .mapToLong(p -> {
                            try {
                                return Files.size(p);
                            } catch (Exception e) {
                                return 0;
                            }
                        })
                        .sum();
            }
            return 0;
        } catch (Exception e) {
            log.error("Failed to calculate storage usage", e);
            return 0;
        }
    }

    /**
     * 오늘 생성된 중복 이미지 삭제 (동일한 프롬프트의 이미지 중 첫 번째 것만 유지)
     * 동영상은 제외하고 이미지만 삭제
     */
    @PreAuthorize("hasRole('ADMIN')")
    @DeleteMapping("/cleanup-duplicate-images")
    public ResponseEntity<Map<String, Object>> cleanupDuplicateImages() {
        try {
            log.info("중복 이미지 삭제 시작...");
            
            // 오늘 날짜의 시작과 끝 시간 계산
            LocalDateTime todayStart = LocalDateTime.now().withHour(0).withMinute(0).withSecond(0).withNano(0);
            LocalDateTime todayEnd = LocalDateTime.now().withHour(23).withMinute(59).withSecond(59).withNano(999999999);
            
            // 오늘 생성된 이미지만 조회 (동영상 제외)
            List<Asset> todayImages = assetRepository.findAll().stream()
                    .filter(asset -> "image".equals(asset.getMode()))
                    .filter(asset -> asset.getCreatedAt() != null)
                    .filter(asset -> !asset.getCreatedAt().isBefore(todayStart) && !asset.getCreatedAt().isAfter(todayEnd))
                    .sorted((a1, a2) -> a1.getCreatedAt().compareTo(a2.getCreatedAt())) // 생성 시간 순으로 정렬
                    .collect(java.util.stream.Collectors.toList());
            
            log.info("오늘 생성된 이미지 수: {}", todayImages.size());
            
            // 프롬프트별로 그룹화
            Map<String, List<Asset>> promptGroups = todayImages.stream()
                    .collect(java.util.stream.Collectors.groupingBy(Asset::getPrompt));
            
            int totalDeleted = 0;
            int totalS3Deleted = 0;
            List<Long> deletedAssetIds = new ArrayList<>();
            
            // 각 프롬프트 그룹에서 첫 번째 것만 유지하고 나머지 삭제
            for (Map.Entry<String, List<Asset>> entry : promptGroups.entrySet()) {
                List<Asset> assets = entry.getValue();
                
                // 2개 이상인 경우에만 삭제 (첫 번째 것만 유지)
                if (assets.size() > 1) {
                    log.info("프롬프트 '{}'에 대해 {}개의 중복 이미지 발견. 첫 번째 것만 유지하고 나머지 삭제.", 
                            entry.getKey().substring(0, Math.min(50, entry.getKey().length())), assets.size());
                    
                    // 첫 번째 것 제외하고 나머지 삭제
                    for (int i = 1; i < assets.size(); i++) {
                        Asset asset = assets.get(i);
                        
                        try {
                            // S3 파일 삭제
                            if (asset.getS3FileUrl() != null && 
                                s3Service.isS3OrCloudFrontUrl(asset.getS3FileUrl())) {
                                try {
                                    s3Service.deleteFile(asset.getS3FileUrl());
                                    totalS3Deleted++;
                                    log.info("S3 파일 삭제 완료: {}", asset.getS3FileUrl());
                                } catch (Exception e) {
                                    log.warn("S3 파일 삭제 실패 (계속 진행): {}", asset.getS3FileUrl(), e);
                                }
                            }
                            
                            // 썸네일도 삭제 (다른 경우)
                            if (asset.getS3ThumbnailUrl() != null && 
                                !asset.getS3ThumbnailUrl().equals(asset.getS3FileUrl()) &&
                                s3Service.isS3OrCloudFrontUrl(asset.getS3ThumbnailUrl())) {
                                try {
                                    s3Service.deleteFile(asset.getS3ThumbnailUrl());
                                    totalS3Deleted++;
                                    log.info("S3 썸네일 삭제 완료: {}", asset.getS3ThumbnailUrl());
                                } catch (Exception e) {
                                    log.warn("S3 썸네일 삭제 실패 (계속 진행): {}", asset.getS3ThumbnailUrl(), e);
                                }
                            }
                            
                            // DB에서 삭제
                            deletedAssetIds.add(asset.getId());
                            assetRepository.delete(asset);
                            totalDeleted++;
                            
                        } catch (Exception e) {
                            log.error("에셋 삭제 중 에러 발생. AssetId: {}", asset.getId(), e);
                        }
                    }
                }
            }
            
            Map<String, Object> response = new HashMap<>();
            response.put("success", true);
            response.put("totalChecked", todayImages.size());
            response.put("totalDeleted", totalDeleted);
            response.put("totalS3Deleted", totalS3Deleted);
            response.put("deletedAssetIds", deletedAssetIds);
            response.put("message", String.format("중복 이미지 삭제 완료. 총 %d개 삭제됨 (S3 파일 %d개 포함)", totalDeleted, totalS3Deleted));
            
            log.info("중복 이미지 삭제 완료. 총 {}개 삭제됨 (S3 파일 {}개 포함)", totalDeleted, totalS3Deleted);
            
            return ResponseEntity.ok(response);
            
        } catch (Exception e) {
            log.error("중복 이미지 삭제 중 에러 발생", e);
            Map<String, Object> errorResponse = new HashMap<>();
            errorResponse.put("success", false);
            errorResponse.put("error", e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(errorResponse);
        }
    }

    /**
     * 전체 기간의 중복 이미지 삭제 (프롬프트 유사도 및 생성시간 기반)
     * 동영상은 제외하고 이미지만 삭제
     */
    @PreAuthorize("hasRole('ADMIN')")
    @DeleteMapping("/cleanup-all-duplicate-images")
    public ResponseEntity<Map<String, Object>> cleanupAllDuplicateImages() {
        try {
            log.info("전체 기간 중복 이미지 삭제 시작...");
            
            // 전체 이미지 조회 (동영상 제외)
            List<Asset> allImages = assetRepository.findAll().stream()
                    .filter(asset -> "image".equals(asset.getMode()))
                    .filter(asset -> asset.getCreatedAt() != null)
                    .filter(asset -> asset.getPrompt() != null && !asset.getPrompt().trim().isEmpty())
                    .sorted((a1, a2) -> a1.getCreatedAt().compareTo(a2.getCreatedAt())) // 생성 시간 순으로 정렬
                    .collect(java.util.stream.Collectors.toList());
            
            log.info("전체 이미지 수: {}", allImages.size());
            
            int totalDeleted = 0;
            int totalS3Deleted = 0;
            List<Long> deletedAssetIds = new ArrayList<>();
            List<String> duplicateGroups = new ArrayList<>();
            
            // 이미 처리된 Asset ID 추적 (중복 제거)
            java.util.Set<Long> processedIds = new java.util.HashSet<>();
            
            // 각 이미지에 대해 중복 체크
            for (int i = 0; i < allImages.size(); i++) {
                Asset asset1 = allImages.get(i);
                
                // 이미 삭제된 항목은 건너뛰기
                if (processedIds.contains(asset1.getId())) {
                    continue;
                }
                
                String normalizedPrompt1 = normalizePrompt(asset1.getPrompt());
                List<Asset> duplicates = new ArrayList<>();
                
                // 나머지 이미지들과 비교
                for (int j = i + 1; j < allImages.size(); j++) {
                    Asset asset2 = allImages.get(j);
                    
                    // 이미 삭제된 항목은 건너뛰기
                    if (processedIds.contains(asset2.getId())) {
                        continue;
                    }
                    
                    String normalizedPrompt2 = normalizePrompt(asset2.getPrompt());
                    
                    // 프롬프트 유사도 체크 (정규화된 프롬프트가 동일하거나 매우 유사한 경우)
                    boolean promptSimilar = normalizedPrompt1.equals(normalizedPrompt2) || 
                                          calculateSimilarity(normalizedPrompt1, normalizedPrompt2) >= 0.95;
                    
                    // 생성시간 차이 계산 (분 단위)
                    long minutesDiff = Math.abs(ChronoUnit.MINUTES.between(asset1.getCreatedAt(), asset2.getCreatedAt()));
                    
                    // 중복 조건: 프롬프트 유사도 95% 이상 AND 생성시간 차이 5분 이내
                    if (promptSimilar && minutesDiff <= 5) {
                        duplicates.add(asset2);
                        processedIds.add(asset2.getId());
                    }
                }
                
                // 중복이 발견된 경우 첫 번째 것만 유지하고 나머지 삭제
                if (!duplicates.isEmpty()) {
                    duplicateGroups.add(String.format("프롬프트 '%s' (생성시간: %s): %d개 중복 발견", 
                            asset1.getPrompt().substring(0, Math.min(50, asset1.getPrompt().length())),
                            asset1.getCreatedAt(),
                            duplicates.size() + 1));
                    
                    for (Asset duplicate : duplicates) {
                        try {
                            // S3 파일 삭제
                            if (duplicate.getS3FileUrl() != null && 
                                s3Service.isS3OrCloudFrontUrl(duplicate.getS3FileUrl())) {
                                try {
                                    s3Service.deleteFile(duplicate.getS3FileUrl());
                                    totalS3Deleted++;
                                    log.info("S3 파일 삭제 완료: {}", duplicate.getS3FileUrl());
                                } catch (Exception e) {
                                    log.warn("S3 파일 삭제 실패 (계속 진행): {}", duplicate.getS3FileUrl(), e);
                                }
                            }
                            
                            // 썸네일도 삭제 (다른 경우)
                            if (duplicate.getS3ThumbnailUrl() != null && 
                                !duplicate.getS3ThumbnailUrl().equals(duplicate.getS3FileUrl()) &&
                                s3Service.isS3OrCloudFrontUrl(duplicate.getS3ThumbnailUrl())) {
                                try {
                                    s3Service.deleteFile(duplicate.getS3ThumbnailUrl());
                                    totalS3Deleted++;
                                    log.info("S3 썸네일 삭제 완료: {}", duplicate.getS3ThumbnailUrl());
                                } catch (Exception e) {
                                    log.warn("S3 썸네일 삭제 실패 (계속 진행): {}", duplicate.getS3ThumbnailUrl(), e);
                                }
                            }
                            
                            // DB에서 삭제
                            deletedAssetIds.add(duplicate.getId());
                            assetRepository.delete(duplicate);
                            totalDeleted++;
                            
                        } catch (Exception e) {
                            log.error("에셋 삭제 중 에러 발생. AssetId: {}", duplicate.getId(), e);
                        }
                    }
                }
            }
            
            Map<String, Object> response = new HashMap<>();
            response.put("success", true);
            response.put("totalChecked", allImages.size());
            response.put("totalDeleted", totalDeleted);
            response.put("totalS3Deleted", totalS3Deleted);
            response.put("deletedAssetIds", deletedAssetIds);
            response.put("duplicateGroups", duplicateGroups);
            response.put("message", String.format("중복 이미지 삭제 완료. 총 %d개 삭제됨 (S3 파일 %d개 포함)", totalDeleted, totalS3Deleted));
            
            log.info("전체 기간 중복 이미지 삭제 완료. 총 {}개 삭제됨 (S3 파일 {}개 포함)", totalDeleted, totalS3Deleted);
            
            return ResponseEntity.ok(response);
            
        } catch (Exception e) {
            log.error("전체 기간 중복 이미지 삭제 중 에러 발생", e);
            Map<String, Object> errorResponse = new HashMap<>();
            errorResponse.put("success", false);
            errorResponse.put("error", e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(errorResponse);
        }
    }
    
    /**
     * 프롬프트 정규화 (공백 제거, 소문자 변환, 특수문자 정리)
     */
    private String normalizePrompt(String prompt) {
        if (prompt == null) {
            return "";
        }
        return prompt.trim()
                .toLowerCase()
                .replaceAll("\\s+", " ") // 여러 공백을 하나로
                .replaceAll("[^a-z0-9가-힣\\s]", ""); // 영문, 숫자, 한글, 공백만 유지
    }
    
    /**
     * 두 문자열의 유사도 계산 (Jaccard 유사도 기반)
     * 0.0 ~ 1.0 사이의 값 반환 (1.0이 완전히 동일)
     */
    private double calculateSimilarity(String str1, String str2) {
        if (str1 == null || str2 == null) {
            return 0.0;
        }
        if (str1.equals(str2)) {
            return 1.0;
        }
        
        // 단어 집합으로 변환
        java.util.Set<String> words1 = new java.util.HashSet<>(java.util.Arrays.asList(str1.split("\\s+")));
        java.util.Set<String> words2 = new java.util.HashSet<>(java.util.Arrays.asList(str2.split("\\s+")));
        
        // 교집합 크기
        java.util.Set<String> intersection = new java.util.HashSet<>(words1);
        intersection.retainAll(words2);
        
        // 합집합 크기
        java.util.Set<String> union = new java.util.HashSet<>(words1);
        union.addAll(words2);
        
        if (union.isEmpty()) {
            return 0.0;
        }
        
        // Jaccard 유사도
        return (double) intersection.size() / union.size();
    }

    /**
     * S3에 저장된 HLS 파일 목록 조회 (디버깅용)
     */
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/hls-files")
    public ResponseEntity<Map<String, Object>> listHlsFiles() {
        try {
            log.info("S3 HLS 파일 목록 조회 시작...");
            
            // users/ 폴더 아래 모든 HLS 관련 파일 조회
            List<S3Object> allObjects = s3Service.listObjects("users/");
            
            // HLS 관련 파일만 필터링 (master.m3u8, playlist.m3u8, .ts 파일)
            List<Map<String, Object>> hlsFiles = new ArrayList<>();
            Map<String, Integer> masterPlaylistCount = new HashMap<>();
            
            for (S3Object object : allObjects) {
                String key = object.key();
                if (key.contains("/hls/") && (key.endsWith(".m3u8") || key.endsWith(".ts"))) {
                    Map<String, Object> fileInfo = new HashMap<>();
                    fileInfo.put("key", key);
                    fileInfo.put("size", object.size());
                    fileInfo.put("lastModified", object.lastModified());
                    
                    // master.m3u8 파일인 경우 카운트
                    if (key.endsWith("master.m3u8")) {
                        // assetId 추출 (users/{userId}/video/{category}/hls/{assetId}/master.m3u8)
                        String[] parts = key.split("/");
                        if (parts.length >= 5) {
                            String assetIdPart = parts[parts.length - 2]; // hls 다음 부분
                            try {
                                Long assetId = Long.parseLong(assetIdPart);
                                masterPlaylistCount.put(assetIdPart, masterPlaylistCount.getOrDefault(assetIdPart, 0) + 1);
                                fileInfo.put("assetId", assetId);
                            } catch (NumberFormatException e) {
                                // assetId가 숫자가 아닌 경우 (예: quality 이름)
                            }
                        }
                    }
                    
                    hlsFiles.add(fileInfo);
                }
            }
            
            Map<String, Object> response = new HashMap<>();
            response.put("success", true);
            response.put("totalHlsFiles", hlsFiles.size());
            response.put("masterPlaylistCount", masterPlaylistCount.size());
            response.put("masterPlaylistDetails", masterPlaylistCount);
            response.put("files", hlsFiles);
            response.put("message", String.format("총 %d개의 HLS 파일 발견, %d개의 고유한 master.m3u8 파일", 
                    hlsFiles.size(), masterPlaylistCount.size()));
            
            log.info("S3 HLS 파일 목록 조회 완료. 총 {}개 파일, {}개의 master.m3u8", 
                    hlsFiles.size(), masterPlaylistCount.size());
            
            return ResponseEntity.ok(response);
            
        } catch (Exception e) {
            log.error("S3 HLS 파일 목록 조회 중 에러 발생", e);
            Map<String, Object> errorResponse = new HashMap<>();
            errorResponse.put("success", false);
            errorResponse.put("error", e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(errorResponse);
        }
    }

    /**
     * 같은 생성 시간(분 단위)의 이미지 중 첫 번째 1개만 남기고 나머지 삭제 (S3 및 DB)
     * 프롬프트와 관계없이 생성 시간(분)만 체크
     */
    @PreAuthorize("hasRole('ADMIN')")
    @DeleteMapping("/cleanup-duplicate-images-5seconds")
    public ResponseEntity<Map<String, Object>> cleanupDuplicateImagesSameMinute() {
        try {
            log.info("같은 생성 시간(분 단위)의 중복 이미지 삭제 시작...");
            
            // 전체 이미지 조회 (동영상 제외)
            List<Asset> allImages = assetRepository.findAll().stream()
                    .filter(asset -> "image".equals(asset.getMode()))
                    .filter(asset -> asset.getCreatedAt() != null)
                    .sorted((a1, a2) -> a1.getCreatedAt().compareTo(a2.getCreatedAt())) // 생성 시간 순으로 정렬
                    .collect(java.util.stream.Collectors.toList());
            
            log.info("전체 이미지 수: {}", allImages.size());
            
            int totalDeleted = 0;
            int totalS3Deleted = 0;
            List<Long> deletedAssetIds = new ArrayList<>();
            List<String> duplicateGroups = new ArrayList<>();
            
            // 날짜 포맷터 (분 단위까지만)
            DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
            
            // 생성 시간(분 단위)별로 그룹화
            Map<String, List<Asset>> timeGroups = allImages.stream()
                    .collect(java.util.stream.Collectors.groupingBy(asset -> {
                        return asset.getCreatedAt().format(formatter);
                    }));
            
            log.info("생성 시간 그룹 수: {}", timeGroups.size());
            
            // 그룹별 통계 수집
            int groupsWithMultipleImages = 0;
            int totalImagesInGroups = 0;
            int groupsWithDuplicates = 0;
            
            // 각 시간 그룹에서 첫 번째 것만 유지하고 나머지 삭제
            for (Map.Entry<String, List<Asset>> entry : timeGroups.entrySet()) {
                List<Asset> assets = entry.getValue();
                
                // 2개 이상인 경우에만 처리
                if (assets.size() > 1) {
                    groupsWithMultipleImages++;
                    totalImagesInGroups += assets.size();
                    
                    // 생성시간 순으로 정렬 (이미 정렬되어 있지만 확실히)
                    assets.sort((a1, a2) -> a1.getCreatedAt().compareTo(a2.getCreatedAt()));
                    
                    // 첫 번째 이미지만 남기고 나머지 모두 삭제
                    Asset firstAsset = assets.get(0);
                    List<Asset> duplicatesToDelete = assets.subList(1, assets.size());
                    
                    groupsWithDuplicates++;
                    
                    log.info("생성 시간 그룹 '{}' 처리 중: 총 {}개 이미지, 첫 번째 이미지 AssetId: {}, 생성시간: {}, 삭제 대상: {}개", 
                            entry.getKey(),
                            assets.size(),
                            firstAsset.getId(), 
                            firstAsset.getCreatedAt(),
                            duplicatesToDelete.size());
                    
                    duplicateGroups.add(String.format("생성시간 %s: %d개 중 첫 번째만 유지, %d개 삭제", 
                            entry.getKey(),
                            assets.size(),
                            duplicatesToDelete.size()));
                    
                    for (Asset duplicate : duplicatesToDelete) {
                        try {
                            // S3 파일 삭제
                            if (duplicate.getS3FileUrl() != null && 
                                s3Service.isS3OrCloudFrontUrl(duplicate.getS3FileUrl())) {
                                try {
                                    s3Service.deleteFile(duplicate.getS3FileUrl());
                                    totalS3Deleted++;
                                } catch (Exception e) {
                                    log.warn("S3 파일 삭제 실패 (계속 진행): {}", duplicate.getS3FileUrl(), e);
                                }
                            }
                            
                            // fileUrl도 S3 URL인 경우 삭제
                            if (duplicate.getFileUrl() != null && 
                                !duplicate.getFileUrl().equals(duplicate.getS3FileUrl()) &&
                                s3Service.isS3OrCloudFrontUrl(duplicate.getFileUrl())) {
                                try {
                                    s3Service.deleteFile(duplicate.getFileUrl());
                                    totalS3Deleted++;
                                } catch (Exception e) {
                                    log.warn("S3 파일 삭제 실패 (fileUrl, 계속 진행): {}", duplicate.getFileUrl(), e);
                                }
                            }
                            
                            // 썸네일도 삭제 (다른 경우)
                            if (duplicate.getS3ThumbnailUrl() != null && 
                                !duplicate.getS3ThumbnailUrl().equals(duplicate.getS3FileUrl()) &&
                                !duplicate.getS3ThumbnailUrl().equals(duplicate.getFileUrl()) &&
                                s3Service.isS3OrCloudFrontUrl(duplicate.getS3ThumbnailUrl())) {
                                try {
                                    s3Service.deleteFile(duplicate.getS3ThumbnailUrl());
                                    totalS3Deleted++;
                                } catch (Exception e) {
                                    log.warn("S3 썸네일 삭제 실패 (계속 진행): {}", duplicate.getS3ThumbnailUrl(), e);
                                }
                            }
                            
                            // DB에서 삭제
                            deletedAssetIds.add(duplicate.getId());
                            assetRepository.delete(duplicate);
                            totalDeleted++;
                            
                            log.info("이미지 삭제 완료: AssetId: {}, 생성시간: {}", duplicate.getId(), duplicate.getCreatedAt());
                            
                        } catch (Exception e) {
                            log.error("에셋 삭제 중 에러 발생. AssetId: {}", duplicate.getId(), e);
                        }
                    }
                }
            }
            
            log.info("통계: 총 {}개 그룹, {}개 그룹이 2개 이상 이미지 보유, 총 {}개 이미지가 그룹에 속함, {}개 그룹에서 삭제 발생", 
                    timeGroups.size(), groupsWithMultipleImages, totalImagesInGroups, groupsWithDuplicates);
            
            Map<String, Object> response = new HashMap<>();
            response.put("success", true);
            response.put("totalChecked", allImages.size());
            response.put("totalGroups", timeGroups.size());
            response.put("groupsWithMultipleImages", groupsWithMultipleImages);
            response.put("groupsWithDuplicates", groupsWithDuplicates);
            response.put("totalDeleted", totalDeleted);
            response.put("totalS3Deleted", totalS3Deleted);
            response.put("deletedAssetIds", deletedAssetIds);
            response.put("duplicateGroups", duplicateGroups);
            response.put("message", String.format("같은 생성 시간(분 단위)의 중복 이미지 삭제 완료. 총 %d개 그룹 중 %d개 그룹이 2개 이상, %d개 그룹에서 중복 발견, 총 %d개 삭제됨 (S3 파일 %d개 포함)", 
                    timeGroups.size(), groupsWithMultipleImages, groupsWithDuplicates, totalDeleted, totalS3Deleted));
            
            return ResponseEntity.ok(response);
            
        } catch (Exception e) {
            log.error("같은 생성 시간(분 단위)의 중복 이미지 삭제 중 에러 발생", e);
            Map<String, Object> errorResponse = new HashMap<>();
            errorResponse.put("success", false);
            errorResponse.put("error", e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(errorResponse);
        }
    }

    /**
     * 같은 생성 시간(분 단위)의 동영상 중 첫 번째 1개만 남기고 나머지 삭제 (S3 MP4, HLS, 썸네일 및 DB)
     */
    @PreAuthorize("hasRole('ADMIN')")
    @DeleteMapping("/cleanup-duplicate-videos-5seconds")
    public ResponseEntity<Map<String, Object>> cleanupDuplicateVideosSameMinute() {
        try {
            log.info("같은 생성 시간(분 단위)의 중복 동영상 삭제 시작...");
            
            List<Asset> allVideos = assetRepository.findAll().stream()
                    .filter(asset -> "video".equals(asset.getMode()))
                    .filter(asset -> asset.getCreatedAt() != null)
                    .sorted((a1, a2) -> a1.getCreatedAt().compareTo(a2.getCreatedAt()))
                    .collect(java.util.stream.Collectors.toList());
            
            log.info("전체 동영상 수: {}", allVideos.size());
            
            int totalDeleted = 0;
            int totalS3Deleted = 0;
            List<Long> deletedAssetIds = new ArrayList<>();
            
            DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
            
            Map<String, List<Asset>> timeGroups = allVideos.stream()
                    .collect(java.util.stream.Collectors.groupingBy(asset -> {
                        return asset.getCreatedAt().format(formatter);
                    }));
            
            for (Map.Entry<String, List<Asset>> entry : timeGroups.entrySet()) {
                List<Asset> assets = entry.getValue();
                
                if (assets.size() > 1) {
                    assets.sort((a1, a2) -> a1.getCreatedAt().compareTo(a2.getCreatedAt()));
                    
                    // 첫 번째 유지, 나머지 삭제
                    List<Asset> duplicatesToDelete = assets.subList(1, assets.size());
                    
                    for (Asset duplicate : duplicatesToDelete) {
                        try {
                            // 1. MP4 파일 삭제 (s3FileUrl)
                            if (duplicate.getS3FileUrl() != null && s3Service.isS3OrCloudFrontUrl(duplicate.getS3FileUrl())) {
                                try {
                                    s3Service.deleteFile(duplicate.getS3FileUrl());
                                    totalS3Deleted++;
                                } catch (Exception e) {
                                    log.warn("S3 MP4 삭제 실패: {}", duplicate.getS3FileUrl(), e);
                                }
                            }
                            
                            // 2. 썸네일 삭제
                            if (duplicate.getS3ThumbnailUrl() != null && s3Service.isS3OrCloudFrontUrl(duplicate.getS3ThumbnailUrl())) {
                                try {
                                    s3Service.deleteFile(duplicate.getS3ThumbnailUrl());
                                    totalS3Deleted++;
                                } catch (Exception e) {
                                    log.warn("S3 썸네일 삭제 실패: {}", duplicate.getS3ThumbnailUrl(), e);
                                }
                            }
                            
                            // 3. HLS 폴더 삭제 (users/{userId}/video/{category}/hls/{assetId}/)
                            // hlsPlaylistUrl에서 유추하거나 Asset ID로 구성
                            try {
                                // URL 구조: .../users/1/video/general/hls/123/master.m3u8
                                if (duplicate.getUser() != null) {
                                    String prefix = String.format("users/%d/video/general/hls/%d/", 
                                            duplicate.getUser().getId(), duplicate.getId());
                                    s3Service.deleteDirectory(prefix);
                                    totalS3Deleted++; // 폴더(여러 파일)를 하나로 카운트
                                }
                            } catch (Exception e) {
                                log.warn("S3 HLS 폴더 삭제 실패: AssetId {}", duplicate.getId(), e);
                            }
                            
                            // DB 삭제
                            deletedAssetIds.add(duplicate.getId());
                            assetRepository.delete(duplicate);
                            totalDeleted++;
                            
                            log.info("동영상 삭제 완료: AssetId: {}, 생성시간: {}", duplicate.getId(), duplicate.getCreatedAt());
                            
                        } catch (Exception e) {
                            log.error("동영상 삭제 중 에러. AssetId: {}", duplicate.getId(), e);
                        }
                    }
                }
            }
            
            Map<String, Object> response = new HashMap<>();
            response.put("success", true);
            response.put("totalChecked", allVideos.size());
            response.put("totalGroups", timeGroups.size());
            response.put("totalDeleted", totalDeleted);
            response.put("totalS3Deleted", totalS3Deleted);
            response.put("deletedAssetIds", deletedAssetIds);
            response.put("message", String.format("중복 동영상 %d개 삭제 완료 (S3 %d건 포함)", totalDeleted, totalS3Deleted));
            
            return ResponseEntity.ok(response);
            
        } catch (Exception e) {
            log.error("중복 동영상 삭제 중 에러", e);
            Map<String, Object> errorResponse = new HashMap<>();
            errorResponse.put("success", false);
            errorResponse.put("error", e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(errorResponse);
        }
    }


    /**
     * S3에 있는 MP4 파일들을 기반으로 DB 레코드 복원
     */
    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/restore-videos-from-s3")
    public ResponseEntity<Map<String, Object>> restoreVideosFromS3() {
        try {
            log.info("S3에서 비디오 레코드 복원 시작...");
            
            int restoredCount = 0;
            int updatedCount = 0;
            int errorCount = 0;
            List<String> errors = new ArrayList<>();
            
            // S3의 videos 폴더 스캔
            List<S3Object> videoObjects = s3Service.listObjects("users/");
            Pattern videoPattern = Pattern.compile("users/(\\d+)/videos/([^/]+)/(\\d+)/mp4");
            
            log.info("S3에서 발견된 객체 수: {}", videoObjects.size());
            
            for (S3Object object : videoObjects) {
                String key = object.key();
                
                // 디렉토리는 건너뛰기
                if (key.endsWith("/")) {
                    continue;
                }
                
                // 새 경로: users/{userId}/videos/{category}/{assetId}/mp4
                Matcher matcher = videoPattern.matcher(key);
                if (matcher.find()) {
                    try {
                        Long userId = Long.parseLong(matcher.group(1));
                        String category = matcher.group(2);
                        Long assetId = Long.parseLong(matcher.group(3));
                        
                        // 사용자 찾기
                        User user = userRepository.findById(userId).orElse(null);
                        if (user == null) {
                            log.warn("User not found for userId: {}, skipping key: {}", userId, key);
                            errorCount++;
                            errors.add("User not found for userId: " + userId + ", key: " + key);
                            continue;
                        }
                        
                        String fileUrl = s3Service.getFileUrl(key);
                        
                        // 기존 레코드 확인
                        Asset existingAsset = assetRepository.findById(assetId).orElse(null);
                        
                        if (existingAsset != null) {
                            // 기존 레코드가 있으면 업데이트
                            boolean needsUpdate = false;
                            
                            // file_url 업데이트
                            if (existingAsset.getFileUrl() == null || !existingAsset.getFileUrl().equals(fileUrl)) {
                                existingAsset.setFileUrl(fileUrl);
                                needsUpdate = true;
                            }
                            
                            // s3_file_url 업데이트
                            if (existingAsset.getS3FileUrl() == null || !existingAsset.getS3FileUrl().equals(fileUrl)) {
                                existingAsset.setS3FileUrl(fileUrl);
                                needsUpdate = true;
                            }
                            
                            // original_file_url 업데이트
                            if (existingAsset.getOriginalFileUrl() == null || !existingAsset.getOriginalFileUrl().equals(fileUrl)) {
                                existingAsset.setOriginalFileUrl(fileUrl);
                                needsUpdate = true;
                            }
                            
                            // category 업데이트
                            if (existingAsset.getCategory() == null || !existingAsset.getCategory().equals(category)) {
                                existingAsset.setCategory(category);
                                needsUpdate = true;
                            }
                            
                            // mode 확인
                            if (!"video".equals(existingAsset.getMode())) {
                                existingAsset.setMode("video");
                                needsUpdate = true;
                            }
                            
                            // assets 경로에 HLS와 썸네일이 있는지 확인
                            String hlsKey = String.format("users/%d/assets/%s/%d/hls/master.m3u8", userId, category, assetId);
                            String thumbnailKey = String.format("users/%d/assets/%s/%d/thumbnails/%d.jpg", userId, category, assetId, assetId);
                            
                            boolean hlsExists = s3Service.fileExists(hlsKey);
                            boolean thumbnailExists = s3Service.fileExists(thumbnailKey);
                            
                            if (hlsExists && thumbnailExists) {
                                if (!"ready".equals(existingAsset.getStatus())) {
                                    existingAsset.setStatus("ready");
                                    needsUpdate = true;
                                }
                                if (!"hls".equals(existingAsset.getVideoEncodingType())) {
                                    existingAsset.setVideoEncodingType("hls");
                                    needsUpdate = true;
                                }
                                String hlsUrl = s3Service.getFileUrl(hlsKey);
                                if (existingAsset.getHlsPlaylistUrl() == null || !existingAsset.getHlsPlaylistUrl().equals(hlsUrl)) {
                                    existingAsset.setHlsPlaylistUrl(hlsUrl);
                                    needsUpdate = true;
                                }
                                String thumbUrl = s3Service.getFileUrl(thumbnailKey);
                                if (existingAsset.getS3ThumbnailUrl() == null || !existingAsset.getS3ThumbnailUrl().equals(thumbUrl)) {
                                    existingAsset.setS3ThumbnailUrl(thumbUrl);
                                    needsUpdate = true;
                                }
                            }
                            
                            if (needsUpdate) {
                                assetRepository.save(existingAsset);
                                updatedCount++;
                                log.info("Updated video asset. AssetId: {}, Key: {}", assetId, key);
                            }
                        } else {
                            // 기존 레코드가 없으면 새로 생성
                            Asset videoAsset = Asset.builder()
                                    .user(user)
                                    .mode("video")
                                    .category(category)
                                    .prompt("Restored Video")
                                    .title("Restored Video")
                                    .description("Restored from S3")
                                    .status("ready")
                                    .originalFileUrl(fileUrl)
                                    .s3FileUrl(fileUrl)
                                    .fileUrl(fileUrl)
                                    .videoEncodingType("original")
                                    .views(0)
                                    .likes(0)
                                    .isPublic(false)
                                    .isFavorite(false)
                                    .createdAt(LocalDateTime.ofInstant(object.lastModified(), ZoneId.systemDefault()))
                                    .build();
                            
                            // assets 경로에 HLS와 썸네일이 있는지 확인
                            String hlsKey = String.format("users/%d/assets/%s/%d/hls/master.m3u8", userId, category, assetId);
                            String thumbnailKey = String.format("users/%d/assets/%s/%d/thumbnails/%d.jpg", userId, category, assetId, assetId);
                            
                            boolean hlsExists = s3Service.fileExists(hlsKey);
                            boolean thumbnailExists = s3Service.fileExists(thumbnailKey);
                            
                            if (hlsExists && thumbnailExists) {
                                videoAsset.setStatus("ready");
                                videoAsset.setVideoEncodingType("hls");
                                videoAsset.setHlsPlaylistUrl(s3Service.getFileUrl(hlsKey));
                                String thumbUrl = s3Service.getFileUrl(thumbnailKey);
                                videoAsset.setS3ThumbnailUrl(thumbUrl);
                            }
                            
                            Asset savedAsset = assetRepository.save(videoAsset);
                            restoredCount++;
                            log.info("Restored video asset. AssetId: {}, Key: {}", savedAsset.getId(), key);
                        }
                    } catch (Exception e) {
                        log.error("Error restoring video from S3. Key: {}", key, e);
                        errorCount++;
                        errors.add("Error processing key: " + key + ", Error: " + e.getMessage());
                    }
                }
            }
            
            log.info("S3에서 비디오 레코드 복원 완료. 복원: {}, 업데이트: {}, 오류: {}", restoredCount, updatedCount, errorCount);
            
            Map<String, Object> response = new HashMap<>();
            response.put("success", true);
            response.put("restoredCount", restoredCount);
            response.put("updatedCount", updatedCount);
            response.put("errorCount", errorCount);
            if (!errors.isEmpty()) {
                response.put("errors", errors.subList(0, Math.min(10, errors.size()))); // 최대 10개만 반환
            }
            response.put("message", String.format("비디오 레코드 복원 완료. 복원: %d개, 업데이트: %d개, 오류: %d개", restoredCount, updatedCount, errorCount));
            
            return ResponseEntity.ok(response);
            
        } catch (Exception e) {
            log.error("Failed to restore videos from S3", e);
            Map<String, Object> errorResponse = new HashMap<>();
            errorResponse.put("success", false);
            errorResponse.put("error", "비디오 레코드 복원 중 오류가 발생했습니다: " + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(errorResponse);
        }
    }

    /**
     * 바이트를 읽기 쉬운 형식으로 변환
     */
    private String formatBytes(long bytes) {
        if (bytes < 1024) return bytes + " B";
        int exp = (int) (Math.log(bytes) / Math.log(1024));
        String pre = "KMGTPE".charAt(exp - 1) + "";
        return String.format("%.1f %sB", bytes / Math.pow(1024, exp), pre);
    }
}
