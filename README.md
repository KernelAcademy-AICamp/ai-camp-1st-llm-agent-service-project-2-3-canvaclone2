# Canva Clone - 다중 에디터 플랫폼

Next.js 15 기반의 올인원 크리에이티브 에디터 플랫폼입니다. Canva의 핵심 기능을 구현하고, 다양한 전문 에디터(Excel, Word, PPT, Image, Video)를 하나의 플랫폼에 통합했습니다.

## ✨ 주요 기능

### 🎨 캔버스 에디터 (Fabric.js)
- 드래그 앤 드롭 디자인 시스템
- 레이어 관리 및 그룹화
- 텍스트, 도형, 이미지 편집
- AI 이미지 생성 및 배경 제거
- 템플릿 라이브러리

### 📊 엑셀 에디터 (Univer.js)
- 셀 편집 및 수식 계산 (Zen Editor)
- 이미지 삽입 및 드로잉 기능
- Excel 파일 임포트/익스포트 (.xlsx)
- 컬럼 너비, 행 높이 보존

### 📄 워드 에디터 (Univer Docs)
- A4 문서 레이아웃
- 이미지 삽입 및 드래그 이동
- 리치 텍스트 편집
- HTML 프리뷰 시스템

### 🎬 비디오 에디터 (Remotion)
- 타임라인 기반 편집
- 씬 및 레이어 관리
- 애니메이션 텍스트 프리셋 (20+ 종류)
- 오디오 시각화 (파형, 방사형, 막대 등)
- Pexels 미디어 통합
- 음성 합성 (AI Voice)

### 🖼️ 이미지 에디터 (Planned)
- tui-image-editor 통합 예정
- Fabric.js 프리뷰 레이어

### 📽️ PPT 에디터 (Planned)
- Univer Slides 통합 예정

## 🛠️ 기술 스택

### Frontend
- **Framework**: Next.js 15 (App Router)
- **Canvas**: Fabric.js
- **Office Suite**: Univer.js v0.10.14 (Sheets, Docs, Slides)
- **Video**: Remotion, @designcombo packages
- **State**: Zustand
- **API**: React Query + Hono RPC

### Backend
- **API Framework**: Hono.js
- **Database**: PostgreSQL + Drizzle ORM
- **Auth**: NextAuth.js v5 ( Google, Kakao, Credentials)
- **File Upload**: UploadThing
- **Payments**: Stripe

### AI Services
- **Image Generation**: Replicate API
- **Background Removal**: Replicate API
- **Image Search**: Unsplash API

## 📁 프로젝트 구조

```
src/
├── app/
│   ├── (dashboard)/          # 대시보드 페이지
│   ├── editor/
│   │   ├── excel/[projectId] # Univer Sheets 에디터
│   │   ├── word/[projectId]  # Univer Docs 에디터
│   │   ├── video/[projectId] # Remotion 비디오 에디터
│   │   ├── image/[projectId] # 이미지 에디터 (예정)
│   │   └── ppt/[projectId]   # PPT 에디터 (예정)
│   └── api/[[...route]]/     # Hono API 라우트
├── features/
│   ├── editor/               # 공통 에디터 컴포넌트
│   ├── video-editor-remotion/# Remotion 비디오 에디터
│   ├── projects/             # 프로젝트 CRUD
│   ├── auth/                 # 인증 UI
│   ├── subscriptions/        # Stripe 구독
│   └── ai/                   # AI 통합
└── db/
    └── schema.ts             # Drizzle 데이터베이스 스키마
```

## 🚀 시작하기

### 1. 환경 변수 설정

`.env.example`을 `.env.local`로 복사하고 설정:

```bash
# Database
DATABASE_URL=postgresql://...

# NextAuth
NEXTAUTH_URL=http://localhost:3000
NEXTAUTH_SECRET=your-secret-here

# OAuth Providers
GITHUB_CLIENT_ID=
GITHUB_CLIENT_SECRET=
GOOGLE_CLIENT_ID=
GOOGLE_CLIENT_SECRET=

# AI Services
REPLICATE_API_TOKEN=
UNSPLASH_ACCESS_KEY=

# File Upload
UPLOADTHING_SECRET=
UPLOADTHING_APP_ID=

# Stripe
STRIPE_SECRET_KEY=
STRIPE_WEBHOOK_SECRET=
```

