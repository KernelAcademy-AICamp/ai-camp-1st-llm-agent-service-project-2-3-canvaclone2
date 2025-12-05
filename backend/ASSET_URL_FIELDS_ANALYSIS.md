# Asset 엔티티 URL 필드 분석

## 필드별 사용처 및 설명

### 1. `file_url` (레거시 호환성)
- **용도**: 레거시 호환성을 위한 필드
- **저장 위치**: `assets.file_url`
- **사용처**:
  - `KafkaAIConsumer`, `AIGenerationResultConsumer`: `displayFileUrl`로 설정 (s3FileUrl 우선, 없으면 replicateFileUrl)
  - `AssetController`: CloudFront URL로 변환하여 반환
  - `AssetService.getVideoUrl()`: fallback으로 사용
  - `AdminController`: 삭제 시 사용
- **상태**: 사용 중이지만 deprecated (s3_file_url이나 original_file_url 우선 사용)
- **권장**: 유지 (레거시 호환성)

### 2. `s3_file_url` (S3 파일 URL)
- **용도**: S3에 저장된 파일의 S3 URL
- **저장 위치**: `assets.s3_file_url`
- **사용처**:
  - `KafkaAIConsumer`, `AIGenerationResultConsumer`: S3 업로드 후 설정
  - `AssetController`: CloudFront URL로 변환하여 반환
  - `AssetService.getVideoUrl()`: 비디오 URL 조회 시 사용
  - `VideoProcessingService`: HLS 변환 시 원본 파일 다운로드에 사용
  - `AdminController`: 삭제 시 사용
- **상태**: **활발히 사용 중**
- **권장**: 유지

### 3. `s3_thumbnail_url` (S3 썸네일 URL)
- **용도**: S3에 저장된 썸네일의 S3 URL
- **저장 위치**: `assets.s3_thumbnail_url`
- **사용처**:
  - `KafkaAIConsumer`, `AIGenerationResultConsumer`: S3 업로드 후 설정
  - `AssetController`: CloudFront URL로 변환하여 반환
  - `AssetService.getThumbnailUrl()`: 썸네일 URL 조회 시 사용
  - `VideoProcessingService`: 썸네일 생성 후 업로드
- **상태**: **활발히 사용 중**
- **권장**: 유지

### 4. `replicate_file_url` (Replicate 원본 파일 URL)
- **용도**: Replicate에서 생성된 원본 파일 URL (백업용)
- **저장 위치**: `assets.replicate_file_url`
- **사용처**:
  - `KafkaAIConsumer`, `AIGenerationResultConsumer`: Replicate URL 저장
  - **실제로 읽어서 사용하는 곳 없음** (저장만 함)
- **상태**: **사용하지 않음**
- **권장**: **제거 가능**

### 5. `replicate_thumbnail_url` (Replicate 원본 썸네일 URL)
- **용도**: Replicate에서 생성된 원본 썸네일 URL (백업용)
- **저장 위치**: `assets.replicate_thumbnail_url`
- **사용처**:
  - `KafkaAIConsumer`, `AIGenerationResultConsumer`: Replicate URL 저장
  - **실제로 읽어서 사용하는 곳 없음** (저장만 함)
- **상태**: **사용하지 않음**
- **권장**: **제거 가능**

## 추가 필드

### `original_file_url` (비디오 원본 파일 URL)
- **용도**: 비디오 원본 파일의 S3 URL
- **저장 위치**: `assets.original_file_url`
- **사용처**: 비디오 업로드 완료 후 설정, HLS 변환 시 사용
- **상태**: **활발히 사용 중**

### `encoded_file_url` (인코딩된 비디오 파일 URL)
- **용도**: 인코딩된 비디오 파일의 S3 URL
- **저장 위치**: `assets.encoded_file_url`
- **사용처**: 비디오 인코딩 완료 후 설정
- **상태**: 사용 중

### `hls_playlist_url` (HLS 플레이리스트 URL)
- **용도**: HLS 변환 완료 후 마스터 플레이리스트의 S3 URL
- **저장 위치**: `assets.hls_playlist_url`
- **사용처**: HLS 변환 완료 후 설정, 비디오 재생 시 사용
- **상태**: **활발히 사용 중**

## CloudFront URL 반환 로직

### 현재 문제점
- `AssetController`에서 **모든 URL을 무조건 CloudFront로 변환**하여 반환
- 변환 완료 여부와 관계없이 항상 CloudFront URL 반환

### 문서 요구사항
- **HLS 변환 완료 후에만** CloudFront URL 반환
- 변환 완료 조건: `status = "ready"` AND `videoEncodingType = "hls"`

### 수정 완료 사항 ✅
1. `AssetController`에 `convertUrlsToCloudFrontIfReady()` 헬퍼 메서드 추가
2. HLS 변환 완료 조건 확인: `status = "ready"` AND `videoEncodingType = "hls"`
3. 변환 완료된 비디오와 이미지만 CloudFront URL로 변환
4. 변환 미완료 시 S3 URL 그대로 반환

### 구현 위치
- `AssetController.convertUrlsToCloudFrontIfReady()`: HLS 변환 완료 여부 확인 후 CloudFront URL 변환
- 모든 Asset 조회 엔드포인트에서 호출:
  - `GET /assets`
  - `GET /assets/paged`
  - `GET /assets/{id}`
  - `PUT /assets/{id}/favorite`

