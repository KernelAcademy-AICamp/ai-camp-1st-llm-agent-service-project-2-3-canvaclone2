# S3 버킷 Public Access 설정 가이드

## 문제: 403 Forbidden 에러

403 에러는 CORS 문제가 아니라 **S3 버킷의 Public Access 설정** 문제입니다.

## 해결 방법

### 1. Public Access Block 해제

1. **AWS S3 콘솔 접속**
   - https://console.aws.amazon.com/s3 접속
   - 버킷 이름: `nc-ott-bucket` 선택

2. **Permissions 탭 → Block public access (bucket settings)**
   - **"Edit"** 버튼 클릭
   - **모든 체크박스 해제** (4개 모두)
   - **"Save changes"** 클릭
   - 확인 메시지에 **"confirm"** 입력

### 2. 버킷 정책 추가

1. **Permissions 탭 → Bucket policy**
   - **"Edit"** 버튼 클릭
   - 다음 정책 입력 (버킷 이름을 `nc-ott-bucket`로 변경):

```json
{
    "Version": "2012-10-17",
    "Statement": [
        {
            "Sid": "PublicReadGetObject",
            "Effect": "Allow",
            "Principal": "*",
            "Action": "s3:GetObject",
            "Resource": "arn:aws:s3:::nc-ott-bucket/*"
        }
    ]
}
```

2. **"Save changes"** 클릭

### 3. CORS 설정 확인

**Permissions 탭 → Cross-origin resource sharing (CORS)**

다음 JSON이 설정되어 있는지 확인:

```json
[
    {
        "AllowedHeaders": ["*"],
        "AllowedMethods": ["GET", "HEAD"],
        "AllowedOrigins": ["*"],
        "ExposeHeaders": [
            "ETag",
            "x-amz-request-id"
        ],
        "MaxAgeSeconds": 3000
    }
]
```

## 확인 방법

설정 후 브라우저에서 직접 URL을 열어보세요:
```
https://nc-ott-bucket.s3.us-east-1.amazonaws.com/users/1/video/general/hls/11/master.m3u8
```

이 URL이 브라우저에서 열리면 성공입니다!

## 주의사항

- **보안**: 이 설정은 버킷의 모든 파일을 공개적으로 접근 가능하게 만듭니다
- **비용**: Public Access로 인한 데이터 전송 비용이 발생할 수 있습니다
- **대안**: CloudFront를 사용하면 더 안전하고 비용 효율적입니다

