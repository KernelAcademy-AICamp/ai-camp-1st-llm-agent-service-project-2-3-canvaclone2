# 🚀 이메일 인증 테스트 모드 빠른 설정 가이드

## 📌 현재 상태
✅ **기본값으로 테스트 모드 활성화됨** (이메일 인증 스킵)

```yaml
# application.yml 기본 설정
email:
  verification:
    required: false      # ✅ 이메일 인증 메일 발송 안 함
    auto-verify: true    # ✅ 회원가입 후 자동 인증 완료
```

---

## 🎯 3가지 모드 선택

### ✨ **테스트 모드** (권장 - 현재 기본값)
- ✅ 회원가입 후 즉시 로그인
- ✅ 이메일 메일 발송 안 함
- ✅ 빠른 테스트 가능

**설정:**
```bash
# 환경 변수 설정
export EMAIL_VERIFICATION_REQUIRED=false
export EMAIL_AUTO_VERIFY=true
```

**또는 IDE에서 실행 설정:**
```
-Demail.verification.required=false
-Demail.verification.auto-verify=true
```

**또는 Maven 실행:**
```bash
mvn spring-boot:run \
  -Dspring.mail.verification.required=false \
  -Dspring.mail.verification.auto-verify=true
```

---

### 📧 **프로덕션 모드** (실제 이메일 인증)
- ⚠️ 회원가입 후 이메일 인증 필수
- ⚠️ Gmail SMTP로 인증 메일 발송
- ✅ 실제 운영 환경

**설정:**
```bash
export EMAIL_VERIFICATION_REQUIRED=true
export EMAIL_AUTO_VERIFY=false
```

**또는 빠른 프로필 실행:**
```bash
# application-prod.yml 사용
java -jar target/bbanana-backend-1.0.0.jar --spring.profiles.active=prod
```

---

### 🔧 **개발 모드** (선택적)
- 🔄 이메일 인증 필수 아님
- ❌ 메일 발송 안 함
- 📝 `emailVerified=false` 상태로 저장

**설정:**
```bash
export EMAIL_VERIFICATION_REQUIRED=false
export EMAIL_AUTO_VERIFY=false
```

---

## 🧪 테스트 계정

```
이메일: test@test.com
비밀번호: password123
```

---

## 🎬 빠른 테스트 방법

### 1️⃣ 백엔드 시작 (테스트 모드)
```bash
cd /Users/kus/Desktop/NanoBanana/backend

# Maven으로 시작
mvn spring-boot:run

# 또는 JAR 실행
java -jar target/bbanana-backend-1.0.0.jar
```

### 2️⃣ 회원가입 테스트
```bash
curl -X POST http://localhost:8080/api/auth/register \
  -H "Content-Type: application/json" \
  -d '{
    "email": "newuser@test.com",
    "password": "password123",
    "name": "테스트"
  }'
```

**응답 예시:**
```json
{
  "token": "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9...",
  "user": {
    "id": 1,
    "email": "newuser@test.com",
    "name": "테스트",
    "credits": 100
  }
}
```

✅ **토큰을 받으면 즉시 로그인 상태!**

### 3️⃣ 로그인 테스트
```bash
curl -X POST http://localhost:8080/api/auth/login \
  -H "Content-Type: application/json" \
  -d '{
    "email": "test@test.com",
    "password": "password123"
  }'
```

---

## 📂 설정 파일 위치

| 파일 | 용도 | 위치 |
|------|------|------|
| `application.yml` | 기본 설정 (테스트) | `/backend/src/main/resources/` |
| `application-test.yml` | 테스트 환경 전용 | `/backend/` |
| `application-prod.yml` | 프로덕션 환경 | `/backend/` |

---

## 🔍 로그 확인

**이메일 관련 로그 보기:**
```bash
# 테스트 모드 로그 확인
tail -f /Users/kus/Desktop/NanoBanana/backend/backend.log | grep "이메일 인증"
```

**예상 로그:**
```
2025-01-15 10:30:45.123 [main] INFO  - 이메일 인증이 비활성화되었습니다. 스킵합니다: newuser@test.com
```

---

## ⚡ Docker 실행

```bash
# 테스트 모드
docker-compose -f Docker/docker-compose-dev.yml up -d

# 또는 환경 변수로 실행
docker run -e EMAIL_VERIFICATION_REQUIRED=false \
           -e EMAIL_AUTO_VERIFY=true \
           bbanana-backend:latest
```

---

## ✅ 체크리스트

### 테스트 시작 전
- [ ] Backend JAR 빌드 완료
- [ ] MariaDB 실행 중
- [ ] `EMAIL_VERIFICATION_REQUIRED=false` 확인
- [ ] `EMAIL_AUTO_VERIFY=true` 확인

### 프로덕션 배포 전
- [ ] `EMAIL_VERIFICATION_REQUIRED=true` 설정
- [ ] `EMAIL_AUTO_VERIFY=false` 설정
- [ ] Gmail SMTP 설정 완료
  - `MAIL_USERNAME` 환경 변수
  - `MAIL_PASSWORD` 환경 변수
- [ ] 이메일 발송 테스트

---

## 🆘 문제 해결

| 문제 | 원인 | 해결 |
|------|------|------|
| 회원가입 후 로그인 안 됨 | `auto-verify=false` | `auto-verify=true`로 변경 |
| 이메일 계속 발송됨 | `required=true` | `required=false`로 변경 |
| 테스트 계정 로그인 안 됨 | 잘못된 비밀번호 | `password123` 확인 |

---

## 📚 상세 가이드
전체 상세 설정은 아래 문서를 참고하세요:
👉 [이메일 인증 테스트 모드 상세 가이드](./docs/EMAIL_VERIFICATION_TEST_MODE_GUIDE.md)

---

## 🎓 구현 상세

**수정된 파일:**
1. ✅ `backend/src/main/resources/application.yml` - 설정 추가
2. ✅ `backend/src/main/java/com/bbanana/config/EmailVerificationConfig.java` - 설정 클래스
3. ✅ `backend/src/main/java/com/bbanana/service/AuthService.java` - 회원가입 로직
4. ✅ `backend/src/main/java/com/bbanana/service/EmailVerificationService.java` - 이메일 발송 로직

**새로운 프로필:**
1. ✅ `backend/application-test.yml` - 테스트 환경 설정
2. ✅ `backend/application-prod.yml` - 프로덕션 환경 설정

---

**이제 즉시 테스트를 시작할 수 있습니다! 🎉**

