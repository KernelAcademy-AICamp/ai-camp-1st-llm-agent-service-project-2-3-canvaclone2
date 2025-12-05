package com.bbanana.controller;

import com.bbanana.entity.Asset;
import com.bbanana.entity.User;
import com.bbanana.repository.AssetRepository;
import com.bbanana.repository.UserRepository;
import com.bbanana.service.AssetService;
import com.bbanana.service.S3Service;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/assets")
@RequiredArgsConstructor
@Slf4j
public class AssetController {

    private final AssetRepository assetRepository;
    private final UserRepository userRepository;
    private final S3Service s3Service;
    private final AssetService assetService;

    private String getAuthenticatedEmail(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            throw new RuntimeException("인증되지 않은 사용자입니다.");
        }
        return authentication.getName();
    }

    /**
     * HLS 변환 완료 후에만 CloudFront URL로 변환
     * 변환 완료 조건: status = "ready" AND videoEncodingType = "hls"
     * 
     * @param asset Asset 엔티티
     */
    private void convertUrlsToCloudFrontIfReady(Asset asset) {
        // HLS 변환 완료 후에만 CloudFront URL로 변환
        // 변환 완료 조건: status = "ready" AND videoEncodingType = "hls"
        boolean isHlsReady = "video".equals(asset.getMode())
                && "ready".equals(asset.getStatus())
                && "hls".equals(asset.getVideoEncodingType());

        // 이미지이거나 HLS 변환이 완료된 비디오만 CloudFront URL로 변환
        if (!"video".equals(asset.getMode()) || isHlsReady) {
            if (asset.getOriginalFileUrl() != null) {
                asset.setOriginalFileUrl(s3Service.convertS3UrlToCloudFront(asset.getOriginalFileUrl()));
            }
            if (asset.getEncodedFileUrl() != null) {
                asset.setEncodedFileUrl(s3Service.convertS3UrlToCloudFront(asset.getEncodedFileUrl()));
            }
            if (asset.getS3FileUrl() != null) {
                asset.setS3FileUrl(s3Service.convertS3UrlToCloudFront(asset.getS3FileUrl()));
            }
            if (asset.getFileUrl() != null
                    && (asset.getFileUrl().contains("amazonaws.com") || asset.getFileUrl().contains("s3."))) {
                asset.setFileUrl(s3Service.convertS3UrlToCloudFront(asset.getFileUrl()));
            }
            if (asset.getHlsPlaylistUrl() != null) {
                asset.setHlsPlaylistUrl(s3Service.convertS3UrlToCloudFront(asset.getHlsPlaylistUrl()));
            }
            if (asset.getS3ThumbnailUrl() != null) {
                asset.setS3ThumbnailUrl(s3Service.convertS3UrlToCloudFront(asset.getS3ThumbnailUrl()));
            }
        }
        // 변환 미완료 시: S3 URL 그대로 반환 (CloudFront 변환 안 함)
    }

    @GetMapping
    public ResponseEntity<List<Asset>> getAssets(
            @RequestParam(required = false) String mode,
            @RequestParam(required = false) Boolean favorite,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String status,
            Authentication authentication) {
        String email = getAuthenticatedEmail(authentication);
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("사용자를 찾을 수 없습니다."));

        List<Asset> assets;
        if (favorite != null && favorite) {
            assets = assetRepository.findByUserAndIsFavoriteTrueOrderByCreatedAtDesc(user);
        } else if (mode != null && !mode.isEmpty()) {
            if (category != null && !category.isEmpty()) {
                assets = assetRepository.findByUserAndModeAndCategoryOrderByCreatedAtDesc(user, mode, category);
            } else if (status != null && !status.isEmpty()) {
                assets = assetRepository.findByUserAndModeAndStatusOrderByCreatedAtDesc(user, mode, status);
            } else {
                assets = assetRepository.findByUserAndModeOrderByCreatedAtDesc(user, mode);
            }
        } else {
            assets = assetRepository.findByUserOrderByCreatedAtDesc(user);
        }

        // 비디오인 경우 assetId 기반으로 HLS와 썸네일 URL 설정 및 모든 URL을 CloudFront로 변환
        assets = assets.stream().map(asset -> {
            if ("video".equals(asset.getMode())) {
                // HLS URL을 assetId 기반으로 설정
                String hlsUrl = assetService.getHlsPlaylistUrl(asset);
                if (hlsUrl != null && !hlsUrl.isEmpty()) {
                    asset.setHlsPlaylistUrl(hlsUrl);
                }

                // 썸네일 URL을 assetId 기반으로 설정
                String thumbnailUrl = assetService.getThumbnailUrl(asset);
                if (thumbnailUrl != null && !thumbnailUrl.isEmpty()) {
                    // s3_thumbnail_url에 저장
                    asset.setS3ThumbnailUrl(thumbnailUrl);
                }
            }

            // HLS 변환 완료 후에만 CloudFront URL로 변환
            convertUrlsToCloudFrontIfReady(asset);

            return asset;
        }).collect(Collectors.toList());

        return ResponseEntity.ok(assets);
    }

    /**
     * 에셋 목록 조회 (페이지네이션) - 무한스크롤용
     * 예: /assets/paged?page=0&size=20&mode=image&favorite=true
     * 인증이 있으면 사용자별 필터링, 없으면 전체 공개 이미지 조회
     */
    @GetMapping("/paged")
    public ResponseEntity<Page<Asset>> getAssetsPaged(
            @RequestParam(required = false) String mode,
            @RequestParam(required = false) Boolean favorite,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            Authentication authentication) {
        Pageable pageable = PageRequest.of(page, size, Sort.by("createdAt").descending());

        Page<Asset> assets;

        log.info("[AssetController] /assets/paged - authentication 객체: {}", authentication != null ? "존재" : "null");
        if (authentication != null) {
            log.info("[AssetController] /assets/paged - authentication.isAuthenticated(): {}",
                    authentication.isAuthenticated());
            log.info("[AssetController] /assets/paged - authentication.getName(): {}", authentication.getName());
        }

        // 인증이 있으면 사용자별 필터링
        if (authentication != null && authentication.isAuthenticated()) {
            String email = getAuthenticatedEmail(authentication);
            log.info("[AssetController] /assets/paged - 인증된 사용자: {}, mode: {}, favorite: {}", email, mode, favorite);
            User user = userRepository.findByEmail(email)
                    .orElseThrow(() -> {
                        log.error("[AssetController] /assets/paged - 사용자를 찾을 수 없습니다: {}", email);
                        return new RuntimeException("사용자를 찾을 수 없습니다.");
                    });
            log.info("[AssetController] /assets/paged - 사용자 조회 성공: userId={}", user.getId());

            if (favorite != null && favorite) {
                assets = assetRepository.findByUserAndIsFavoriteTrueOrderByCreatedAtDesc(user, pageable);
                log.info("[AssetController] /assets/paged - 즐겨찾기 조회: 총 {}개", assets.getTotalElements());
            } else if (mode != null && !mode.isEmpty()) {
                if (category != null && !category.isEmpty()) {
                    assets = assetRepository.findByUserAndModeAndCategoryOrderByCreatedAtDesc(user, mode, category,
                            pageable);
                } else if (status != null && !status.isEmpty()) {
                    assets = assetRepository.findByUserAndModeAndStatusOrderByCreatedAtDesc(user, mode, status,
                            pageable);
                } else {
                    assets = assetRepository.findByUserAndModeOrderByCreatedAtDesc(user, mode, pageable);
                }
                log.info("[AssetController] /assets/paged - 모드별 조회 (mode={}): 총 {}개", mode, assets.getTotalElements());
            } else {
                assets = assetRepository.findByUserOrderByCreatedAtDesc(user, pageable);
                log.info("[AssetController] /assets/paged - 전체 조회: 총 {}개", assets.getTotalElements());
            }
        } else {
            log.warn("[AssetController] /assets/paged - 인증되지 않은 사용자, 전체 공개 조회");
            // 인증이 없으면 전체 공개 이미지 조회 (mode로 필터링 가능)
            if (mode != null && !mode.isEmpty()) {
                assets = assetRepository.findByModeOrderByCreatedAtDesc(mode, pageable);
            } else {
                assets = assetRepository.findAll(pageable);
            }
        }

        // 비디오인 경우 HLS 변환이 완료된 것만 필터링하고 assetId 기반으로 URL 설정
        List<Asset> filteredContent = assets.getContent().stream()
                .filter(asset -> {
                    // 비디오인 경우 HLS 변환이 완료된 것만 포함
                    if ("video".equals(asset.getMode())) {
                        // assetId 기반으로 HLS URL 가져오기
                        String hlsUrl = assetService.getHlsPlaylistUrl(asset);
                        boolean hasHlsPlaylist = hlsUrl != null && !hlsUrl.isEmpty();
                        boolean isHlsEncoded = "hls".equals(asset.getVideoEncodingType());
                        boolean isReady = "ready".equals(asset.getStatus());

                        // HLS 변환이 완료되지 않은 비디오는 제외
                        if (!(hasHlsPlaylist && isHlsEncoded && isReady)) {
                            return false;
                        }

                        // assetId 기반으로 URL 설정
                        if (hlsUrl != null && !hlsUrl.isEmpty()) {
                            asset.setHlsPlaylistUrl(hlsUrl);
                        }

                        String thumbnailUrl = assetService.getThumbnailUrl(asset);
                        if (thumbnailUrl != null && !thumbnailUrl.isEmpty()) {
                            asset.setThumbnailUrl(thumbnailUrl);
                            asset.setS3ThumbnailUrl(thumbnailUrl);
                        }
                    }

                    // HLS 변환 완료 후에만 CloudFront URL로 변환
                    convertUrlsToCloudFrontIfReady(asset);

                    return true;
                })
                .collect(java.util.stream.Collectors.toList());

        // 필터링된 결과로 새로운 Page 생성
        Page<Asset> filteredAssets = new PageImpl<>(
                filteredContent,
                assets.getPageable(),
                assets.getTotalElements() // 원본 전체 개수 유지 (필터링 후 개수는 filteredContent.size())
        );

        log.info("[AssetController] /assets/paged - 필터링 후 반환: {}개 (원본: {}개)",
                filteredContent.size(), assets.getTotalElements());

        return ResponseEntity.ok(filteredAssets);
    }

    @PutMapping("/{id}/favorite")
    public ResponseEntity<Asset> toggleFavorite(
            @PathVariable Long id,
            Authentication authentication) {
        String email = getAuthenticatedEmail(authentication);
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("사용자를 찾을 수 없습니다."));

        Asset asset = assetRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("에셋을 찾을 수 없습니다."));

        if (!asset.getUser().getId().equals(user.getId())) {
            throw new RuntimeException("권한이 없습니다.");
        }

        asset.setIsFavorite(!asset.getIsFavorite());
        asset = assetRepository.save(asset);

        // HLS 변환 완료 후에만 CloudFront URL로 변환
        convertUrlsToCloudFrontIfReady(asset);

        return ResponseEntity.ok(asset);
    }

    /**
     * 단일 Asset 조회
     */
    @GetMapping("/{id}")
    public ResponseEntity<Asset> getAsset(
            @PathVariable Long id,
            Authentication authentication) {
        String email = getAuthenticatedEmail(authentication);
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("사용자를 찾을 수 없습니다."));

        Asset asset = assetRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("에셋을 찾을 수 없습니다."));

        if (!asset.getUser().getId().equals(user.getId())) {
            throw new RuntimeException("권한이 없습니다.");
        }

        // 비디오인 경우 assetId 기반으로 HLS와 썸네일 URL 설정
        if ("video".equals(asset.getMode())) {
            String hlsUrl = assetService.getHlsPlaylistUrl(asset);
            if (hlsUrl != null && !hlsUrl.isEmpty()) {
                asset.setHlsPlaylistUrl(hlsUrl);
            }

            String thumbnailUrl = assetService.getThumbnailUrl(asset);
            if (thumbnailUrl != null && !thumbnailUrl.isEmpty()) {
                asset.setThumbnailUrl(thumbnailUrl);
                asset.setS3ThumbnailUrl(thumbnailUrl);
            }
        }

        // HLS 변환 완료 후에만 CloudFront URL로 변환
        convertUrlsToCloudFrontIfReady(asset);

        return ResponseEntity.ok(asset);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteAsset(
            @PathVariable Long id,
            Authentication authentication) {
        String email = getAuthenticatedEmail(authentication);
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("사용자를 찾을 수 없습니다."));

        Asset asset = assetRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("에셋을 찾을 수 없습니다."));

        if (!asset.getUser().getId().equals(user.getId())) {
            throw new RuntimeException("권한이 없습니다.");
        }

        // 비디오인 경우 AssetService.deleteVideo() 사용 (MP4, HLS, 썸네일 모두 삭제)
        if ("video".equals(asset.getMode())) {
            try {
                assetService.deleteVideo(id, email);
                log.info("Video asset deleted successfully via AssetService. AssetId: {}", id);
                return ResponseEntity.noContent().build();
            } catch (Exception e) {
                log.error("Failed to delete video asset. AssetId: {}, Error: {}", id, e.getMessage(), e);
                throw new RuntimeException("비디오 삭제 실패: " + e.getMessage(), e);
            }
        }

        // 이미지인 경우 기존 로직 사용 (단일 파일 삭제)
        // S3 파일 삭제 (s3FileUrl 우선, 없으면 fileUrl 확인)
        String s3FileUrlToDelete = asset.getS3FileUrl() != null ? asset.getS3FileUrl() : asset.getFileUrl();
        String s3ThumbnailUrlToDelete = asset.getS3ThumbnailUrl();

        // S3 URL인 경우에만 삭제 시도
        if (s3FileUrlToDelete != null
                && (s3FileUrlToDelete.contains("amazonaws.com") || s3FileUrlToDelete.contains("s3."))) {
            try {
                s3Service.deleteFile(s3FileUrlToDelete);
                log.info("S3 file deleted successfully. AssetId: {}, FileUrl: {}", id, s3FileUrlToDelete);
            } catch (Exception e) {
                log.error(
                        "Failed to delete S3 file, but continuing with asset deletion. AssetId: {}, FileUrl: {}, Error: {}",
                        id, s3FileUrlToDelete, e.getMessage(), e);
            }
        }

        // 썸네일 URL이 다르고 S3 URL인 경우 썸네일도 삭제
        if (s3ThumbnailUrlToDelete != null &&
                !s3ThumbnailUrlToDelete.equals(s3FileUrlToDelete) &&
                (s3ThumbnailUrlToDelete.contains("amazonaws.com") || s3ThumbnailUrlToDelete.contains("s3."))) {
            try {
                s3Service.deleteFile(s3ThumbnailUrlToDelete);
                log.info("S3 thumbnail deleted successfully. AssetId: {}, ThumbnailUrl: {}", id,
                        s3ThumbnailUrlToDelete);
            } catch (Exception e) {
                log.warn("Failed to delete S3 thumbnail, but continuing with asset deletion. AssetId: {}, Error: {}",
                        id, e.getMessage());
            }
        }

        // DB 삭제
        assetRepository.delete(asset);
        log.info("Asset deleted successfully. AssetId: {}", id);
        return ResponseEntity.noContent().build();
    }

    /**
     * DB의 assets 테이블에서 사용자별 이미지/동영상 목록 조회
     * GET /api/assets/s3-list?mode=image 또는 mode=video&preferMp4=true
     * 
     * S3에서 직접 가져오는 대신 DB의 assets 테이블을 확인하여
     * 실제로 관리되는 파일만 반환합니다.
     * 
     * @param preferMp4 true인 경우 비디오는 MP4 URL만 반환 (HLS 제외, 편집 화면용)
     */
    @GetMapping("/s3-list")
    public ResponseEntity<Map<String, Object>> getS3FileList(
            @RequestParam(required = false) String mode,
            @RequestParam(required = false, defaultValue = "false") Boolean preferMp4,
            Authentication authentication) {
        try {
            String email = getAuthenticatedEmail(authentication);
            User user = userRepository.findByEmail(email)
                    .orElseThrow(() -> new RuntimeException("사용자를 찾을 수 없습니다."));

            Map<String, Object> response = new HashMap<>();

            log.info("[AssetController] /assets/s3-list - 요청 사용자: email={}, userId={}, mode={}",
                    email, user.getId(), mode);

            // mode에 따라 DB에서 assets 조회
            if (mode != null && !mode.isEmpty()) {
                String resourceMode = "video".equals(mode) ? "video" : "image";
                List<Asset> assets = assetRepository.findByUserAndModeOrderByCreatedAtDesc(user, resourceMode);

                log.info("[AssetController] /assets/s3-list - DB 조회 결과: {}개 (userId={}, mode={})",
                        assets.size(), user.getId(), resourceMode);

                // 비디오인 경우 Asset 정보를 포함한 객체 리스트 반환, 이미지는 URL만 반환
                if ("video".equals(resourceMode)) {
                    List<Map<String, Object>> videoFiles = assets.stream()
                            .map(asset -> {
                                Map<String, Object> fileInfo = new HashMap<>();

                                // 비디오 URL 선택
                                String videoUrl;
                                if (Boolean.TRUE.equals(preferMp4)) {
                                    videoUrl = assetService.getVideoUrlForEditing(asset);
                                } else {
                                    videoUrl = assetService.getVideoUrl(asset);
                                }

                                // URL이 없으면 건너뛰기
                                if (videoUrl == null || videoUrl.isEmpty()) {
                                    return null;
                                }

                                fileInfo.put("url", videoUrl);
                                fileInfo.put("id", asset.getId());

                                // 썸네일 URL 추가
                                String thumbnailUrl = assetService.getThumbnailUrl(asset);
                                if (thumbnailUrl != null && !thumbnailUrl.isEmpty()) {
                                    fileInfo.put("thumbnail", thumbnailUrl);
                                } else {
                                    // 썸네일이 없으면 비디오 URL을 썸네일로 사용 (fallback)
                                    fileInfo.put("thumbnail", videoUrl);
                                }

                                // 메타데이터 추가
                                if (asset.getDuration() != null) {
                                    fileInfo.put("duration", asset.getDuration());
                                }
                                if (asset.getWidth() != null && asset.getHeight() != null) {
                                    fileInfo.put("width", asset.getWidth());
                                    fileInfo.put("height", asset.getHeight());
                                }

                                return fileInfo;
                            })
                            .filter(fileInfo -> fileInfo != null)
                            .collect(java.util.stream.Collectors.toList());

                    response.put("files", videoFiles);
                    response.put("count", videoFiles.size());
                    response.put("resourceType", resourceMode);
                } else {
                    // 이미지인 경우 기존 로직 (URL만 반환)
                    List<String> fileUrls = assets.stream()
                            .map(asset -> asset.getS3FileUrl() != null ? asset.getS3FileUrl() : asset.getFileUrl())
                            .filter(url -> url != null && !url.isEmpty())
                            .collect(java.util.stream.Collectors.toList());

                    response.put("files", fileUrls);
                    response.put("count", fileUrls.size());
                    response.put("resourceType", resourceMode);
                }
            } else {
                // mode가 없으면 image와 video 모두 조회
                List<Asset> imageAssets = assetRepository.findByUserAndModeOrderByCreatedAtDesc(user, "image");
                List<Asset> videoAssets = assetRepository.findByUserAndModeOrderByCreatedAtDesc(user, "video");

                List<String> imageFiles = imageAssets.stream()
                        .map(asset -> asset.getS3FileUrl() != null ? asset.getS3FileUrl() : asset.getFileUrl())
                        .filter(url -> url != null && !url.isEmpty())
                        .collect(java.util.stream.Collectors.toList());

                // 비디오는 객체 배열로 반환
                List<Map<String, Object>> videoFiles = videoAssets.stream()
                        .map(asset -> {
                            Map<String, Object> fileInfo = new HashMap<>();

                            // 비디오 URL 선택
                            String videoUrl;
                            if (Boolean.TRUE.equals(preferMp4)) {
                                videoUrl = assetService.getVideoUrlForEditing(asset);
                            } else {
                                videoUrl = assetService.getVideoUrl(asset);
                            }

                            // URL이 없으면 건너뛰기
                            if (videoUrl == null || videoUrl.isEmpty()) {
                                return null;
                            }

                            fileInfo.put("url", videoUrl);
                            fileInfo.put("id", asset.getId());

                            // 썸네일 URL 추가
                            String thumbnailUrl = assetService.getThumbnailUrl(asset);
                            if (thumbnailUrl != null && !thumbnailUrl.isEmpty()) {
                                fileInfo.put("thumbnail", thumbnailUrl);
                            } else {
                                // 썸네일이 없으면 비디오 URL을 썸네일로 사용 (fallback)
                                fileInfo.put("thumbnail", videoUrl);
                            }

                            // 메타데이터 추가
                            if (asset.getDuration() != null) {
                                fileInfo.put("duration", asset.getDuration());
                            }
                            if (asset.getWidth() != null && asset.getHeight() != null) {
                                fileInfo.put("width", asset.getWidth());
                                fileInfo.put("height", asset.getHeight());
                            }

                            return fileInfo;
                        })
                        .filter(fileInfo -> fileInfo != null)
                        .collect(java.util.stream.Collectors.toList());

                Map<String, Object> files = new HashMap<>();
                files.put("image", imageFiles);
                files.put("video", videoFiles);

                response.put("files", files);
                response.put("count", imageFiles.size() + videoFiles.size());
            }

            // 사용자별 민감 데이터를 반환하므로 캐시 금지
            HttpHeaders headers = new HttpHeaders();
            headers.setCacheControl(CacheControl.noStore().getHeaderValue());
            headers.setPragma("no-cache");
            headers.setExpires(0);
            headers.set("Vary", "Authorization");

            return ResponseEntity.ok()
                    .headers(headers)
                    .body(response);

        } catch (Exception e) {
            log.error("Error in getS3FileList", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    /**
     * Creator Lounge용 - 모든 유저의 즐겨찾기한 Asset 조회 (페이지네이션)
     * 인증 불필요 (공개 조회)
     * 
     * @param mode 이미지 또는 비디오 필터 (image, video)
     * @param page 페이지 번호
     * @param size 페이지 크기
     * @return 페이지네이션된 Asset 목록
     */
    @GetMapping("/lounge/paged")
    public ResponseEntity<Page<Asset>> getLoungeAssetsPaged(
            @RequestParam(required = false) String mode,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Pageable pageable = PageRequest.of(page, size, Sort.by("createdAt").descending());

        Page<Asset> assets;

        // mode에 따라 필터링
        if (mode != null && !mode.isEmpty()) {
            assets = assetRepository.findByIsFavoriteTrueAndModeOrderByCreatedAtDesc(mode, pageable);
        } else {
            assets = assetRepository.findByIsFavoriteTrueOrderByCreatedAtDesc(pageable);
        }

        // 비디오인 경우 HLS 변환이 완료된 것만 필터링하고 assetId 기반으로 URL 설정
        List<Asset> filteredContent = assets.getContent().stream()
                .map(asset -> {
                    if ("video".equals(asset.getMode())) {
                        // assetId 기반으로 HLS URL 가져오기
                        String hlsUrl = assetService.getHlsPlaylistUrl(asset);
                        if (hlsUrl != null && !hlsUrl.isEmpty()) {
                            asset.setHlsPlaylistUrl(hlsUrl);
                        }

                        String thumbnailUrl = assetService.getThumbnailUrl(asset);
                        if (thumbnailUrl != null && !thumbnailUrl.isEmpty()) {
                            asset.setThumbnailUrl(thumbnailUrl);
                            asset.setS3ThumbnailUrl(thumbnailUrl);
                        }
                    }

                    // HLS 변환 완료 후에만 CloudFront URL로 변환
                    convertUrlsToCloudFrontIfReady(asset);

                    return asset;
                })
                .filter(asset -> {
                    // 비디오인 경우 HLS 변환이 완료된 것만 포함
                    if ("video".equals(asset.getMode())) {
                        String hlsUrl = asset.getHlsPlaylistUrl();
                        boolean hasHlsPlaylist = hlsUrl != null && !hlsUrl.isEmpty();
                        boolean isHlsEncoded = "hls".equals(asset.getVideoEncodingType());
                        boolean isReady = "ready".equals(asset.getStatus());

                        // HLS 변환이 완료되지 않은 비디오는 제외
                        return hasHlsPlaylist && isHlsEncoded && isReady;
                    }
                    return true;
                })
                .collect(java.util.stream.Collectors.toList());

        // 필터링된 결과로 새로운 Page 생성
        Page<Asset> filteredAssets = new PageImpl<>(
                filteredContent,
                assets.getPageable(),
                assets.getTotalElements());

        return ResponseEntity.ok(filteredAssets);
    }

    /**
     * Asset 구매
     * 구매자의 크레딧을 차감하고 판매자의 크레딧을 증가시키며, S3 파일을 복사하고 DB에 새 Asset을 생성합니다.
     * 
     * @param id             구매할 Asset ID
     * @param authentication 인증 정보
     * @return 구매된 Asset
     */
    @PostMapping("/{id}/purchase")
    public ResponseEntity<Asset> purchaseAsset(
            @PathVariable Long id,
            Authentication authentication) {
        String email = getAuthenticatedEmail(authentication);

        try {
            Asset purchasedAsset = assetService.purchaseAsset(id, email);

            // HLS 변환 완료 후에만 CloudFront URL로 변환
            convertUrlsToCloudFrontIfReady(purchasedAsset);

            return ResponseEntity.ok(purchasedAsset);
        } catch (RuntimeException e) {
            log.error("Failed to purchase asset. AssetId: {}, BuyerEmail: {}, Error: {}",
                    id, email, e.getMessage(), e);
            throw e;
        }
    }
}