### 2. 의존성 설치

```bash
npm install
```

### 3. 데이터베이스 마이그레이션

```bash
npm run db:generate  # 마이그레이션 생성
npm run db:migrate   # 마이그레이션 실행
npm run db:studio    # Drizzle Studio 실행 (GUI)
```

### 4. Python 서버 설정 (Office 파일 변환용)

```bash
cd FastAPI
python3 -m venv venv
source venv/bin/activate
pip install -r requirements.txt
cd ..
```

### 5. 개발 서버 실행

**방법 1: 통합 실행 (권장) - 개발 모드**
```bash
npm run dev:all
```
→ Next.js (포트 3000) + FastAPI (포트 8000) 동시 실행
→ 기존 포트 자동 종료 후 시작

**방법 2: 개별 실행**
```bash
# 터미널 1: Next.js
npm run dev

# 터미널 2: FastAPI (Optional - Office 파일 변환 필요 시)
npm run start:python
```

**접속 주소**:
- 프론트엔드: http://localhost:3000
- FastAPI 문서: http://localhost:8000/docs

## 📝 개발 명령어

```bash
# 개발 (가장 많이 사용)
npm run dev:all          # Next.js + FastAPI 동시 실행 (개발 모드) ⭐️
npm run dev              # Next.js만 실행 (포트 3000)
npm run start:python     # FastAPI만 실행 (포트 8000)

# 포트 관리
npm run kill:ports       # 3000~3009, 8000 포트 강제 종료

# 빌드 & 프로덕션
npm run build:all        # 프로덕션 빌드
npm run start:all        # Next.js + FastAPI 동시 실행 (프로덕션 모드)
npm run build            # Next.js만 빌드
npm run start            # Next.js만 프로덕션 실행

# 코드 품질
npm run lint             # ESLint 실행

# 데이터베이스
npm run db:generate      # 스키마 변경 → 마이그레이션 생성
npm run db:migrate       # 마이그레이션 실행
npm run db:studio        # Drizzle Studio (GUI)
```

## 🎯 에디터별 특징

### Excel 에디터
- **경로**: `/editor/excel/new` 또는 `/editor/excel/[projectId]`
- **기능**:
  - Zen Editor로 셀 편집
  - 수식 계산 (Worker 기반)
  - 이미지 삽입 (Drawing Service)
  - Excel 익스포트 (타입/포맷/수식 보존)
- **플러그인**: UniverSheetsZenEditorPlugin, UniverSheetsDrawingPlugin

### Word 에디터
- **경로**: `/editor/word/[projectId]`
- **기능**:
  - A4 문서 레이아웃 (여백 포함)
  - 이미지 드래그 이동 (WRAP_SQUARE 레이아웃)
  - HTML 프리뷰 시스템
- **플러그인**: UniverDocsPlugin, UniverDocsDrawingUIPlugin

### Video 에디터
- **경로**: `/editor/video/[projectId]`
- **기능**:
  - 타임라인 편집 (300+ 파일)
  - 애니메이션 텍스트 (20+ 프리셋)
  - 오디오 비주얼라이제이션
  - S3 프리사인 URL 업로드
- **라이브러리**: Remotion, @designcombo packages

## 🔄 최근 업데이트

### 2025-11-10
- ✅ **Excel 익스포트 개선**
  - 셀 타입 보존 (숫자, 문자열, 불린)
  - 수식 및 리치 텍스트 처리
  - 컬럼 너비, 행 높이 적용
  - 빈 행/열 자동 제거

### 2025-11-08
- ✅ **Excel 에디터 버그 수정**
  - Zen Editor 입력 문제 해결
  - 이미지 삽입 구현 (getBatchAddOp 사용)
  - 플러그인 등록 패턴 수정

### 2025-11-06
- ✅ **비디오 에디터 마이그레이션**
  - 원본 소스(300+ 파일) 완전 통합
  - Framer Motion 타입 에러 수정

