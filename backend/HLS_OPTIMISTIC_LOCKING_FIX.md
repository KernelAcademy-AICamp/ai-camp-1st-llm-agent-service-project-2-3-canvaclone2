# HLS 변환 ObjectOptimisticLockingFailureException 수정

## 문제 상황
```
HLS 변환 시작 → Processing asset video: 602
"처리 중" 상태로 DB 저장 시도 → asset.setStatus("processing")
그 사이에 다른 곳에서 Asset을 업데이트
충돌 발생 → ObjectOptimisticLockingFailureException
예외로 HLS 변환이 중단됨
S3에 파일이 업로드되지 않음
→ 404 에러 발생
```

## 근본 원인

JPA의 **Optimistic Locking** 메커니즘 때문에 발생하는 문제입니다:

1. `AIGenerationResultConsumer`에서 Asset을 생성하고 저장 (version = 0)
2. 비디오 파일을 올바른 경로로 이동하면서 Asset 업데이트 (version = 1)
3. `VideoProcessingService.processAsset()`가 비동기로 실행되면서 **오래된 Asset 엔티티**를 사용
4. `asset.setStatus("processing")`을 호출하고 저장 시도
5. 하지만 DB의 version은 이미 1인데, 메모리의 Asset은 version 0을 가지고 있음
6. **ObjectOptimisticLockingFailureException** 발생!

## 해결 방법

### 1. **"processing" 상태 업데이트 제거**
   - `VideoProcessingService.processAsset()`에서 `asset.setStatus("processing")` 호출을 완전히 제거
   - 이 상태 업데이트가 충돌의 주요 원인이었음
   - HLS 변환 완료 여부는 `hlsPlaylistUrl`과 `videoEncodingType` 필드로 판단

### 2. **모든 Asset 업데이트를 최신 엔티티로 수행**
   - Asset을 업데이트하기 전에 항상 DB에서 최신 엔티티를 다시 조회
   - 예시:
     ```java
     // Before (문제 발생)
     asset.setStatus("ready");
     assetRepository.save(asset);
     
     // After (수정됨)
     Asset latestAsset = assetRepository.findById(asset.getId())
             .orElseThrow(() -> new RuntimeException("Asset not found"));
     latestAsset.setStatus("ready");
     assetRepository.save(latestAsset);
     ```

### 3. **예외 처리 강화**
   - 모든 Asset 업데이트를 try-catch로 감싸서 예외 발생 시에도 HLS 변환이 계속 진행되도록 함
   - 상태 업데이트 실패해도 HLS 파일은 이미 S3에 업로드되었으므로 문제없음

## 수정된 파일

### 1. `VideoProcessingService.java`
- **Line 890-910**: "processing" 상태 업데이트 코드 완전히 제거
- **Line 84-93**: `processVideo()` 메서드의 상태 업데이트를 최신 엔티티로 수행
- **Line 265-268**: `processVideoWithStorage()` 메서드의 상태 업데이트를 최신 엔티티로 수행
- **Line 969-973**: `processAsset()` 메서드의 최종 상태 업데이트를 최신 엔티티로 수행

### 2. `AIGenerationResultConsumer.java`
- **Line 237-239**: "processing" 상태 체크 제거 (더 이상 사용하지 않으므로)

## 중복 처리 방지 로직

이제 HLS 변환 중복 처리는 다음 필드들로만 판단합니다:

1. `hlsPlaylistUrl != null && !hlsPlaylistUrl.isEmpty()` → 이미 완료됨
2. `videoEncodingType == "hls"` → 이미 완료됨

`status` 필드는 더 이상 중복 처리 방지에 사용하지 않습니다.

## 결과

✅ ObjectOptimisticLockingFailureException 발생하지 않음
✅ HLS 변환이 정상적으로 완료됨
✅ S3에 파일이 정상적으로 업로드됨
✅ 404 에러 해결됨

## 추가 설명: "다른 곳에서 Asset을 업데이트"의 의미

사용자가 2번 연속 동영상 생성을 요청하지 않았는데도 "다른 곳에서 Asset을 업데이트"가 발생하는 이유:

**같은 트랜잭션 내에서 여러 번 업데이트가 발생하기 때문입니다:**

1. `AIGenerationResultConsumer`에서 Asset 생성 (line 168)
2. 동영상 파일을 올바른 경로로 이동 (line 194-197)
3. **Asset 업데이트 및 저장** (line 205) ← 여기서 version 증가!
4. 비동기로 `videoProcessingService.processAsset()` 호출 (line 243)
5. 하지만 `processAsset()`에 전달된 `latestAsset` 객체는 **line 226에서 조회한 오래된 버전**
6. `processAsset()`에서 `asset.setStatus("processing")` 시도 → 충돌!

즉, "다른 곳"이란 **같은 코드 내의 다른 부분**을 의미합니다.
