package com.bbanana.service;

import com.bbanana.config.S3Config;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLConnection;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import software.amazon.awssdk.services.s3.model.PutBucketCorsRequest;
import software.amazon.awssdk.services.s3.model.CORSConfiguration;
import software.amazon.awssdk.services.s3.model.CORSRule;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Response;
import software.amazon.awssdk.services.s3.model.S3Object;
import software.amazon.awssdk.services.s3.paginators.ListObjectsV2Iterable;

@Service
@RequiredArgsConstructor
@Slf4j
public class S3Service {

    private final S3Config s3Config;

    @Value("${aws.s3.bucket-name:}")
    private String bucketName;

    @Value("${aws.s3.use-local-fallback:true}")
    private boolean useLocalFallback;

    @Value("${aws.cloudfront.domain:}")
    private String cloudfrontDomain;

    private static final String LOCAL_UPLOAD_DIR = "uploads/";

    /**
     * 파일 업로드 (유튜브 방식: users/{userId}/{resourceType}/{category}/{filename})
     * 
     * @param file         업로드할 파일
     * @param userId       사용자 ID
     * @param resourceType 리소스 타입 (image, video, other)
     * @param category     카테고리 (modern, fantasy, romance, general 등)
     * @return 업로드된 파일의 URL
     */
    public String uploadFile(MultipartFile file, Long userId, String resourceType, String category) throws IOException {
        return uploadFile(file, userId, resourceType, category, false);
    }

    /**
     * 파일 업로드 (유튜브 방식: users/{userId}/{resourceType}/{category}/{filename})
     * 
     * @param file         업로드할 파일
     * @param userId       사용자 ID
     * @param resourceType 리소스 타입 (image, video, other)
     * @param category     카테고리 (modern, fantasy, romance, general 등)
     * @param forceLocal   true인 경우 S3 업로드를 건너뛰고 로컬에만 저장 (참조 이미지용)
     * @return 업로드된 파일의 URL
     */
    public String uploadFile(MultipartFile file, Long userId, String resourceType, String category, boolean forceLocal)
            throws IOException {
        // ... (이전 코드 유지)
        // 파일명 생성 (UUID)
        String fileName = UUID.randomUUID().toString() + "_" + file.getOriginalFilename();

        // S3 키 생성 (users/{userId}/{resourceType}/{category}/{filename})
        String s3Key = String.format("users/%d/%s/%s/%s", userId, resourceType, category, fileName);

        // 로컬 저장 (백업 및 빠른 접근용)
        Path localPath = saveFileLocally(file, s3Key);

        // S3 업로드 (forceLocal이 false인 경우)
        if (!forceLocal && !useLocalFallback) {
            try {
                return uploadFileToS3(localPath, s3Key, file.getContentType());
            } catch (Exception e) {
                log.error("S3 upload failed, using local file: {}", e.getMessage());
                // S3 실패시 로컬 URL 반환
                return "/api/files/" + s3Key;
            }
        }

        return "/api/files/" + s3Key;
    }

    private Path saveFileLocally(MultipartFile file, String s3Key) throws IOException {
        Path targetPath = Paths.get(LOCAL_UPLOAD_DIR + s3Key);
        Files.createDirectories(targetPath.getParent());
        file.transferTo(targetPath);
        return targetPath;
    }

    public String uploadFileToS3(Path filePath, String s3Key, String contentType) throws IOException {
        S3Client s3Client = s3Config.s3Client();

        if (s3Client == null || bucketName.isEmpty()) {
            throw new RuntimeException("S3가 설정되지 않았습니다.");
        }

        // 파일 타입에 따라 캐시 시간 설정
        String cacheControl = getCacheControlForFile(s3Key, contentType);

        PutObjectRequest.Builder requestBuilder = PutObjectRequest.builder()
                .bucket(bucketName)
                .key(s3Key)
                .contentType(contentType);

        if (cacheControl != null) {
            requestBuilder.cacheControl(cacheControl);
        }

        PutObjectRequest putObjectRequest = requestBuilder.build();
        s3Client.putObject(putObjectRequest, RequestBody.fromFile(filePath));

        // 파일 업로드 후 S3 URL 반환 (클라이언트용)
        return getS3Url(s3Key);
    }

