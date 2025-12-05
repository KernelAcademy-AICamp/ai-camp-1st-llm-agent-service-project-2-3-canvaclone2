package com.bbanana.service;

import com.bbanana.entity.Asset;
import com.bbanana.repository.AssetRepository;
import com.bbanana.service.storage.StorageProvider;
import com.bbanana.service.storage.StorageProviderFactory;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class VideoProcessingService {

    private final AssetRepository assetRepository;
    private final S3Service s3Service;
    private final StorageProviderFactory storageProviderFactory;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Value("${aws.s3.bucket-name:}")
    private String bucketName;

    @Value("${video.processing.ffmpeg-path:ffmpeg}")
    private String ffmpegPath;

    @Value("${video.processing.hls-segment-duration:10}")
    private Integer hlsSegmentDuration;

    @Value("${video.processing.hls-qualities:1080,720,480,360}")
    private String hlsQualities;

    @Value("${video.processing.temp-dir:temp/}")
    private String tempDir;

    /**
     * 카테고리 가져오기 (null이면 "general" 반환)
     */
    private String getCategory(Asset asset) {
        return asset.getCategory() != null && !asset.getCategory().isEmpty()
                ? asset.getCategory()
                : "general";
    }

    /**
     * HLS 변환 및 메타데이터 추출
     */
    @Async("videoProcessingExecutor")
    public void processVideo(Asset asset) {
        try {
            log.info("Processing video: {}", asset.getId());

            // 1. 원본 비디오 다운로드
            Path tempVideoPath = downloadVideo(asset);

            // 2. 메타데이터 추출
            extractMetadata(asset, tempVideoPath);

            // 3. 썸네일 생성
            generateThumbnail(asset, tempVideoPath);

            // 4. HLS 변환
            convertToHLS(asset, tempVideoPath);

            // 5. 임시 파일 정리
            cleanupTempFiles(tempVideoPath);

            // 최신 엔티티를 다시 조회하여 업데이트 (optimistic locking 방지)
            try {
                Asset latestAsset = assetRepository.findById(asset.getId())
                        .orElseThrow(() -> new RuntimeException("Asset not found: " + asset.getId()));
                latestAsset.setStatus("ready");
                latestAsset.setVideoEncodingType("hls"); // HLS 변환 완료
                assetRepository.save(latestAsset);
            } catch (Exception ex) {
                log.warn("Failed to update asset status. AssetId: {}", asset.getId(), ex);
            }

            log.info("Video processing completed: {}", asset.getId());

        } catch (Exception e) {
            log.error("Video processing failed: {}", e.getMessage(), e);
            // 최신 엔티티를 다시 조회하여 업데이트 (optimistic locking 방지)
            try {
                Asset latestAsset = assetRepository.findById(asset.getId()).orElse(null);
                if (latestAsset != null) {
                    latestAsset.setStatus("failed");
                    assetRepository.save(latestAsset);
                }
            } catch (Exception ex) {
                log.warn("Failed to update asset status to failed. AssetId: {}", asset.getId(), ex);
            }
        }
    }

    private Path downloadVideo(Asset asset) throws Exception {
        String url = asset.getOriginalFileUrl() != null ? asset.getOriginalFileUrl()
                : (asset.getS3FileUrl() != null ? asset.getS3FileUrl() : asset.getFileUrl());

        // Storage Provider 및 Bucket 결정
        String storageProviderName = asset.getStorageProvider() != null ? asset.getStorageProvider() : "aws";
        StorageProvider storageProvider = storageProviderFactory.getProvider(storageProviderName);

        String inputBucket = asset.getInputBucket();
        if (inputBucket == null || inputBucket.isEmpty()) {
            if (url != null && url.contains("amazonaws.com")) {
                try {
                    String urlPart = url.substring(url.indexOf("://") + 3);
                    String bucketPart = urlPart.substring(0, urlPart.indexOf("."));
                    inputBucket = bucketPart;
                } catch (Exception e) {
                    inputBucket = bucketName;
                }
            } else {
                inputBucket = bucketName;
            }
        }

        return downloadAssetVideo(asset, url, storageProvider, inputBucket);
    }

    private void extractMetadata(Asset asset, Path videoPath) throws Exception {
        // FFprobe를 사용하여 메타데이터 추출
        ProcessBuilder pb = new ProcessBuilder(
                ffmpegPath.replace("ffmpeg", "ffprobe"),
                "-v", "error",
                "-show_entries", "format=duration,size:stream=width,height,codec_name",
                "-of", "json",
                videoPath.toString());

        Process process = pb.start();
        BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()));
        StringBuilder output = new StringBuilder();
        String line;
        while ((line = reader.readLine()) != null) {
            output.append(line);
        }

        process.waitFor();

        // JSON 파싱
        String json = output.toString();
        JsonNode jsonNode = objectMapper.readTree(json);

        // 파일 크기
        File file = videoPath.toFile();
        asset.setFileSize(file.length());

        // 메타데이터 추출
        if (jsonNode.has("format")) {
            JsonNode format = jsonNode.get("format");
            if (format.has("duration")) {
                asset.setDuration((int) Double.parseDouble(format.get("duration").asText()));
            }
        }

        if (jsonNode.has("streams") && jsonNode.get("streams").isArray() && jsonNode.get("streams").size() > 0) {
            JsonNode stream = jsonNode.get("streams").get(0);
            if (stream.has("width")) {
                asset.setWidth(stream.get("width").asInt());
            }
            if (stream.has("height")) {
                asset.setHeight(stream.get("height").asInt());
            }
            if (stream.has("codec_name")) {
                asset.setCodec(stream.get("codec_name").asText());
            }
        }

        assetRepository.save(asset);
        log.info("Metadata extracted: {}", json);
    }

    private void generateThumbnail(Asset asset, Path videoPath) throws Exception {
        Path thumbnailPath = Paths.get(tempDir).resolve("thumbnail_" + asset.getId() + ".jpg");

        // FFmpeg로 썸네일 생성 (첫 프레임 - 0초)
        ProcessBuilder pb = new ProcessBuilder(
                ffmpegPath,
                "-i", videoPath.toString(),
                "-ss", "00:00:00",
                "-vframes", "1",
                "-q:v", "2",
                thumbnailPath.toString());

        Process process = pb.start();
        process.waitFor();

        if (process.exitValue() == 0 && Files.exists(thumbnailPath)) {
            // 썸네일을 S3에 업로드
            String thumbnailUrl = uploadThumbnail(asset, thumbnailPath);
            asset.setS3ThumbnailUrl(thumbnailUrl);
            assetRepository.save(asset);
        }
    }

    private void convertToHLS(Asset asset, Path videoPath) throws Exception {
        String[] qualities = hlsQualities.split(",");
        List<String> playlistUrls = new ArrayList<>();

        for (String quality : qualities) {
            String qualityStr = quality.trim() + "p";
            Path hlsDir = Paths.get(tempDir).resolve("hls_" + asset.getId() + "_" + qualityStr);
            Files.createDirectories(hlsDir);

            String outputPattern = hlsDir.resolve("segment_%03d.ts").toString();
            String playlistPath = hlsDir.resolve("playlist.m3u8").toString();

            // FFmpeg로 HLS 변환
            List<String> command = new ArrayList<>();
            command.add(ffmpegPath);
            command.add("-i");
            command.add(videoPath.toString());
            command.add("-c:v");
            command.add("libx264");
            command.add("-c:a");
            command.add("aac");
            command.add("-hls_time");
            command.add(String.valueOf(hlsSegmentDuration));
            command.add("-hls_playlist_type");
            command.add("vod");
            command.add("-hls_segment_filename");
            command.add(outputPattern);

            if (!quality.equals("1080")) {
                command.add("-vf");
                command.add("scale=-2:" + quality);
            }

            command.add(playlistPath);

            ProcessBuilder pb = new ProcessBuilder(command);
            Process process = pb.start();
            process.waitFor();

            if (process.exitValue() == 0) {
                // HLS 파일들을 S3에 업로드
                String playlistUrl = uploadHLSFiles(asset, hlsDir, qualityStr);
                playlistUrls.add(playlistUrl);
            }
        }

        // 마스터 플레이리스트 생성
        if (!playlistUrls.isEmpty()) {
            String masterPlaylistUrl = createMasterPlaylist(asset, playlistUrls);
            asset.setHlsPlaylistUrl(masterPlaylistUrl);
            asset.setVideoEncodingType("hls");
            assetRepository.save(asset);
        }
    }

    /**
     * Storage Provider를 사용한 비디오 처리
     * Worker에서 호출
     */
    public void processVideoWithStorage(
            Asset asset,
            Path tempVideoPath,
            StorageProvider storageProvider,
            String outputBucket,
            String cdnProvider) throws Exception {
        log.info("Processing video with storage provider. Asset ID: {}, Provider: {}",
                asset.getId(), storageProvider.getProviderName());

        // 1. 메타데이터 추출
        extractMetadata(asset, tempVideoPath);

        // 2. 썸네일 생성 및 업로드
        generateThumbnailWithStorage(asset, tempVideoPath, storageProvider, outputBucket, cdnProvider);

        // 3. HLS 변환 및 업로드
        convertToHLSWithStorage(asset, tempVideoPath, storageProvider, outputBucket, cdnProvider);

        // 4. 상태 업데이트 (최신 엔티티를 다시 조회하여 업데이트)
        try {
            Asset latestAsset = assetRepository.findById(asset.getId())
                    .orElseThrow(() -> new RuntimeException("Asset not found: " + asset.getId()));
            latestAsset.setStatus("ready");
            latestAsset.setVideoEncodingType("hls");
            assetRepository.save(latestAsset);
        } catch (Exception e) {
            log.warn("Failed to update asset status. AssetId: {}", asset.getId(), e);
        }

        log.info("Video processing completed with storage provider. Asset ID: {}", asset.getId());
    }

    /**
     * 독립적인 썸네일 생성 메서드 (관리자 페이지 등에서 사용)
     * Asset의 원본 파일을 다운로드하여 썸네일 생성
     */
    @Async("videoProcessingExecutor")
    public void generateThumbnailForAsset(Long assetId) {
        try {
            Asset asset = assetRepository.findById(assetId)
                    .orElseThrow(() -> new RuntimeException("Asset을 찾을 수 없습니다: " + assetId));

            if (!"video".equals(asset.getMode())) {
                log.warn("Asset is not a video. AssetId: {}, Mode: {}", assetId, asset.getMode());
                asset.setStatus("failed");
                assetRepository.save(asset);
                return;
            }

            // 원본 파일 URL 가져오기
            String videoUrl = asset.getOriginalFileUrl() != null ? asset.getOriginalFileUrl()
                    : (asset.getS3FileUrl() != null ? asset.getS3FileUrl() : asset.getFileUrl());
            if (videoUrl == null || videoUrl.isEmpty()) {
                log.warn("Asset video URL is empty. AssetId: {}", assetId);
                asset.setStatus("failed");
                assetRepository.save(asset);
                return;
            }

            // Storage Provider 선택
            String storageProviderName = asset.getStorageProvider() != null ? asset.getStorageProvider() : "aws";
            String cdnProviderName = asset.getCdnProvider() != null ? asset.getCdnProvider() : "aws";

            // outputBucket 결정: Asset의 outputBucket > inputBucket > 기본 버킷 순서
            String outputBucket = asset.getOutputBucket();
            if (outputBucket == null || outputBucket.isEmpty()) {
                // outputBucket이 없으면 inputBucket 사용 (같은 버킷에 저장)
                outputBucket = asset.getInputBucket();
            }
            if (outputBucket == null || outputBucket.isEmpty()) {
                // S3 URL에서 버킷 추출 시도
                if (videoUrl != null && videoUrl.contains("amazonaws.com")) {
                    try {
                        String urlPart = videoUrl.substring(videoUrl.indexOf("://") + 3);
                        String bucketPart = urlPart.substring(0, urlPart.indexOf("."));
                        outputBucket = bucketPart;
                        log.info("버킷을 URL에서 추출. Asset ID: {}, OutputBucket: {}", asset.getId(), outputBucket);
                    } catch (Exception e) {
                        log.warn("URL에서 버킷 추출 실패. Asset ID: {}, URL: {}", asset.getId(), videoUrl);
                        outputBucket = bucketName;
                    }
                } else {
                    outputBucket = bucketName;
                }
                log.warn("Asset {} has no outputBucket or inputBucket, using bucket: {}",
                        assetId, outputBucket);
            }

            // Storage Provider 가져오기
            StorageProvider storageProvider = storageProviderFactory.getProvider(storageProviderName);

            // 비디오 다운로드
            Path tempVideoPath = downloadAssetVideo(asset, videoUrl, storageProvider, outputBucket);

            // 썸네일 생성
            generateThumbnailWithStorage(asset, tempVideoPath, storageProvider, outputBucket, cdnProviderName);

            // 임시 파일 정리
            Files.deleteIfExists(tempVideoPath);

            log.info("Thumbnail generated for asset. AssetId: {}", assetId);

        } catch (Exception e) {
            log.error("Failed to generate thumbnail for asset. AssetId: {}", assetId, e);
            // 에러 발생 시 Asset 상태 업데이트
            assetRepository.findById(assetId).ifPresent(a -> {
                a.setStatus("failed");
                assetRepository.save(a);
            });
        }
    }

    private void generateThumbnailWithStorage(
            Asset asset,
            Path videoPath,
            StorageProvider storageProvider,
            String outputBucket,
            String cdnProvider) throws Exception {
        Path thumbnailPath = Paths.get(tempDir).resolve("thumbnail_" + asset.getId() + ".jpg");

        // FFmpeg로 썸네일 생성 (첫 프레임 - 0초)
        ProcessBuilder pb = new ProcessBuilder(
                ffmpegPath,
                "-i", videoPath.toString(),
                "-ss", "00:00:00",
                "-vframes", "1",
                "-q:v", "2",
                thumbnailPath.toString());

        Process process = pb.start();
        process.waitFor();

        if (process.exitValue() == 0 && Files.exists(thumbnailPath)) {
            // 썸네일을 Output Bucket에 업로드:
            // users/{userId}/assets/{category}/{assetId}/thumbnails/{assetId}.jpg
            String category = getCategory(asset);
            String s3Key = String.format("users/%d/assets/%s/%d/thumbnails/%d.jpg",
                    asset.getUser().getId(), category, asset.getId(), asset.getId());

            // outputBucket 검증 (이미 generateThumbnailForAsset에서 처리되었지만 안전장치)
            if (outputBucket == null || outputBucket.isEmpty()) {
                throw new RuntimeException("Output bucket이 설정되지 않았습니다. AssetId: " + asset.getId());
            }
            String bucket = outputBucket;

            try {
                log.info("썸네일 파일 업로드 중. Asset ID: {}, S3Key: {}, Bucket: {}",
                        asset.getId(), s3Key, bucket);
                String thumbnailUrl = storageProvider.uploadFile(bucket, s3Key, thumbnailPath, "image/jpeg");
                log.info("썸네일 파일 업로드 완료. Asset ID: {}, ThumbnailUrl: {}", asset.getId(), thumbnailUrl);

                // DB에 저장할 때는 S3 URL만 저장 (CloudFront URL 아님)
                // thumbnailUrl은 이미 S3 URL이므로 그대로 저장
                asset.setS3ThumbnailUrl(thumbnailUrl);
                assetRepository.save(asset);

                Files.delete(thumbnailPath);
                log.info("Thumbnail uploaded successfully. AssetId: {}, ThumbnailUrl: {}", asset.getId(), thumbnailUrl);
            } catch (Exception e) {
                log.error("Failed to upload thumbnail. Asset ID: {}, S3Key: {}, Bucket: {}, Error: {}",
                        asset.getId(), s3Key, bucket, e.getMessage(), e);
                Files.deleteIfExists(thumbnailPath);
                throw new RuntimeException(
                        String.format("썸네일 업로드 실패. Asset ID: %d, S3Key: %s, Bucket: %s, Error: %s",
                                asset.getId(), s3Key, bucket, e.getMessage()),
                        e);
            }
        } else {
            // FFmpeg 실패 시 에러 로그 출력
            BufferedReader errorReader = new BufferedReader(new InputStreamReader(process.getErrorStream()));
            StringBuilder errorOutput = new StringBuilder();
            String line;
            while ((line = errorReader.readLine()) != null) {
                errorOutput.append(line).append("\n");
            }
            log.error("FFmpeg failed to generate thumbnail. AssetId: {}, Exit code: {}, Error: {}",
                    asset.getId(), process.exitValue(), errorOutput.toString());
            throw new RuntimeException("FFmpeg failed to generate thumbnail. Exit code: " + process.exitValue());
        }
    }

    private void convertToHLSWithStorage(
            Asset asset,
            Path videoPath,
            StorageProvider storageProvider,
            String outputBucket,
            String cdnProvider) throws Exception {
        // outputBucket 검증
        if (outputBucket == null || outputBucket.isEmpty()) {
            // outputBucket이 없으면 inputBucket 사용
            outputBucket = asset.getInputBucket();
        }
        if (outputBucket == null || outputBucket.isEmpty()) {
            // inputBucket도 없으면 기본 버킷 사용
            outputBucket = bucketName;
            log.warn("Asset {} has no outputBucket or inputBucket for HLS conversion, using default bucket: {}",
                    asset.getId(), bucketName);
        }

        log.info("Starting HLS conversion. Asset ID: {}, OutputBucket: {}, Provider: {}",
                asset.getId(), outputBucket, storageProvider.getProviderName());

        String[] qualities = hlsQualities.split(",");
        List<String> playlistUrls = new ArrayList<>();

        for (String quality : qualities) {
            try {
                String qualityStr = quality.trim() + "p";
                Path hlsDir = Paths.get(tempDir).resolve("hls_" + asset.getId() + "_" + qualityStr);
                Files.createDirectories(hlsDir);

                String outputPattern = hlsDir.resolve("segment_%03d.ts").toString();
                String playlistPath = hlsDir.resolve("playlist.m3u8").toString();

                // FFmpeg로 HLS 변환
                List<String> command = new ArrayList<>();
                command.add(ffmpegPath);
                command.add("-i");
                command.add(videoPath.toString());
                command.add("-c:v");
                command.add("libx264");
                command.add("-c:a");
                command.add("aac");
                command.add("-hls_time");
                command.add(String.valueOf(hlsSegmentDuration));
                command.add("-hls_playlist_type");
                command.add("vod");
                command.add("-hls_segment_filename");
                command.add(outputPattern);

                if (!quality.trim().equals("1080")) {
                    command.add("-vf");
                    command.add("scale=-2:" + quality.trim());
                }

                command.add(playlistPath);

                ProcessBuilder pb = new ProcessBuilder(command);
                Process process = pb.start();
                process.waitFor();

                if (process.exitValue() == 0) {
                    // HLS 파일들을 Output Bucket에 업로드
                    String playlistUrl = uploadHLSFilesWithStorage(asset, hlsDir, qualityStr, storageProvider,
                            outputBucket, cdnProvider);
                    playlistUrls.add(playlistUrl);
                } else {
                    try (BufferedReader errorReader = new BufferedReader(
                            new InputStreamReader(process.getErrorStream()))) {
                        String errorOutput = errorReader.lines().collect(java.util.stream.Collectors.joining("\n"));
                        log.error("FFmpeg failed for quality {}: {}. Asset ID: {}", qualityStr, errorOutput,
                                asset.getId());
                    }
                }
            } catch (Exception e) {
                log.error("Failed to convert HLS for quality {}: {}. Asset ID: {}", quality.trim(), e.getMessage(),
                        asset.getId(), e);
                // 개별 품질 변환 실패는 계속 진행 (다른 품질은 성공할 수 있음)
            }
        }

        // 마스터 플레이리스트 생성 및 업로드
        if (!playlistUrls.isEmpty()) {
            try {
                String masterPlaylistUrl = createMasterPlaylistWithStorage(asset, playlistUrls, storageProvider,
                        outputBucket, cdnProvider);
                asset.setHlsPlaylistUrl(masterPlaylistUrl);
                asset.setVideoEncodingType("hls");
                assetRepository.save(asset);
                log.info("HLS conversion completed successfully. Asset ID: {}, Master Playlist: {}",
                        asset.getId(), masterPlaylistUrl);
            } catch (Exception e) {
                log.error("Failed to create master playlist. Asset ID: {}", asset.getId(), e);
                throw new RuntimeException("마스터 플레이리스트 생성 실패: " + e.getMessage(), e);
            }
        } else {
            log.warn("No HLS playlists were created. Asset ID: {}", asset.getId());
            throw new RuntimeException("HLS 변환 실패: 모든 품질 변환이 실패했습니다.");
        }
    }

    private String uploadHLSFilesWithStorage(
            Asset asset,
            Path hlsDir,
            String quality,
            StorageProvider storageProvider,
            String outputBucket,
            String cdnProvider) throws Exception {
        // HLS 파일들을 S3에 업로드: users/{userId}/assets/{category}/{assetId}/hls/{quality}/
        String category = getCategory(asset);
        String baseKey = String.format("users/%d/assets/%s/%d/hls/%s/",
                asset.getUser().getId(), category, asset.getId(), quality);

        log.info("DEBUG: Worker HLS 업로드 시작 - AssetId: {}, Quality: {}, Bucket: {}, BaseKey: {}", 
                asset.getId(), quality, outputBucket, baseKey);

        // 플레이리스트 파일 경로
        Path playlistPath = hlsDir.resolve("playlist.m3u8");
        String playlistKey = baseKey + "playlist.m3u8";

        // 플레이리스트 URL 생성 (DB 저장용 S3 URL)
        String playlistS3Url = storageProvider.getS3Url(outputBucket, playlistKey);
        log.info("DEBUG: Worker 생성된 플레이리스트 S3 URL: {}", playlistS3Url);

        // 플레이리스트 파일 읽기 및 세그먼트 URL을 절대 URL로 변환
        if (Files.exists(playlistPath)) {
            String playlistContent = Files.readString(playlistPath);
            log.info("DEBUG: Worker 원본 playlist.m3u8 내용 (처음 500자): {}",
                    playlistContent.length() > 500 ? playlistContent.substring(0, 500) : playlistContent);

            // 세그먼트 파일명을 절대 URL로 변환 (줄 단위로 처리)
            // DB 저장용이므로 S3 URL 사용
            String baseSegmentUrl = playlistS3Url.substring(0, playlistS3Url.lastIndexOf('/') + 1);
            log.info("DEBUG: Worker 세그먼트 베이스 URL: {}", baseSegmentUrl);

            // 각 줄을 처리하여 세그먼트 파일명을 절대 URL로 변환
            String[] lines = playlistContent.split("\n");
            StringBuilder modifiedContent = new StringBuilder();
            for (String line : lines) {
                String trimmedLine = line.trim();
                // 세그먼트 파일명 패턴 매칭 (segment_XXX.ts)
                if (trimmedLine.matches("^segment_\\d+\\.ts$")) {
                    modifiedContent.append(baseSegmentUrl).append(trimmedLine).append("\n");
                    log.debug("세그먼트 URL 변환: {} -> {}", trimmedLine, baseSegmentUrl + trimmedLine);
                } else {
                    modifiedContent.append(line).append("\n");
                }
            }
            playlistContent = modifiedContent.toString();

            log.info("DEBUG: Worker 수정된 플레이리스트 내용 (처음 500자): {}",
                    playlistContent.length() > 500 ? playlistContent.substring(0, 500) : playlistContent);

            // 수정된 플레이리스트를 임시 파일로 저장
            Path modifiedPlaylistPath = hlsDir.resolve("playlist_modified.m3u8");
            Files.writeString(modifiedPlaylistPath, playlistContent);
            playlistPath = modifiedPlaylistPath;
        }

        // HLS 파일들을 Output Bucket에 업로드 (수정된 플레이리스트 포함)
        int uploadedCount = 0;
        int totalFiles = 0;
        List<String> failedFiles = new ArrayList<>();

        for (java.nio.file.Path path : Files.walk(hlsDir).filter(Files::isRegularFile).toList()) {
            try {
                String fileName = path.getFileName().toString();
                // 수정 전 원본 플레이리스트는 건너뛰기
                if (fileName.equals("playlist.m3u8") && Files.exists(hlsDir.resolve("playlist_modified.m3u8"))) {
                    log.debug("DEBUG: Worker 원본 플레이리스트 건너뛰기: {}", fileName);
                    continue;
                }
                totalFiles++;
                String s3Key = baseKey + fileName;
                log.info("DEBUG: Worker HLS 파일 업로드 중. Asset ID: {}, File: {}, S3Key: {}, Bucket: {}",
                        asset.getId(), fileName, s3Key, outputBucket);
                storageProvider.uploadFile(outputBucket, s3Key, path, getContentType(fileName));
                uploadedCount++;
                log.info("DEBUG: Worker HLS 파일 업로드 완료. Asset ID: {}, File: {}, S3Key: {}",
                        asset.getId(), fileName, s3Key);
            } catch (Exception e) {
                String fileName = path.getFileName().toString();
                failedFiles.add(fileName);
                log.error("DEBUG: Worker Failed to upload HLS file. Asset ID: {}, File: {}, S3Key: {}, Bucket: {}, Error: {}",
                        asset.getId(), fileName, baseKey + fileName, outputBucket, e.getMessage(), e);
                // 업로드 실패는 예외를 던져서 전체 프로세스 실패 처리
                throw new RuntimeException(
                        String.format("HLS 파일 업로드 실패. Asset ID: %d, File: %s, Bucket: %s, Error: %s",
                                asset.getId(), fileName, outputBucket, e.getMessage()),
                        e);
            }
        }

        if (uploadedCount == 0 && totalFiles > 0) {
            throw new RuntimeException(
                    String.format("HLS 파일 업로드 실패: 업로드된 파일이 없습니다. Asset ID: %d, Quality: %s, Total: %d, Failed: %s",
                            asset.getId(), quality, totalFiles, String.join(", ", failedFiles)));
        }

        log.info("DEBUG: Worker HLS 파일 업로드 완료. Asset ID: {}, Quality: {}, Uploaded: {}/{} files",
                asset.getId(), quality, uploadedCount, totalFiles);

        // 수정된 플레이리스트를 올바른 이름으로 업로드
        if (Files.exists(playlistPath) && playlistPath.getFileName().toString().equals("playlist_modified.m3u8")) {
            try {
                log.info("DEBUG: Worker 플레이리스트 파일 업로드 중. Asset ID: {}, PlaylistKey: {}, Bucket: {}",
                        asset.getId(), playlistKey, outputBucket);
                storageProvider.uploadFile(outputBucket, playlistKey, playlistPath, "application/vnd.apple.mpegurl");
                log.info("DEBUG: Worker 플레이리스트 파일 업로드 완료. Asset ID: {}, PlaylistKey: {}",
                        asset.getId(), playlistKey);
                Files.deleteIfExists(playlistPath);
            } catch (Exception e) {
                log.error("DEBUG: Worker Failed to upload playlist file. Asset ID: {}, PlaylistKey: {}, Bucket: {}, Error: {}",
                        asset.getId(), playlistKey, outputBucket, e.getMessage(), e);
                throw new RuntimeException(
                        String.format("플레이리스트 파일 업로드 실패. Asset ID: %d, PlaylistKey: %s, Bucket: %s, Error: %s",
                                asset.getId(), playlistKey, outputBucket, e.getMessage()),
                        e);
            }
        }

        // DB 저장용이므로 S3 URL 반환 (CloudFront URL 아님)
        return playlistS3Url;
    }

    private String createMasterPlaylistWithStorage(
            Asset asset,
            List<String> playlistUrls,
            StorageProvider storageProvider,
            String outputBucket,
            String cdnProvider) throws Exception {
        // 마스터 플레이리스트 생성
        StringBuilder masterPlaylist = new StringBuilder();
        masterPlaylist.append("#EXTM3U\n");
        masterPlaylist.append("#EXT-X-VERSION:3\n");

        String[] qualities = hlsQualities.split(",");
        for (int i = 0; i < playlistUrls.size() && i < qualities.length; i++) {
            // 각 플레이리스트 URL을 CloudFront URL로 변환 (이미 CDN URL이지만 안전을 위해)
            String playlistUrl = playlistUrls.get(i);
            
            log.info("DEBUG: Worker 마스터 플레이리스트 생성 중 - Quality: {}, URL: {}", qualities[i], playlistUrl);
            
            if (playlistUrl != null && (playlistUrl.contains("amazonaws.com") || playlistUrl.contains("s3."))) {
                playlistUrl = s3Service.convertS3UrlToCloudFront(playlistUrl);
            }

            masterPlaylist.append(String.format("#EXT-X-STREAM-INF:BANDWIDTH=%d,RESOLUTION=%dx%d\n",
                    getBandwidth(qualities[i].trim()),
                    getWidth(qualities[i].trim()),
                    getHeight(qualities[i].trim())));
            masterPlaylist.append(playlistUrl).append("\n");
        }

        // 마스터 플레이리스트를 Output Bucket에 업로드:
        // users/{userId}/assets/{assetId}/hls/master.m3u8
        Path masterPlaylistPath = Paths.get(tempDir).resolve("master_" + asset.getId() + ".m3u8");
        Files.write(masterPlaylistPath, masterPlaylist.toString().getBytes());

        // S3 키 경로에 assetId를 포함하여 각 비디오마다 고유한 경로 생성
        String category = getCategory(asset);
        String s3Key = String.format("users/%d/assets/%s/%d/hls/master.m3u8",
                asset.getUser().getId(), category, asset.getId());

        log.info("DEBUG: Worker 마스터 플레이리스트 생성. Asset ID: {}, User ID: {}, Category: {}, S3Key: {}, Bucket: {}, Content:\n{}",
                asset.getId(), asset.getUser().getId(), category, s3Key, outputBucket, masterPlaylist.toString());

        String url;
        try {
            url = storageProvider.uploadFile(outputBucket, s3Key, masterPlaylistPath,
                    "application/vnd.apple.mpegurl");
            log.info("DEBUG: Worker 마스터 플레이리스트 업로드 완료. Asset ID: {}, URL: {}", asset.getId(), url);
            Files.delete(masterPlaylistPath);
        } catch (Exception e) {
            log.error("DEBUG: Worker Failed to upload master playlist. Asset ID: {}, S3Key: {}, Bucket: {}, Error: {}",
                    asset.getId(), s3Key, outputBucket, e.getMessage(), e);
            Files.deleteIfExists(masterPlaylistPath);
            throw new RuntimeException(
                    String.format("마스터 플레이리스트 업로드 실패. Asset ID: %d, S3Key: %s, Bucket: %s, Error: %s",
                            asset.getId(), s3Key, outputBucket, e.getMessage()),
                    e);
        }

        // DB 저장용이므로 S3 URL 반환 (CloudFront URL 아님)
        // url은 이미 S3 URL이므로 그대로 반환
        log.info("DEBUG: Worker 마스터 플레이리스트 S3 URL 반환. Asset ID: {}, S3 URL: {}", asset.getId(), url);
        return url;
    }

    private String uploadThumbnail(Asset asset, Path thumbnailPath) throws Exception {
        // S3에 썸네일 업로드:
        // users/{userId}/assets/{category}/{assetId}/thumbnails/{assetId}.jpg
        String category = getCategory(asset);
        String s3Key = String.format("users/%d/assets/%s/%d/thumbnails/%d.jpg",
                asset.getUser().getId(), category, asset.getId(), asset.getId());

        String url = s3Service.uploadFileToS3(thumbnailPath, s3Key, "image/jpeg");
        Files.delete(thumbnailPath);

        return url;
    }

    private String uploadHLSFiles(Asset asset, Path hlsDir, String quality) throws Exception {
        // HLS 파일들을 S3에 업로드: users/{userId}/assets/{category}/{assetId}/hls/{quality}/
        String category = getCategory(asset);
        String baseKey = String.format("users/%d/assets/%s/%d/hls/%s/",
                asset.getUser().getId(), category, asset.getId(), quality);

        // 플레이리스트 파일 경로
        Path playlistPath = hlsDir.resolve("playlist.m3u8");
        String playlistKey = baseKey + "playlist.m3u8";

        // 플레이리스트 URL 생성 (DB 저장용 S3 URL)
        String playlistUrl = s3Service.getS3Url(playlistKey);

        // 플레이리스트 파일 읽기 및 세그먼트 URL을 절대 URL로 변환
        if (Files.exists(playlistPath)) {
            String playlistContent = Files.readString(playlistPath);
            // 세그먼트 파일명을 절대 URL로 변환 (줄 단위로 처리)
            String baseSegmentUrl = playlistUrl.substring(0, playlistUrl.lastIndexOf('/') + 1);
            // segment_XXX.ts 패턴을 절대 URL로 변환 (줄 시작이 아닌 경우도 처리)
            playlistContent = playlistContent.replaceAll("(?m)^(segment_\\d+\\.ts)$", baseSegmentUrl + "$1");
            // 수정된 플레이리스트를 임시 파일로 저장
            Path modifiedPlaylistPath = hlsDir.resolve("playlist_modified.m3u8");
            Files.writeString(modifiedPlaylistPath, playlistContent);
            playlistPath = modifiedPlaylistPath;
        }

        // 모든 .ts와 .m3u8 파일 업로드 (수정된 플레이리스트 포함)
        Files.walk(hlsDir).forEach(path -> {
            if (Files.isRegularFile(path)) {
                try {
                    String fileName = path.getFileName().toString();
                    // 수정 전 원본 플레이리스트는 건너뛰기
                    if (fileName.equals("playlist.m3u8") && Files.exists(hlsDir.resolve("playlist_modified.m3u8"))) {
                        return;
                    }
                    String s3Key = baseKey + fileName;
                    s3Service.uploadFileToS3(path, s3Key, getContentType(fileName));
                } catch (Exception e) {
                    log.error("Failed to upload HLS file: {}", e.getMessage());
                }
            }
        });

        // 수정된 플레이리스트를 올바른 이름으로 업로드
        if (Files.exists(playlistPath) && playlistPath.getFileName().toString().equals("playlist_modified.m3u8")) {
            s3Service.uploadFileToS3(playlistPath, playlistKey, "application/vnd.apple.mpegurl");
            Files.deleteIfExists(playlistPath);
        }

        return playlistUrl;
    }

    private String createMasterPlaylist(Asset asset, List<String> playlistUrls) throws Exception {
        // 마스터 플레이리스트 생성
        StringBuilder masterPlaylist = new StringBuilder();
        masterPlaylist.append("#EXTM3U\n");
        masterPlaylist.append("#EXT-X-VERSION:3\n");

        String[] qualities = hlsQualities.split(",");
        for (int i = 0; i < playlistUrls.size() && i < qualities.length; i++) {
            // 각 플레이리스트 URL 사용 (이미 S3 URL)
            String playlistUrl = playlistUrls.get(i);

            masterPlaylist.append(String.format("#EXT-X-STREAM-INF:BANDWIDTH=%d,RESOLUTION=%dx%d\n",
                    getBandwidth(qualities[i].trim()),
                    getWidth(qualities[i].trim()),
                    getHeight(qualities[i].trim())));
            masterPlaylist.append(playlistUrl).append("\n");
        }

        // 마스터 플레이리스트를 S3에 업로드: users/{userId}/assets/{assetId}/hls/master.m3u8
        Path masterPlaylistPath = Paths.get(tempDir).resolve("master_" + asset.getId() + ".m3u8");
        Files.write(masterPlaylistPath, masterPlaylist.toString().getBytes());

        // S3 키 경로에 assetId를 포함하여 각 비디오마다 고유한 경로 생성
        String category = getCategory(asset);
        String s3Key = String.format("users/%d/assets/%s/%d/hls/master.m3u8",
                asset.getUser().getId(), category, asset.getId());

        log.info("마스터 플레이리스트 업로드. Asset ID: {}, Category: {}, S3Key: {}", asset.getId(), category, s3Key);
        String url = s3Service.uploadFileToS3(masterPlaylistPath, s3Key, "application/vnd.apple.mpegurl");
        Files.delete(masterPlaylistPath);

        // DB 저장용이므로 S3 URL 반환 (CloudFront URL 아님)
        log.info("마스터 플레이리스트 업로드 완료. Asset ID: {}, S3 URL: {}", asset.getId(), url);
        return url;
    }

    private String getContentType(String fileName) {
        if (fileName.endsWith(".ts"))
            return "video/mp2t";
        if (fileName.endsWith(".m3u8"))
            return "application/vnd.apple.mpegurl";
        return "application/octet-stream";
    }

    private int getBandwidth(String quality) {
        switch (quality) {
            case "1080":
                return 5000000;
            case "720":
                return 3000000;
            case "480":
                return 1500000;
            case "360":
                return 800000;
            default:
                return 1000000;
        }
    }

    private int getWidth(String quality) {
        switch (quality) {
            case "1080":
                return 1920;
            case "720":
                return 1280;
            case "480":
                return 854;
            case "360":
                return 640;
            default:
                return 1280;
        }
    }

    private int getHeight(String quality) {
        switch (quality) {
            case "1080":
                return 1080;
            case "720":
                return 720;
            case "480":
                return 480;
            case "360":
                return 360;
            default:
                return 720;
        }
    }

    /**
     * Asset 엔티티를 위한 HLS 변환 및 메타데이터 추출
     * AI 생성 비디오에 HLS 멀티비트레이트 인코딩 적용
     */
    @Async("videoProcessingExecutor")
    public void processAsset(Asset assetParam) {
        try {
            // Optimistic Locking 방지를 위해 최신 엔티티 조회
            Asset asset = assetRepository.findById(assetParam.getId())
                    .orElseThrow(() -> new RuntimeException("Asset not found: " + assetParam.getId()));

            log.info("Processing asset video: {}", asset.getId());

            // 비디오 모드가 아니면 처리하지 않음
            if (!"video".equals(asset.getMode())) {
                log.warn("Asset is not a video. AssetId: {}, Mode: {}", asset.getId(), asset.getMode());
                return;
            }

            // 중복 처리 방지: 이미 HLS 변환이 완료된 경우 건너뛰기
            if (asset.getHlsPlaylistUrl() != null && !asset.getHlsPlaylistUrl().isEmpty()) {
                log.info(
                        "Asset video already has HLS playlist. AssetId: {}, HlsPlaylistUrl: {}. Skipping duplicate processing.",
                        asset.getId(), asset.getHlsPlaylistUrl());
                return;
            }

            // 중복 처리 방지: 이미 HLS 인코딩이 완료된 경우 건너뛰기
            if ("hls".equals(asset.getVideoEncodingType())) {
                log.info(
                        "Asset video already encoded as HLS. AssetId: {}, VideoEncodingType: {}. Skipping duplicate processing.",
                        asset.getId(), asset.getVideoEncodingType());
                return;
            }

            // 중복 처리 방지는 HLS 관련 필드로만 체크 (status 필드는 사용하지 않음)
            // status 필드를 업데이트하면 다른 곳에서 동시에 업데이트할 때 ObjectOptimisticLockingFailureException
            // 발생
            log.info("Starting HLS conversion for asset. AssetId: {}", asset.getId());

            // S3 파일 URL이 없으면 처리하지 않음
            String videoUrl = asset.getS3FileUrl() != null ? asset.getS3FileUrl() : asset.getFileUrl();
            if (videoUrl == null || videoUrl.isEmpty()) {
                log.warn("Asset video URL is empty. AssetId: {}", asset.getId());
                asset.setStatus("failed");
                assetRepository.save(asset);
                return;
            }

            // Storage Provider 선택
            String storageProviderName = asset.getStorageProvider() != null ? asset.getStorageProvider() : "aws";
            String cdnProviderName = asset.getCdnProvider() != null ? asset.getCdnProvider() : "aws";

            // outputBucket 결정: Asset의 outputBucket > inputBucket > 기본 버킷 순서
            String outputBucket = asset.getOutputBucket();
            if (outputBucket == null || outputBucket.isEmpty()) {
                outputBucket = asset.getInputBucket();
            }
            if (outputBucket == null || outputBucket.isEmpty()) {
                // S3 URL에서 버킷 추출 시도
                if (videoUrl != null && videoUrl.contains("amazonaws.com")) {
                    try {
                        String urlPart = videoUrl.substring(videoUrl.indexOf("://") + 3);
                        String bucketPart = urlPart.substring(0, urlPart.indexOf("."));
                        outputBucket = bucketPart;
                        log.info("버킷을 URL에서 추출. Asset ID: {}, OutputBucket: {}", asset.getId(), outputBucket);
                    } catch (Exception e) {
                        log.warn("URL에서 버킷 추출 실패. Asset ID: {}, URL: {}", asset.getId(), videoUrl);
                        outputBucket = bucketName;
                    }
                } else {
                    outputBucket = bucketName;
                }
                log.info("Asset {} has no outputBucket or inputBucket, using bucket: {}",
                        asset.getId(), outputBucket);

                // Asset에 버킷 정보 저장 (다음번에는 DB에서 바로 사용)
                asset.setInputBucket(outputBucket);
                asset.setOutputBucket(outputBucket);
                assetRepository.save(asset);
            }

            // Storage Provider 가져오기
            StorageProvider storageProvider = storageProviderFactory.getProvider(storageProviderName);

            // 1. 원본 비디오 다운로드
            Path tempVideoPath = downloadAssetVideo(asset, videoUrl, storageProvider, outputBucket);

            // 2. 썸네일 생성 및 업로드 (StorageProvider 사용)
            generateThumbnailWithStorage(asset, tempVideoPath, storageProvider, outputBucket, cdnProviderName);

            // 3. HLS 변환 및 업로드 (StorageProvider 사용)
            convertToHLSWithStorage(asset, tempVideoPath, storageProvider, outputBucket, cdnProviderName);

            // 4. 임시 파일 정리
            cleanupTempFiles(tempVideoPath);

            // 5. 처리 완료 상태 업데이트 (최신 엔티티를 다시 조회하여 업데이트)
            try {
                Asset latestAsset = assetRepository.findById(asset.getId())
                        .orElseThrow(() -> new RuntimeException("Asset not found: " + asset.getId()));
                latestAsset.setStatus("ready");
                latestAsset.setVideoEncodingType("hls");
                assetRepository.save(latestAsset);
                log.info("Asset video status updated to ready. AssetId: {}", asset.getId());
            } catch (Exception e) {
                log.warn("Failed to update asset status to ready. AssetId: {}. Error: {}", asset.getId(),
                        e.getMessage());
                // 상태 업데이트 실패해도 HLS 파일은 이미 업로드되었으므로 계속 진행
            }

            log.info("Asset video processing completed: {}", asset.getId());

        } catch (Exception e) {
            log.error("Asset video processing failed: {}", e.getMessage(), e);
            // Asset 처리 실패 시 상태 업데이트
            try {
                Asset failedAsset = assetRepository.findById(assetParam.getId()).orElse(null);
                if (failedAsset != null) {
                    failedAsset.setStatus("failed");
                    assetRepository.save(failedAsset);
                }
            } catch (Exception ex) {
                log.error("Failed to update asset status to failed. AssetId: {}", assetParam.getId(), ex);
            }
            // Asset 처리 실패해도 원본 파일은 유지
        }
    }

    private Path downloadAssetVideo(Asset asset, String videoUrl, StorageProvider storageProvider, String bucketName)
            throws Exception {
        Path tempDirPath = Paths.get(tempDir);
        if (!Files.exists(tempDirPath)) {
            Files.createDirectories(tempDirPath);
        }

        Path videoPath = tempDirPath.resolve("asset_" + asset.getId() + ".mp4");

        try {
            // URL에서 S3 키 추출
            String s3Key = s3Service.extractKeyFromUrl(videoUrl);
            log.info("비디오 다운로드 시작. Asset ID: {}, S3Key: {}, Bucket: {}", asset.getId(), s3Key, bucketName);

            // StorageProvider를 사용하여 파일 다운로드
            try (java.io.InputStream inputStream = storageProvider.downloadFile(bucketName, s3Key)) {
                Files.copy(inputStream, videoPath, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }

            log.info("비디오 다운로드 완료. Asset ID: {}, FileSize: {} bytes", asset.getId(), Files.size(videoPath));
        } catch (Exception e) {
            log.error("비디오 다운로드 실패. Asset ID: {}, URL: {}, Bucket: {}, Error: {}",
                    asset.getId(), videoUrl, bucketName, e.getMessage(), e);
            // 레거시 방식으로 폴백 (S3Service 사용 - CloudFront URL도 처리 가능)
            try {
                log.info("레거시 방식으로 비디오 다운로드 재시도. Asset ID: {}", asset.getId());
                byte[] videoData = s3Service.downloadFile(videoUrl);
                Files.write(videoPath, videoData);
                log.info("레거시 방식으로 비디오 다운로드 완료. Asset ID: {}", asset.getId());
            } catch (Exception fallbackException) {
                log.error("레거시 방식으로도 비디오 다운로드 실패. Asset ID: {}, Error: {}",
                        asset.getId(), fallbackException.getMessage(), fallbackException);
                throw new RuntimeException("비디오 다운로드 실패: " + e.getMessage(), e);
            }
        }

        return videoPath;
    }

    /**
     * Asset 썸네일 생성 (S3Service 사용, 레거시 방식)
     */
    public void generateAssetThumbnail(Asset asset, Path videoPath) throws Exception {
        Path thumbnailPath = Paths.get(tempDir).resolve("thumbnail_asset_" + asset.getId() + ".jpg");

        // FFmpeg로 썸네일 생성 (첫 프레임 - 0초)
        ProcessBuilder pb = new ProcessBuilder(
                ffmpegPath,
                "-i", videoPath.toString(),
                "-ss", "00:00:00",
                "-vframes", "1",
                "-q:v", "2",
                thumbnailPath.toString());

        Process process = pb.start();
        process.waitFor();

        if (process.exitValue() == 0 && Files.exists(thumbnailPath)) {
            // 썸네일을 S3에 업로드 (Asset용 경로:
            // users/{userId}/assets/{category}/{assetId}/thumbnails/{assetId}.jpg)
            String category = getCategory(asset);
            String s3Key = String.format("users/%d/assets/%s/%d/thumbnails/%d.jpg",
                    asset.getUser().getId(), category, asset.getId(), asset.getId());

            String thumbnailUrl = s3Service.uploadFileToS3(thumbnailPath, s3Key, "image/jpeg");

            // Asset 엔티티에 썸네일 URL 저장
            asset.setS3ThumbnailUrl(thumbnailUrl);
            assetRepository.save(asset);

            Files.delete(thumbnailPath);
            log.info("Asset thumbnail generated and uploaded. AssetId: {}, ThumbnailUrl: {}",
                    asset.getId(), thumbnailUrl);
        } else {
            log.warn("Failed to generate thumbnail for asset: {}", asset.getId());
        }
    }

    private void convertAssetToHLS(Asset asset, Path videoPath) throws Exception {
        String[] qualities = hlsQualities.split(",");
        List<String> playlistUrls = new ArrayList<>();

        for (String quality : qualities) {
            String qualityStr = quality.trim() + "p";
            Path hlsDir = Paths.get(tempDir).resolve("hls_asset_" + asset.getId() + "_" + qualityStr);
            Files.createDirectories(hlsDir);

            String outputPattern = hlsDir.resolve("segment_%03d.ts").toString();
            String playlistPath = hlsDir.resolve("playlist.m3u8").toString();

            // FFmpeg로 HLS 변환
            List<String> command = new ArrayList<>();
            command.add(ffmpegPath);
            command.add("-i");
            command.add(videoPath.toString());
            command.add("-c:v");
            command.add("libx264");
            command.add("-c:a");
            command.add("aac");
            command.add("-hls_time");
            command.add(String.valueOf(hlsSegmentDuration));
            command.add("-hls_playlist_type");
            command.add("vod");
            command.add("-hls_segment_filename");
            command.add(outputPattern);

            if (!quality.equals("1080")) {
                command.add("-vf");
                command.add("scale=-2:" + quality);
            }

            command.add(playlistPath);

            ProcessBuilder pb = new ProcessBuilder(command);
            Process process = pb.start();
            process.waitFor();

            if (process.exitValue() == 0) {
                // HLS 파일들을 S3에 업로드
                String playlistUrl = uploadAssetHLSFiles(asset, hlsDir, qualityStr);
                playlistUrls.add(playlistUrl);
            }
        }

        // 마스터 플레이리스트 생성
        if (!playlistUrls.isEmpty()) {
            String masterPlaylistUrl = createAssetMasterPlaylist(asset, playlistUrls);
            asset.setHlsPlaylistUrl(masterPlaylistUrl);
            assetRepository.save(asset);
            log.info("Asset HLS conversion completed. AssetId: {}, MasterPlaylistUrl: {}",
                    asset.getId(), masterPlaylistUrl);
        }
    }

    private String uploadAssetHLSFiles(Asset asset, Path hlsDir, String qualityStr) throws Exception {
        String category = getCategory(asset);
        String baseKey = String.format("users/%d/assets/%s/%d/hls/%s/",
                asset.getUser().getId(), category, asset.getId(), qualityStr);
        
        log.info("DEBUG: HLS 업로드 시작 - AssetId: {}, Quality: {}, BaseKey: {}", 
                asset.getId(), qualityStr, baseKey);

        // 플레이리스트 파일 경로
        Path playlistPath = hlsDir.resolve("playlist.m3u8");
        String playlistKey = baseKey + "playlist.m3u8";

        // 플레이리스트 URL 생성 (DB 저장용 S3 URL)
        String playlistUrl = s3Service.getS3Url(playlistKey);
        log.info("DEBUG: 생성된 플레이리스트 S3 URL: {}", playlistUrl);

        // 플레이리스트 파일 읽기 및 세그먼트 URL을 절대 URL로 변환
        if (Files.exists(playlistPath)) {
            String playlistContent = Files.readString(playlistPath);
            log.info("DEBUG: 원본 playlist.m3u8 내용 (처음 100자): {}", 
                    playlistContent.length() > 100 ? playlistContent.substring(0, 100) : playlistContent);

            // 세그먼트 파일명을 절대 URL로 변환 (줄 단위로 처리)
            String baseSegmentUrl = playlistUrl.substring(0, playlistUrl.lastIndexOf('/') + 1);
            log.info("DEBUG: 세그먼트용 Base URL: {}", baseSegmentUrl);

            // segment_XXX.ts 패턴을 절대 URL로 변환 (줄 시작이 아닌 경우도 처리)
            playlistContent = playlistContent.replaceAll("(?m)^(segment_\\d+\\.ts)$", baseSegmentUrl + "$1");
            
            // 수정된 플레이리스트를 임시 파일로 저장
            Path modifiedPlaylistPath = hlsDir.resolve("playlist_modified.m3u8");
            Files.writeString(modifiedPlaylistPath, playlistContent);
            playlistPath = modifiedPlaylistPath;
            
            log.info("DEBUG: 수정된 플레이리스트 저장됨: {}", modifiedPlaylistPath);
        } else {
            log.warn("DEBUG: 플레이리스트 파일이 존재하지 않음! Path: {}", playlistPath);
        }

        // HLS 파일들을 S3에 업로드 (수정된 플레이리스트 포함)
        Files.walk(hlsDir)
                .filter(Files::isRegularFile)
                .forEach(path -> {
                    try {
                        String fileName = path.getFileName().toString();
                        // 수정 전 원본 플레이리스트는 건너뛰기
                        if (fileName.equals("playlist.m3u8")
                                && Files.exists(hlsDir.resolve("playlist_modified.m3u8"))) {
                            log.debug("DEBUG: 원본 플레이리스트 건너뛰기: {}", fileName);
                            return;
                        }
                        String s3Key = baseKey + fileName;
                        String contentType = getContentType(fileName);
                        
                        log.info("DEBUG: 파일 업로드 시도 - AssetId: {}, File: {}, S3Key: {}, ContentType: {}", 
                                asset.getId(), fileName, s3Key, contentType);
                                
                        String uploadedUrl = s3Service.uploadFileToS3(path, s3Key, contentType);
                        log.info("DEBUG: 파일 업로드 완료 - URL: {}", uploadedUrl);
                        
                    } catch (Exception e) {
                        log.error("DEBUG: HLS 파일 업로드 실패 - AssetId: {}, File: {}, Error: {}", 
                                asset.getId(), path, e.getMessage(), e);
                    }
                });

        // 수정된 플레이리스트를 올바른 이름으로 업로드
        if (Files.exists(playlistPath) && playlistPath.getFileName().toString().equals("playlist_modified.m3u8")) {
            log.info("DEBUG: 최종 플레이리스트 업로드 시도 - Key: {}", playlistKey);
            String finalUrl = s3Service.uploadFileToS3(playlistPath, playlistKey, "application/vnd.apple.mpegurl");
            log.info("DEBUG: 최종 플레이리스트 업로드 완료 - URL: {}", finalUrl);
            Files.deleteIfExists(playlistPath);
        }

        return playlistUrl;
    }

    private String createAssetMasterPlaylist(Asset asset, List<String> playlistUrls) throws Exception {
        StringBuilder masterPlaylist = new StringBuilder();
        masterPlaylist.append("#EXTM3U\n");
        masterPlaylist.append("#EXT-X-VERSION:3\n");

        String[] qualities = hlsQualities.split(",");
        for (int i = 0; i < playlistUrls.size() && i < qualities.length; i++) {
            // 각 플레이리스트 URL 사용 (이미 S3 URL)
            String playlistUrl = playlistUrls.get(i);
            
            log.info("DEBUG: 마스터 플레이리스트 생성 중 - Quality: {}, URL: {}", qualities[i], playlistUrl);

            masterPlaylist.append(String.format("#EXT-X-STREAM-INF:BANDWIDTH=%d,RESOLUTION=%dx%d\n",
                    getBandwidth(qualities[i].trim()),
                    getWidth(qualities[i].trim()),
                    getHeight(qualities[i].trim())));
            masterPlaylist.append(playlistUrl).append("\n");
        }

        // 마스터 플레이리스트를 S3에 업로드
        // 각 assetId마다 고유한 경로에 저장되도록 assetId를 경로에 포함
        Path masterPlaylistPath = Paths.get(tempDir).resolve("master_asset_" + asset.getId() + ".m3u8");
        Files.write(masterPlaylistPath, masterPlaylist.toString().getBytes());

        // S3 키 경로에 assetId를 포함하여 각 비디오마다 고유한 경로 생성
        String category = getCategory(asset);
        String s3Key = String.format("users/%d/assets/%s/%d/hls/master.m3u8",
                asset.getUser().getId(), category, asset.getId());

        log.info("DEBUG: 마스터 플레이리스트 업로드 (Asset). Asset ID: {}, Category: {}, S3Key: {}, Content:\n{}", 
                asset.getId(), category, s3Key, masterPlaylist.toString());
        
        String url = s3Service.uploadFileToS3(masterPlaylistPath, s3Key, "application/vnd.apple.mpegurl");
        Files.delete(masterPlaylistPath);

        log.info("DEBUG: 마스터 플레이리스트 업로드 완료 (Asset). Asset ID: {}, S3 URL: {}", asset.getId(), url);
        return url;
    }

    private void cleanupTempFiles(Path videoPath) {
        try {
            Files.deleteIfExists(videoPath);
            // HLS 디렉토리도 정리
            Path parent = videoPath.getParent();
            if (parent != null) {
                Files.walk(parent)
                        .filter(path -> path.toString().contains("hls_"))
                        .forEach(path -> {
                            try {
                                if (Files.isDirectory(path)) {
                                    Files.walk(path)
                                            .sorted((a, b) -> -a.compareTo(b))
                                            .forEach(p -> {
                                                try {
                                                    Files.delete(p);
                                                } catch (Exception e) {
                                                    log.warn("Failed to delete temp file: {}", p);
                                                }
                                            });
                                } else {
                                    Files.delete(path);
                                }
                            } catch (Exception e) {
                                log.warn("Failed to cleanup: {}", e.getMessage());
                            }
                        });
            }
        } catch (Exception e) {
            log.warn("Failed to cleanup temp files: {}", e.getMessage());
        }
    }
}
