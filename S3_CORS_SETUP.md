# S3 버킷 CORS 설정 가이드

## 방법 1: AWS 콘솔에서 직접 설정 (권장)

1. **AWS 콘솔 접속**
   - https://console.aws.amazon.com/s3 접속
   - 버킷 이름: `nc-ott-bucket` 선택

2. **CORS 설정 페이지로 이동**
   - 버킷 선택 후 **"Permissions"** 탭 클릭
   - 아래로 스크롤하여 **"Cross-origin resource sharing (CORS)"** 섹션 찾기
   - **"Edit"** 버튼 클릭

3. **CORS 설정 입력**
   다음 JSON을 입력:

```json
[
    {
        "AllowedHeaders": [
            "*"
        ],
        "AllowedMethods": [
            "GET",
            "HEAD"
        ],
        "AllowedOrigins": [
            "*"
        ],
        "ExposeHeaders": [],
        "MaxAgeSeconds": 3000
    }
]
```

4. **저장**
   - **"Save changes"** 버튼 클릭

## 방법 2: 백엔드 서버 재시작 (자동 적용)

서버를 재시작하면 자동으로 CORS 설정이 적용됩니다:

```bash
cd backend
mvn spring-boot:run
```

서버 시작 시 로그에 다음 메시지가 나타나야 합니다:
```
Initializing S3 CORS configuration...
Configuring CORS for bucket: nc-ott-bucket
Successfully configured CORS for bucket: nc-ott-bucket
S3 CORS configuration initialized successfully.
```

## 확인 방법

설정 후 브라우저에서 HLS 비디오를 재생해보세요. CORS 에러가 사라져야 합니다.

## 문제 해결

만약 여전히 CORS 에러가 발생한다면:

1. **브라우저 캐시 삭제**: 브라우저의 캐시를 삭제하고 다시 시도
2. **S3 버킷 이름 확인**: `application.yml`의 `aws.s3.bucket-name` 값 확인
3. **AWS 자격 증명 확인**: AWS Access Key와 Secret Key가 올바른지 확인
4. **버킷 권한 확인**: IAM 사용자가 S3 버킷의 CORS 설정을 변경할 권한이 있는지 확인

