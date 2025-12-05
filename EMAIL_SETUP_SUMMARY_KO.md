# 📧 이메일 인증 설정 완료 요약

## ✅ 구현 완료

이메일 인증을 테스트 모드로 전환할 수 있는 옵션이 추가되었습니다.

---

## 🎯 언제 어디에 설정하는가?

### **설정 위치: `application.yml`**

```yaml
# 파일 경로: backend/src/main/resources/application.yml
# 라인: 138-144

email:
  verification:
    required: ${EMAIL_VERIFICATION_REQUIRED:false}      # 이메일 인증 필수 여부
    auto-verify: ${EMAIL_AUTO_VERIFY:true}             # 자동 이메일 인증 여부
```

---

## 🔧 설정 옵션

### **옵션 1: 테스트 모드 (현재 기본값 ✅)**
```yaml
email:
  verification:
    required: false      # ❌ 이메일 메일 발송 안 함
    auto-verify: true    # ✅ 회원가입 후 자동 인증
```
- **결과:** 회원가입 후 즉시 로그인 가능
- **용도:** 개발/테스트 중

---

### **옵션 2: 프로덕션 모드**
```yaml
email:
  verification:
    required: true       # ✅ 실제 이메일 인증 필수
    auto-verify: false   # ❌ 자동 인증 안 함
```
- **결과:** 이메일로 인증 링크 받아야 로그인 가능
- **용도:** 실제 배포 시

---

### **옵션 3: 개발 모드 (선택적)**
```yaml
email:
  verification:
    required: false      # ❌ 이메일 메일 발송 안 함
    auto-verify: false   # ❌ 자동 인증 안 함
```
- **결과:** 메일 없이, emailVerified=false 상태 저장
- **용도:** 인증 없는 유저 테스트

---

## 🚀 즉시 사용 방법

### **방법 1: 환경 변수로 설정**
```bash
export EMAIL_VERIFICATION_REQUIRED=false
export EMAIL_AUTO_VERIFY=true

# 백엔드 시작
cd backend
mvn spring-boot:run
```

### **방법 2: IDE 실행 설정**
IntelliJ IDEA / VSCode → Run Configuration → Environment variables:
```
EMAIL_VERIFICATION_REQUIRED=false;EMAIL_AUTO_VERIFY=true
```

### **방법 3: 명령어로 직접 실행**
```bash
java -jar target/bbanana-backend-1.0.0.jar \
  -Demail.verification.required=false \
  -Demail.verification.auto-verify=true
```

### **방법 4: 프로필 사용**
```bash
# application-test.yml 사용
java -jar target/bbanana-backend-1.0.0.jar \
  --spring.profiles.active=test
```

---

## 🧪 테스트 해보기

### **1단계: 회원가입**
```bash
curl -X POST http://localhost:8080/api/auth/register \
  -H "Content-Type: application/json" \
  -d '{
    "email": "test@example.com",
    "password": "password123",
    "name": "테스트"
  }'
```

### **2단계: 응답 확인**
```json
{
  "token": "eyJhbGc...",
  "user": {
    "id": 1,
    "email": "test@example.com",
    "name": "테스트",
    "credits": 100
  }
}
```

✅ **이메일 인증이 자동으로 완료됨!**

### **3단계: 로그인 (즉시 가능)**
```bash
curl -X POST http://localhost:8080/api/auth/login \
  -H "Content-Type: application/json" \
  -d '{
    "email": "test@test.com",
    "password": "password123"
  }'
```

---

## 📝 수정된 파일 목록

| 파일 | 변경 내용 |
|------|---------|
| `backend/src/main/resources/application.yml` | 이메일 인증 설정 추가 (라인 138-144) |
| `backend/src/main/java/com/bbanana/config/EmailVerificationConfig.java` | 🆕 설정 클래스 생성 |
| `backend/src/main/java/com/bbanana/service/AuthService.java` | 자동 인증 로직 추가 |
| `backend/src/main/java/com/bbanana/service/EmailVerificationService.java` | 조건부 메일 발송 로직 |
| `backend/application-test.yml` | 🆕 테스트 프로필 생성 |
| `backend/application-prod.yml` | 🆕 프로덕션 프로필 생성 |

---

## 🔍 동작 원리

### **`required=false` (이메일 메일 발송 안 함)**
```java
// EmailVerificationService.java
if (!emailVerificationConfig.isEmailVerificationRequired()) {
    log.info("이메일 인증이 비활성화되었습니다. 스킵합니다: {}", user.getEmail());
    return;  // 메일 발송 없음
}
```

### **`auto-verify=true` (자동 이메일 인증)**
```java
// AuthService.java
.emailVerified(emailVerificationConfig.isAutoVerifyEnabled())  // true 설정
```

---

## 🚨 프로덕션 배포 체크리스트

배포 전 반드시 확인하세요:

- [ ] `EMAIL_VERIFICATION_REQUIRED=true` 설정
- [ ] `EMAIL_AUTO_VERIFY=false` 설정
- [ ] `MAIL_USERNAME` 환경 변수 설정
- [ ] `MAIL_PASSWORD` 환경 변수 설정
- [ ] Gmail SMTP 테스트 완료
- [ ] 이메일 템플릿 테스트

---

## 📚 추가 문서

- 📖 [상세 가이드](./docs/EMAIL_VERIFICATION_TEST_MODE_GUIDE.md)
- 🚀 [빠른 시작](./QUICK_EMAIL_TEST_SETUP.md)

---

## ❓ 자주 묻는 질문

**Q: 지금 바로 테스트할 수 있나요?**
A: 네! 기본값이 테스트 모드로 설정되어 있으므로 바로 테스트 가능합니다.

**Q: 이메일이 발송되나요?**
A: 기본값(`required=false`)에서는 발송되지 않습니다. 프로덕션(`required=true`)에서만 발송됩니다.

**Q: 테스트 계정이 있나요?**
A: 네! `test@test.com` / `password123`으로 로그인 가능합니다.

**Q: 프로덕션에서 자동 인증 안 되나요?**
A: `application-prod.yml`에 `auto-verify: false`로 설정되어 있습니다.

---

**이제 모든 설정이 완료되었습니다! 🎉**