## 🏗️ 아키텍처 패턴

### HTML 프리뷰 시스템 (Universal)
모든 에디터에서 Fabric.js를 임시 프리뷰 레이어로 사용:

1. **클릭**: 도구 선택 (이미지, 도형 등)
2. **마우스 다운**: 반투명 Fabric 프리뷰 생성
3. **드래그**: 프리뷰가 커서를 따라 이동
4. **마우스 업**: Fabric 삭제 → 타겟 에디터에 실제 객체 생성

### Feature-Based 구조
각 기능은 독립된 모듈로 구성:
- `components/`: React 컴포넌트
- `hooks/`: React hooks
- `api/`: React Query hooks
- `store/`: Zustand stores

### Type-Safe API
Hono RPC 패턴으로 클라이언트-서버 타입 안전성 보장:

```typescript
// Server (Hono)
app.get("/projects", ...)

// Client (React Query)
const { data } = useQuery({
  queryFn: async () => {
    const response = await client.api.projects.$get();
    return response.json(); // 타입 자동 추론
  }
});
```

## 📚 참고 문서

- **프로젝트 가이드**: `CLAUDE.md` (Claude Code 전용)
- **Univer 공식 문서**: [docs.univer.ai](https://docs.univer.ai)
- **Remotion 문서**: [remotion.dev](https://remotion.dev)
- **Next.js 문서**: [nextjs.org/docs](https://nextjs.org/docs)

## 🤝 기여하기

1. 이슈 생성 또는 기존 이슈 확인
2. Feature 브랜치 생성: `git checkout -b feature/amazing-feature`
3. 변경사항 커밋: `git commit -m 'feat: Add amazing feature'`
4. 브랜치 푸시: `git push origin feature/amazing-feature`
5. Pull Request 생성

---

## 6. 📋 개발 규칙 및 가이드라인

### 환경 설정
- `.env.local` 파일 설정 필수 (민감 정보는 절대 커밋 금지)
- Python 가상환경 설정 (FastAPI 서버용)
- Database 마이그레이션 실행 후 개발 시작

```bash
# 초기 설정
cp .env.example .env.local
npm install
cd FastAPI && python3 -m venv venv && source venv/bin/activate && pip install -r requirements.txt
npm run db:migrate
```

### 문서화
- 모든 새로운 에디터 구현 시 `CLAUDE.md`에 패턴 문서화
- API 변경 시 타입 정의 업데이트
- 버그 수정 시 "Resolved Issues" 섹션에 기록

### 코드 품질
- TypeScript strict mode 준수
- ESLint 규칙 위반 없이 커밋
- 브라우저 콘솔 에러 제거 후 커밋
- 기능 완료 후 **반드시 브라우저 테스트** 후 커밋

### 보안 규칙
- API 키는 환경 변수로만 관리
- 파일 업로드는 UploadThing 사용
- SQL Injection 방지 (Drizzle ORM 사용)
- XSS 방지 (React 자동 이스케이프 + DOMPurify)

---

## 7. 🔄 Git 전략

### 브랜치 전략
- **main** 브랜치에 직접 커밋 (단일 개발자)
- Feature 브랜치 사용 안 함
- 테스트 완료 후 즉시 커밋

### 커밋 규칙
- **커밋 메시지**: 한글로 작성
- **커밋 타이밍**: 기능 완성 + 테스트 완료 후
- **자동 푸시**: 승인 불필요
- **커밋 단위**: 작은 기능 단위로 자주 커밋

### 커밋 패턴
```bash
# 1. 개발 서버 실행 및 테스트
npm run dev:all

# 2. 브라우저에서 기능 확인
# - 에러 없는지 확인
# - 의도대로 동작하는지 확인

# 3. 커밋 & 푸시
git add -A
git commit -m "한글 커밋 메시지"
git push
```

### 커밋 메시지 예시
```
Excel 에디터 이미지 삽입 기능 추가
Word 에디터 드래그 이동 버그 수정
PPT 임포트/익스포트 기능 구현
FastAPI 서버 CORS 설정 추가
```

---

## 8. 🗺️ 프로젝트 로드맵

### Phase 1: 기본 에디터 (완료 ✅)
- ✅ Canvas 에디터 (Fabric.js)
- ✅ 프로젝트 CRUD (생성/수정/삭제)
- ✅ 인증 시스템 (NextAuth.js + OAuth)
- ✅ 대시보드 및 템플릿 시스템

### Phase 2: Office 에디터 (완료 ✅)
- ✅ Excel 에디터 (Univer Sheets + Zen Editor)
- ✅ Word 에디터 (Univer Docs + 이미지 드래그)
- ✅ PPT 에디터 (Univer Slides + 슬라이드 관리)
- ✅ FastAPI 파일 변환 서버 (.xlsx, .docx, .pptx)

### Phase 3: 미디어 에디터 (진행 중 🚧)
- ✅ Video 에디터 (Remotion + 타임라인)
  - 씬/레이어 관리
  - 애니메이션 텍스트 (20+ 프리셋)
  - 오디오 비주얼라이제이션
- ⏳ Image 에디터 (tui-image-editor)
  - Fabric.js 프리뷰 레이어
  - 필터 및 크롭 기능

### Phase 4: AI 기능 (예정 📅)
- ⏳ AI 이미지 생성 페이지 (`/create`)
- ⏳ 배경 제거 고도화 (Replicate API)
- ⏳ 템플릿 추천 시스템
- ⏳ AI 보이스 통합 (비디오 에디터)

### Phase 5: 추가 페이지 (예정 📅)
- ⏳ Lounge 페이지 (`/lounge`) - URL clone 방식
- ⏳ Subscription 페이지 (`/subscription`) - Stripe 통합
- ⏳ Links 페이지 (`/links`)
- ⏳ Admin 페이지 (`/admin/*`)

### Phase 6: 프로덕션 배포 (예정 🚀)
- ⏳ 성능 최적화 (번들 사이즈, 이미지 최적화)
- ⏳ Vercel 배포 (Next.js)
- ⏳ Railway/Render 배포 (FastAPI)
- ⏳ 모니터링 시스템 (Sentry, Analytics)

---

## 9. 🎯 최종 결과물

### 1. 다중 에디터 플랫폼
**5개 전문 에디터 통합**
- Canvas 에디터 (Fabric.js) - 디자인 작업
- Excel 에디터 (Univer Sheets) - 스프레드시트
- Word 에디터 (Univer Docs) - 문서 작성
- PPT 에디터 (Univer Slides) - 프레젠테이션
- Video 에디터 (Remotion) - 영상 편집

**통합 UX 시스템**
- HTML 프리뷰 패턴으로 일관된 사용자 경험
- 공통 Toolbar 및 Left/Right Panel 구조
- Feature-based 아키텍처로 독립적 개발

### 2. Office 파일 변환 시스템
**FastAPI + Python 서버**
- `.xlsx` ↔ Univer Sheets snapshot
- `.docx` ↔ Univer Docs snapshot
- `.pptx` ↔ Univer Slides snapshot
- 이미지 Base64 변환 지원
- CORS 설정으로 Next.js와 통합

**변환 라이브러리**
- `openpyxl` (Excel)
- `python-docx` (Word)
- `python-pptx` (PowerPoint)

### 3. 프로덕션 배포
**Frontend (Next.js)**
- 배포: Vercel
- 데이터베이스: Neon PostgreSQL
- 파일 스토리지: UploadThing
- 인증: NextAuth.js

**Backend (FastAPI)**
- 배포: Railway 또는 Render
- API 문서: `/docs` (Swagger UI)
- Python 3.9+

### 4. 기술 문서
- **`README.md`**: 프로젝트 개요, 설치, 사용법
- **`CLAUDE.md`**: Claude Code 전용 개발 가이드
  - 에디터별 구현 패턴
  - 버그 해결 사례
  - 코드 예제 및 주의사항
- **`FastAPI/README.md`**: API 엔드포인트 상세 문서

### 5. 데모 및 문서
- 라이브 데모 사이트
- 각 에디터 사용법 스크린샷
- API 엔드포인트 테스트 결과
- 성능 벤치마크 결과



