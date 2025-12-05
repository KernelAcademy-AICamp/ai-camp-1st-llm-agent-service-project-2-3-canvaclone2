# CloudFront vs S3 URL 문제 해결

## 문제의 핵심 🎯

**CloudFront는 CDN (읽기 전용)**이고, **파일은 S3에 저장**되어야 합니다!

### 잘못된 흐름 (이전)

```
1. uploadFileFromUrl() - Replicate에서 S3로 업로드
   → uploadFileToS3() 호출
   → getFileUrl() 호출
   → ⚠️ CloudFront URL 반환!
   
2. Asset에 CloudFront URL 저장
   asset.setS3FileUrl("https://d3s7cl7vzjzoba.cloudfront.net/users/1/videos/...")
   
3. moveFileToVideoPath() - 파일을 올바른 경로로 이동
   → downloadFile(CloudFront URL) 호출
   → extractKeyFromUrl()로 S3 키 추출
   → S3에서 해당 키로 파일 찾기 시도
   → ⚠️ CloudFront URL에서 추출한 키로 S3 접근 시도
   
4. VideoProcessingService.processAsset() - HLS 변환
   → downloadAssetVideo(CloudFront URL) 호출
   → ⚠️ CloudFront URL에서 S3 다운로드 시도
   → 실패!
```

## 근본 원인

### 1. **uploadFileToS3()가 CloudFront URL을 반환**
```java
public String uploadFileToS3(Path filePath, String s3Key, String contentType) {
    // S3에 업로드
    s3Client.putObject(...);
    
    // ⚠️ 문제: CloudFront URL 반환
    return getFileUrl(s3Key);  // CloudFront URL
}
```

### 2. **내부 처리에서 CloudFront URL 사용**
- `moveFileToVideoPath()`가 CloudFront URL을 받아서 다시 S3에서 다운로드 시도
- `VideoProcessingService`가 CloudFront URL로 HLS 변환 시도
- CloudFront는 읽기 전용이므로 S3 직접 접근이 필요한 작업에서 문제 발생

## 해결 방법 ✅

### 1. **내부용 S3 URL과 외부용 CloudFront URL 분리**

```java
// 외부 반환용 (클라이언트에게 제공)
public String getFileUrl(String key) {
    if (cloudfrontDomain != null && !cloudfrontDomain.isEmpty()) {
        return String.format("https://%s/%s", cloudfrontDomain, key);
    }
    return getS3Url(key);
}

// 내부 처리용 (S3 직접 접근)
public String getS3Url(String key) {
    String regionId = s3Client.serviceClientConfiguration().region().id();
    return String.format("https://%s.s3.%s.amazonaws.com/%s",
            bucketName, regionId, key);
}
```

### 2. **moveFileToVideoPath() 수정**

```java
public String moveFileToVideoPath(...) {
    // 1. 소스 파일 다운로드 (CloudFront URL도 처리 가능)
    byte[] fileData = downloadFile(sourceUrl);
    
    // 2. 새 경로에 업로드
    String newKey = String.format("users/%d/videos/%s/%d/%s", ...);
    
    // 3. S3에 업로드 (내부용 메서드 사용)
    uploadFileToS3Internal(tempFile, newKey, contentType);
    
    // 4. CloudFront URL 반환 (클라이언트용)
    return getFileUrl(newKey);  // ✅ CloudFront URL
}
```

### 3. **uploadFileToS3Internal() 추가**

```java
// 내부용 - S3 키만 저장하고 URL은 반환하지 않음
private void uploadFileToS3Internal(Path filePath, String s3Key, String contentType) {
    // 파일 업로드만 수행
    s3Client.putObject(...);
    log.info("File uploaded to S3. Bucket: {}, Key: {}", bucketName, s3Key);
    // URL 반환하지 않음!
}
```

## 올바른 흐름 (수정 후)

```
1. uploadFileFromUrl() - Replicate에서 S3로 업로드
   → uploadFileToS3() 호출
   → ✅ CloudFront URL 반환 (클라이언트용)
   
2. Asset에 CloudFront URL 저장
   asset.setS3FileUrl("https://d3s7cl7vzjzoba.cloudfront.net/users/1/videos/...")
   
3. moveFileToVideoPath() - 파일을 올바른 경로로 이동
   → downloadFile(CloudFront URL) 호출
   → ✅ S3Service.downloadFile()이 CloudFront URL 처리
   → extractKeyFromUrl()로 S3 키 추출
   → S3에서 직접 다운로드
   → uploadFileToS3Internal()로 새 경로에 업로드
   → ✅ CloudFront URL 반환
   
4. VideoProcessingService.processAsset() - HLS 변환
   → downloadAssetVideo(CloudFront URL) 호출
   → ✅ S3Service.downloadFile()이 CloudFront URL 처리
   → S3에서 직접 다운로드
   → HLS 변환 성공!
```

## 핵심 개념

### CloudFront vs S3

| 구분 | S3 | CloudFront |
|------|-----|------------|
| 역할 | **스토리지** (파일 저장) | **CDN** (파일 캐싱 및 배포) |
| 쓰기 | ✅ 가능 | ❌ 불가능 (읽기 전용) |
| 읽기 | ✅ 가능 (느림) | ✅ 가능 (빠름) |
| 용도 | 파일 업로드/다운로드 | 클라이언트에게 빠른 파일 제공 |

### URL 사용 원칙

1. **파일 업로드/이동/삭제**: S3 URL 또는 S3 키 사용
2. **클라이언트에게 반환**: CloudFront URL 사용
3. **내부 처리**: S3 키 또는 S3 URL 사용
4. **외부 반환**: CloudFront URL 사용

## 수정된 파일

1. **S3Service.java**
   - `getS3Url()` 메서드 추가 (내부용 S3 URL 생성)
   - `uploadFileToS3Internal()` 메서드 추가 (내부용 업로드)
   - `moveFileToVideoPath()` 수정 (내부적으로 S3 URL 사용)

2. **VideoProcessingService.java**
   - CloudFront URL 특수 처리 제거 (S3Service가 알아서 처리)

## 결과

✅ CloudFront URL을 Asset에 저장해도 문제없음
✅ HLS 변환이 정상적으로 작동
✅ 썸네일 생성 성공
✅ S3에 파일 정상 업로드
✅ CloudFront를 통해 빠른 파일 제공

## 교훈

**내부 처리와 외부 반환을 명확히 분리하라!**
- 내부: S3 키 또는 S3 URL
- 외부: CloudFront URL