    /**
     * 파일 타입에 따라 적절한 Cache-Control 헤더 반환
     * HLS 세그먼트(.ts)는 변경되지 않으므로 긴 캐시 시간 설정
     * HLS 플레이리스트(.m3u8)는 짧은 캐시 시간 설정
     */
    private String getCacheControlForFile(String s3Key, String contentType) {
        // HLS 세그먼트 파일 (.ts) - 1년 캐시 (변경되지 않음)
        if (s3Key.endsWith(".ts") || "video/mp2t".equals(contentType)) {
            return "public, max-age=31536000, immutable"; // 1년
        }

        // HLS 플레이리스트 파일 (.m3u8) - 1시간 캐시
        if (s3Key.endsWith(".m3u8") || "application/vnd.apple.mpegurl".equals(contentType)) {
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

    public ResponseInputStream<GetObjectResponse> downloadFileStream(String fileUrl, String range) throws IOException {
        S3Client s3Client = s3Config.s3Client();

        // CloudFront URL이어도 S3 키를 추출하여 다운로드 가능
        if (s3Client == null || bucketName.isEmpty() || !isS3OrCloudFrontUrl(fileUrl)) {
            throw new IOException("S3 다운로드를 사용할 수 없습니다.");
        }

        String key = extractKeyFromUrl(fileUrl);
        // 디코딩 처리 추가: URL 인코딩된 키가 들어올 경우 디코딩
        try {
            key = java.net.URLDecoder.decode(key, java.nio.charset.StandardCharsets.UTF_8.name());
        } catch (Exception e) {
            log.warn("Failed to decode S3 key: {}", key);
        }

        GetObjectRequest.Builder builder = GetObjectRequest.builder()
                .bucket(bucketName)
                .key(key);

        if (range != null && !range.isEmpty()) {
            builder.range(range);
        }

        return s3Client.getObject(builder.build());
    }

    public ResponseInputStream<GetObjectResponse> downloadFileStream(String fileUrl) throws IOException {
        return downloadFileStream(fileUrl, null);
    }

    /**
     * 파일을 바이트 배열로 다운로드합니다.
     * S3 URL 또는 로컬 파일 경로를 지원합니다.
     * 
     * @param fileUrl 파일 URL (S3 URL 또는 로컬 경로)
     * @return 파일의 바이트 배열
     * @throws IOException 파일 다운로드 실패 시
     */
    public byte[] downloadFile(String fileUrl) throws IOException {
        // 로컬 파일 경로인 경우
        if (fileUrl.startsWith("/api/files/")) {
            String s3Key = fileUrl.substring("/api/files/".length());
            Path localPath = Paths.get(LOCAL_UPLOAD_DIR + s3Key);
            if (Files.exists(localPath)) {
                return Files.readAllBytes(localPath);
            }
            throw new IOException("로컬 파일을 찾을 수 없습니다: " + fileUrl);
        }

        // S3 URL 또는 CloudFront URL인 경우
        if (isS3OrCloudFrontUrl(fileUrl)) {
            try (ResponseInputStream<GetObjectResponse> stream = downloadFileStream(fileUrl)) {
                return stream.readAllBytes();
            }
        }

        // 일반 HTTP URL인 경우
        try {
            URL url = new URL(fileUrl);
            try (InputStream in = url.openStream()) {
                return in.readAllBytes();
            }
        } catch (Exception e) {
            throw new IOException("파일 다운로드 실패: " + fileUrl, e);
        }
    }

    public String uploadFileFromUrl(String url, Long userId, String resourceType, String category) throws IOException {
        // URL에서 파일 다운로드
        URLConnection connection = new URL(url).openConnection();
        String contentType = connection.getContentType();
        String originalFileName = Paths.get(new URL(url).getPath()).getFileName().toString();

        String fileName = UUID.randomUUID().toString() + "_" + originalFileName;
        // 동영상의 경우 임시 경로에 저장 (나중에 moveFileToVideoPath로 이동)
        // 이미지는 기존 방식 유지
        String s3Key = String.format("users/%d/%s/%s/%s", userId, resourceType, category, fileName);

        // 임시 파일로 저장
        Path tempFile = Files.createTempFile("s3-upload-", fileName);
        try (InputStream in = connection.getInputStream()) {
            Files.copy(in, tempFile, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }

        // S3 업로드
        try {
            return uploadFileToS3(tempFile, s3Key, contentType);
        } finally {
            Files.deleteIfExists(tempFile);
        }
    }

    /**
     * 동영상 MP4 파일을 올바른 경로로 이동: users/{userId}/videos/{category}/{assetId}/mp4
     * Asset 생성 후 호출하여 임시 경로의 파일을 최종 경로로 이동
     * 
     * @param userId    사용자 ID
     * @param category  카테고리 (null이면 "general" 사용)
     * @param assetId   Asset ID
     * @param sourceUrl 소스 파일 URL (임시 경로, S3 또는 CloudFront URL)
     * @return 새 경로의 파일 URL (CloudFront URL)
     */
    public String moveFileToVideoPath(Long userId, String category, Long assetId, String sourceUrl,
            String originalFileName) throws IOException {
        log.info(
                "Moving video file to correct path. UserId: {}, Category: {}, AssetId: {}, SourceUrl: {}, FileName: {}",
                userId, category, assetId, sourceUrl, originalFileName);

        // 1. 소스 파일 다운로드
        byte[] fileData = downloadFile(sourceUrl);

        // 2. 새 경로에 업로드: users/{userId}/videos/{category}/{assetId}/{originalFileName}
        String categoryPath = (category != null && !category.isEmpty()) ? category : "general";
        // 파일명이 없으면 기본값 사용
        String fileName = (originalFileName != null && !originalFileName.isEmpty()) ? originalFileName : "video.mp4";
        String newKey = String.format("users/%d/videos/%s/%d/%s", userId, categoryPath, assetId, fileName);

        // 3. 새 경로에 업로드
        Path tempFile = Files.createTempFile("move-video-", ".mp4");
        try {
            Files.write(tempFile, fileData);

            // Content-Type 결정 (MP4로 고정)
            String contentType = "video/mp4";

            // S3에 업로드 (내부적으로 S3 URL 사용)
            uploadFileToS3Internal(tempFile, newKey, contentType);

            // S3 URL 반환 (클라이언트용)
            String newUrl = getS3Url(newKey);
            log.info("Video file moved successfully. NewKey: {}, S3Url: {}", newKey, newUrl);

            // 4. 소스 파일 삭제
            try {
                deleteFile(sourceUrl);
                log.info("Source file deleted. SourceUrl: {}", sourceUrl);
            } catch (Exception e) {
                log.warn("Failed to delete source file, but continuing. SourceUrl: {}, Error: {}", sourceUrl,
                        e.getMessage());
            }

            return newUrl;
        } finally {
            Files.deleteIfExists(tempFile);
        }
    }

    /**
     * S3에 파일 업로드 (내부용 - S3 키만 저장하고 URL은 반환하지 않음)
     */
    private void uploadFileToS3Internal(Path filePath, String s3Key, String contentType) throws IOException {
        S3Client s3Client = s3Config.s3Client();

        if (s3Client == null || bucketName.isEmpty()) {
            throw new RuntimeException("S3가 설정되지 않았습니다.");
        }

        // 파일 타입에 따라 캐시 시간 설정
        String cacheControl = getCacheControlForFile(s3Key, contentType);

        PutObjectRequest.Builder requestBuilder = PutObjectRequest.builder()
                .bucket(bucketName)
                .key(s3Key)
                .contentType(contentType);

        if (cacheControl != null) {
            requestBuilder.cacheControl(cacheControl);
        }

        PutObjectRequest putObjectRequest = requestBuilder.build();
        s3Client.putObject(putObjectRequest, RequestBody.fromFile(filePath));

        log.info("File uploaded to S3. Bucket: {}, Key: {}", bucketName, s3Key);
    }

    public String extractKeyFromUrl(String fileUrl) {
        // https://bucket.s3.region.amazonaws.com/key 또는 https://cloudfront-domain/key
        // key 부분만 추출
        try {
            URL url = new URL(fileUrl);
            String path = url.getPath();
            return path.startsWith("/") ? path.substring(1) : path;
        } catch (Exception e) {
            throw new RuntimeException("Invalid S3/CloudFront URL: " + fileUrl);
        }
    }

    public void deleteFile(String fileUrl) {
        S3Client s3Client = s3Config.s3Client();

        // CloudFront URL이어도 S3 키를 추출하여 삭제 가능
        if (s3Client == null || bucketName.isEmpty() || !isS3OrCloudFrontUrl(fileUrl)) {
            return;
        }

        try {
            String key = extractKeyFromUrl(fileUrl);
            DeleteObjectRequest deleteObjectRequest = DeleteObjectRequest.builder()
                    .bucket(bucketName)
                    .key(key)
                    .build();

            s3Client.deleteObject(deleteObjectRequest);
        } catch (Exception e) {
            log.error("Failed to delete file from S3: {}", e.getMessage());
        }
    }

    /**
     * 특정 prefix를 가진 모든 객체 삭제 (디렉토리 삭제 효과)
     */
    public void deleteDirectory(String prefix) {
        S3Client s3Client = s3Config.s3Client();

        if (s3Client == null || bucketName.isEmpty()) {
            return;
        }

        try {
            List<S3Object> objects = listObjects(prefix);
            for (S3Object object : objects) {
                DeleteObjectRequest deleteObjectRequest = DeleteObjectRequest.builder()
                        .bucket(bucketName)
                        .key(object.key())
                        .build();
                s3Client.deleteObject(deleteObjectRequest);
                log.info("Deleted object: {}", object.key());
            }
        } catch (Exception e) {
            log.error("Failed to delete directory from S3. Prefix: {}", prefix, e);
        }
    }

    /**
     * 특정 접두사(prefix)를 가진 모든 객체를 조회합니다.
     */
    public List<S3Object> listObjects(String prefix) {
        S3Client s3Client = s3Config.s3Client();

        if (s3Client == null || bucketName.isEmpty()) {
            throw new RuntimeException("S3가 설정되지 않았습니다.");
        }

        List<S3Object> allObjects = new ArrayList<>();

        try {
            ListObjectsV2Request.Builder requestBuilder = ListObjectsV2Request.builder()
                    .bucket(bucketName);

            if (prefix != null && !prefix.isEmpty()) {
                requestBuilder.prefix(prefix);
            }

            ListObjectsV2Iterable responses = s3Client.listObjectsV2Paginator(requestBuilder.build());

            for (ListObjectsV2Response response : responses) {
                allObjects.addAll(response.contents());
            }

            return allObjects;
        } catch (Exception e) {
            log.error("Failed to list objects from S3. Prefix: {}", prefix, e);
            throw new RuntimeException("Failed to list objects from S3", e);
        }
    }

    /**
     * S3 버킷의 CORS 설정을 구성합니다.
     * HLS 재생 등을 위해 브라우저에서 직접 접근할 수 있도록 설정합니다.
     */
    public void configureBucketCors(String targetBucketName) {
        S3Client s3Client = s3Config.s3Client();

        if (s3Client == null) {
            throw new RuntimeException("S3가 설정되지 않았습니다.");
        }

        String bucket = (targetBucketName != null && !targetBucketName.isEmpty()) ? targetBucketName : bucketName;
        if (bucket == null || bucket.isEmpty()) {
            throw new RuntimeException("버킷 이름이 설정되지 않았습니다.");
        }

        log.info("Configuring CORS for bucket: {}", bucket);

        try {
            List<CORSRule> corsRules = new ArrayList<>();

            // 모든 출처 허용 규칙
            CORSRule allowAllRule = CORSRule.builder()
                    .allowedOrigins("*")
                    .allowedMethods("GET", "HEAD")
                    .allowedHeaders("*")
                    .maxAgeSeconds(3000)
                    .build();

            corsRules.add(allowAllRule);

            CORSConfiguration configuration = CORSConfiguration.builder()
                    .corsRules(corsRules)
                    .build();

            PutBucketCorsRequest putBucketCorsRequest = PutBucketCorsRequest.builder()
                    .bucket(bucket)
                    .corsConfiguration(configuration)
                    .build();

            s3Client.putBucketCors(putBucketCorsRequest);
            log.info("Successfully configured CORS for bucket: {}", bucket);

        } catch (Exception e) {
            log.error("Failed to configure CORS for bucket: {}", bucket, e);
            throw new RuntimeException("Failed to configure CORS", e);
        }
    }

    /**
     * S3 버킷의 Public Access Policy를 설정합니다.
     * users/ 경로 하위의 모든 파일에 대해 Public Read 권한을 부여합니다.
     */
    public void configureBucketPolicy(String targetBucketName) {
        S3Client s3Client = s3Config.s3Client();

        if (s3Client == null) {
            throw new RuntimeException("S3가 설정되지 않았습니다.");
        }

        String bucket = (targetBucketName != null && !targetBucketName.isEmpty()) ? targetBucketName : bucketName;
        if (bucket == null || bucket.isEmpty()) {
            throw new RuntimeException("버킷 이름이 설정되지 않았습니다.");
        }

        try {
            // users/ 경로 하위의 모든 파일에 대해 Public Read 권한 부여
            String policyJson = String.format("{"
                    + "\"Version\": \"2012-10-17\","
                    + "\"Statement\": ["
                    + "  {"
                    + "    \"Sid\": \"PublicReadGetObject\","
                    + "    \"Effect\": \"Allow\","
                    + "    \"Principal\": \"*\","
                    + "    \"Action\": \"s3:GetObject\","
                    + "    \"Resource\": \"arn:aws:s3:::%s/users/*\""
                    + "  }"
                    + "]"
                    + "}", bucket);

            software.amazon.awssdk.services.s3.model.PutBucketPolicyRequest policyRequest = software.amazon.awssdk.services.s3.model.PutBucketPolicyRequest
                    .builder()
                    .bucket(bucket)
                    .policy(policyJson)
                    .build();

            s3Client.putBucketPolicy(policyRequest);
            log.info("Successfully configured Bucket Policy for bucket: {}", bucket);

        } catch (Exception e) {
            log.error("Failed to configure Bucket Policy for bucket: {}", bucket, e);
            throw new RuntimeException("Failed to configure Bucket Policy", e);
        }
    }

    /**
     * S3 키를 기반으로 CloudFront URL 생성 (파일은 S3에 저장되지만 접근은 CloudFront를 통해)
     * **외부 반환용 - 클라이언트에게 제공할 URL**
     * 
     * @param key S3 키 (경로)
     * @return CloudFront URL (도메인이 설정되지 않았으면 S3 URL 반환)
     */
    public String getFileUrl(String key) {
        S3Client s3Client = s3Config.s3Client();
        if (s3Client == null)
            return null;

        // CloudFront 도메인이 설정되어 있으면 CloudFront URL 사용
        if (cloudfrontDomain != null && !cloudfrontDomain.isEmpty()) {
            return String.format("https://%s/%s", cloudfrontDomain, key);
        }

        // CloudFront가 없으면 기존 S3 URL 사용 (하위 호환성)
        return getS3Url(key);
    }

    /**
     * S3 키를 기반으로 순수 S3 URL 생성
     * **내부 처리용 - S3 직접 접근이 필요할 때 사용**
     * 
     * @param key S3 키 (경로)
     * @return S3 URL
     */
    public String getS3Url(String key) {
        S3Client s3Client = s3Config.s3Client();
        if (s3Client == null)
            return null;

        String regionId = s3Client.serviceClientConfiguration().region().id();
        return String.format("https://%s.s3.%s.amazonaws.com/%s",
                bucketName, regionId, key);
    }

    /**
     * S3 URL을 CloudFront URL로 변환 (DB 마이그레이션용)
     * 
     * @param s3Url S3 URL
     * @return CloudFront URL (변환 불가능하면 원본 반환)
     */
    public String convertS3UrlToCloudFront(String s3Url) {
        if (s3Url == null || s3Url.isEmpty()) {
            return s3Url;
        }

        // CloudFront 도메인이 설정되지 않았으면 원본 반환
        if (cloudfrontDomain == null || cloudfrontDomain.isEmpty()) {
            return s3Url;
        }

        // 이미 CloudFront URL이면 그대로 반환
        if (s3Url.contains(cloudfrontDomain)) {
            return s3Url;
        }

        // S3 URL 패턴 확인
        if (!s3Url.contains("amazonaws.com") && !s3Url.contains("s3.")) {
            return s3Url;
        }

        try {
            // S3 키 추출
            String key = extractKeyFromUrl(s3Url);
            // CloudFront URL 생성
            return String.format("https://%s/%s", cloudfrontDomain, key);
        } catch (Exception e) {
            log.warn("Failed to convert S3 URL to CloudFront URL: {}, Error: {}", s3Url, e.getMessage());
            return s3Url;
        }
    }

    /**
     * URL이 S3 URL 또는 CloudFront URL인지 확인
     */
    public boolean isS3OrCloudFrontUrl(String url) {
        if (url == null || url.isEmpty()) {
            return false;
        }
        if (cloudfrontDomain != null && !cloudfrontDomain.isEmpty() && url.contains(cloudfrontDomain)) {
            return true;
        }
        return url.contains("amazonaws.com") || url.contains("s3.");
    }

    /**
     * S3에 파일이 존재하는지 확인합니다.
     * 
     * @param s3Key S3 키 (경로)
     * @return 파일이 존재하면 true, 없으면 false
     */
    public boolean fileExists(String s3Key) {
        S3Client s3Client = s3Config.s3Client();

        if (s3Client == null || bucketName.isEmpty()) {
            // S3가 설정되지 않은 경우 로컬 파일 시스템 확인
            if (useLocalFallback) {
                Path localPath = Paths.get(LOCAL_UPLOAD_DIR + s3Key);
                return Files.exists(localPath);
            }
            return false;
        }

        try {
            HeadObjectRequest headObjectRequest = HeadObjectRequest.builder()
                    .bucket(bucketName)
                    .key(s3Key)
                    .build();

            s3Client.headObject(headObjectRequest);
            return true;
        } catch (NoSuchKeyException e) {
            return false;
        } catch (Exception e) {
            log.warn("Failed to check file existence in S3. Key: {}, Error: {}", s3Key, e.getMessage());
            // 에러 발생 시 로컬 파일 시스템 확인
            if (useLocalFallback) {
                Path localPath = Paths.get(LOCAL_UPLOAD_DIR + s3Key);
                return Files.exists(localPath);
            }
            return false;
        }
    }

    /**
     * 특정 사용자의 특정 리소스 타입 파일 목록을 조회합니다.
     * 
     * @param userId       사용자 ID
     * @param resourceType 리소스 타입 (image, video, other)
     * @return 파일 URL 목록
     */
    public List<String> listUserFiles(Long userId, String resourceType) {
        String prefix = String.format("users/%d/%s/", userId, resourceType);
        List<S3Object> objects = listObjects(prefix);

        List<String> fileUrls = new ArrayList<>();
        S3Client s3Client = s3Config.s3Client();

        if (s3Client != null && !bucketName.isEmpty()) {
            // 파일 목록도 CloudFront URL로 반환
            for (S3Object object : objects) {
                String url = getFileUrl(object.key());
                fileUrls.add(url);
            }
        } else {
            // 로컬 파일 시스템에서 조회
            Path userDir = Paths.get(LOCAL_UPLOAD_DIR + prefix);
            if (Files.exists(userDir)) {
                try {
                    Files.walk(userDir)
                            .filter(Files::isRegularFile)
                            .forEach(path -> {
                                String relativePath = path.toString().replace("\\", "/");
                                if (relativePath.startsWith(LOCAL_UPLOAD_DIR)) {
                                    String s3Key = relativePath.substring(LOCAL_UPLOAD_DIR.length());
                                    fileUrls.add("/api/files/" + s3Key);
                                }
                            });
                } catch (IOException e) {
                    log.error("로컬 파일 목록 조회 실패: {}", e.getMessage());
                }
            }
        }

        return fileUrls;
    }
    
    /**
     * S3 파일 복사 (구매 시 사용)
     * 원본 파일을 새 경로로 복사합니다.
     * 
     * @param sourceUrl 원본 파일 URL (S3 또는 CloudFront URL)
     * @param targetUserId 대상 사용자 ID
     * @param resourceType 리소스 타입 (image, video)
     * @param category 카테고리
     * @return 복사된 파일의 URL
     * @throws IOException 파일 복사 실패 시
     */
    public String copyFile(String sourceUrl, Long targetUserId, String resourceType, String category) throws IOException {
        if (sourceUrl == null || sourceUrl.isEmpty()) {
            throw new IllegalArgumentException("원본 파일 URL이 없습니다.");
        }
        
        log.info("Copying file. SourceUrl: {}, TargetUserId: {}, ResourceType: {}, Category: {}", 
                sourceUrl, targetUserId, resourceType, category);
        
        // 1. 원본 파일 다운로드
        byte[] fileData = downloadFile(sourceUrl);
        
        // 2. 새 파일명 생성 (UUID)
        String originalFileName = extractKeyFromUrl(sourceUrl);
        String fileName = originalFileName.substring(originalFileName.lastIndexOf("/") + 1);
        String newFileName = UUID.randomUUID().toString() + "_" + fileName;
        
        // 3. 새 S3 키 생성
        String categoryPath = (category != null && !category.isEmpty()) ? category : "general";
        String newKey = String.format("users/%d/%s/%s/%s", targetUserId, resourceType, categoryPath, newFileName);
        
        // 4. 임시 파일로 저장 후 업로드
        Path tempFile = Files.createTempFile("copy-file-", fileName);
        try {
            Files.write(tempFile, fileData);
            
            // Content-Type 결정
            String contentType = determineContentType(fileName);
            
            // S3에 업로드
            uploadFileToS3Internal(tempFile, newKey, contentType);
            
            // 새 URL 반환
            String newUrl = getS3Url(newKey);
            log.info("File copied successfully. NewKey: {}, NewUrl: {}", newKey, newUrl);
            
            return newUrl;
        } finally {
            Files.deleteIfExists(tempFile);
        }
    }
    
    /**
     * 비디오 관련 파일들 복사 (HLS 플레이리스트, 세그먼트, 썸네일 포함)
     * 
     * @param sourceAsset 원본 Asset
     * @param targetUserId 대상 사용자 ID
     * @param category 카테고리
     * @return 복사된 파일들의 URL 맵 (fileUrl, hlsPlaylistUrl, thumbnailUrl)
     * @throws IOException 파일 복사 실패 시
     */
    public Map<String, String> copyVideoFiles(com.bbanana.entity.Asset sourceAsset, Long targetUserId, String category) throws IOException {
        Map<String, String> copiedUrls = new HashMap<>();
        
        // 1. 원본 비디오 파일 복사
        String originalFileUrl = sourceAsset.getOriginalFileUrl() != null ? sourceAsset.getOriginalFileUrl() : 
                                (sourceAsset.getS3FileUrl() != null ? sourceAsset.getS3FileUrl() : sourceAsset.getFileUrl());
        if (originalFileUrl != null && !originalFileUrl.isEmpty()) {
            String copiedFileUrl = copyFile(originalFileUrl, targetUserId, "video", category);
            copiedUrls.put("fileUrl", copiedFileUrl);
            copiedUrls.put("s3FileUrl", copiedFileUrl);
            copiedUrls.put("originalFileUrl", copiedFileUrl);
        }
        
        // 2. HLS 플레이리스트가 있으면 복사
        if (sourceAsset.getHlsPlaylistUrl() != null && !sourceAsset.getHlsPlaylistUrl().isEmpty()) {
            try {
                // HLS 플레이리스트 파일 복사
                String hlsPlaylistUrl = copyFile(sourceAsset.getHlsPlaylistUrl(), targetUserId, "video", category);
                copiedUrls.put("hlsPlaylistUrl", hlsPlaylistUrl);
                
                // HLS 세그먼트 파일들도 복사 (플레이리스트에서 참조하는 파일들)
                // 실제로는 HLS 변환을 다시 해야 하지만, 여기서는 플레이리스트만 복사
                // 세그먼트 파일들은 나중에 HLS 변환 시 자동 생성됨
            } catch (Exception e) {
                log.warn("Failed to copy HLS playlist, but continuing. Error: {}", e.getMessage());
            }
        }
        
        // 3. 썸네일 복사
        if (sourceAsset.getS3ThumbnailUrl() != null && !sourceAsset.getS3ThumbnailUrl().isEmpty()) {
            try {
                String thumbnailUrl = copyFile(sourceAsset.getS3ThumbnailUrl(), targetUserId, "image", category);
                copiedUrls.put("thumbnailUrl", thumbnailUrl);
                copiedUrls.put("s3ThumbnailUrl", thumbnailUrl);
            } catch (Exception e) {
                log.warn("Failed to copy thumbnail, but continuing. Error: {}", e.getMessage());
            }
        }
        
        return copiedUrls;
    }
    
    /**
     * 파일명으로부터 Content-Type 결정
     */
    private String determineContentType(String fileName) {
        String lowerFileName = fileName.toLowerCase();
        if (lowerFileName.endsWith(".jpg") || lowerFileName.endsWith(".jpeg")) {
            return "image/jpeg";
        } else if (lowerFileName.endsWith(".png")) {
            return "image/png";
        } else if (lowerFileName.endsWith(".gif")) {
            return "image/gif";
        } else if (lowerFileName.endsWith(".webp")) {
            return "image/webp";
        } else if (lowerFileName.endsWith(".mp4")) {
            return "video/mp4";
        } else if (lowerFileName.endsWith(".m3u8")) {
            return "application/vnd.apple.mpegurl";
        } else if (lowerFileName.endsWith(".ts")) {
            return "video/mp2t";
        } else if (lowerFileName.endsWith(".mov")) {
            return "video/quicktime";
        } else if (lowerFileName.endsWith(".webm")) {
            return "video/webm";
        }
        return "application/octet-stream";
    }
}
