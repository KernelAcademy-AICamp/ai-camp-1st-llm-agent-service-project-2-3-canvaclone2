**생성형 AI를 활용한 AI 숏츠 생성 시스템
본 레포지토리는 생성형 AI를 이용한 숏츠 생성기 프로젝트입니다.**

1. 👥 팀원 및 역할

이름	GitHub

김언석 [kimunsuk]

2. 🎯 프로젝트 개요

2.1. 프로젝트 주제

생성형 AI를 활용한 AI 숏츠 생성 시스템

2.2. 제작 배경 (해결하고자 하는 문제)

생성형 AI를 이용한 숏츠 생성기 개발을 통해 다양한 생성형 API를 테스트하고 활용할 수 있는 플랫폼을 구축합니다.

계속해서 쏟아져 나오는 생성형 API의 장단점을 파악하여 활용도나 비용 측면에서 가장 적합한 API를 선택할 수 있도록 합니다.

2.3. 핵심 목표 (제공하는 가치)

AI 생성: 생성형 API를 호출해 이미지와 동영상 생성

편집: 생성/업로드한 이미지와 동영상, 폰트, 사운드 등을 이용하여 1개의 MP4 파일 생성

구독: 유저 구독 및 결제 시스템

결제: 구독 및 크레딧 결제 기능

매매: '좋아요'를 누른 이미지와 동영상은 크리에이터 라운지에 표현되며 타 유저가 크레딧으로 구입 가능

3. 🎬 주요 기능

3.1. 이미지 및 동영상 생성

- 생성형 API를 호출해 이미지와 동영상 생성
- 이미지 생성 모델 선택: 시작 이미지, 프롬프트, 옵션 입력 후 번역, 생성
- 동영상 생성 모델 선택: 시작(끝) 이미지, 동영상, 프롬프트, 옵션
- 생성 대기 중 다른 이미지나 동영상 생성 추가 가능
- 업로드 기능으로 직접 생성하지 않은 이미지나 동영상 추가 가능
- 동영상 생성은 인코딩 작업 동안 대기 (최대 30분 이후 에러 처리)
- 여러 개의 동시 생성 지원

3.2. 숏츠 생성 (편집)

- 여러 개 생성한 동영상(생성/숏츠 동영상)을 편집
- 동영상 시간에 따른 배치
- 폰트 문구 추가
- 배경 사운드 추가
- MP4로 내보내기 (FFmpeg를 통한 동영상, 사운드 처리)

3.3. 크리에이터 라운지 (크레딧 매매)

- '좋아요'를 누른 이미지와 동영상은 크리에이터 라운지에 표현
- 타 유저가 크레딧으로 구입 가능
- 로그인 하지 않아도 크리에이터 라운지 페이지에서 모든 유저의 '좋아요' 에셋 확인 가능
- 로그인된 상태에서만 구입 가능

3.4. 인증 및 관리

- 이메일 로그인, 구글 로그인
- 유저가 생성한 본인의 이미지/동영상 관리
- 관리자 페이지: DB 테이블을 클라우드 저장소에 맞춰 수정/편집 가능
  - 유저 관리
  - 구독/결제 관리
  - 클라우드에 생성된 이미지와 동영상 목록 관리

4. 🛠️ 기술 스택 (Tech Stack)

본 프로젝트는 다음 기술 스택을 기반으로 합니다.

구분	기술

Frontend	 :   React, Vite

Backend	:  Java Spring, FastAPI (Python)

Database : MariaDB

AI / ML : Replicate, Comfyui

Infra / Tools : Docker Desktop, Docker Compose, Kafka, Zookeeper, Git

운영 환경	Python 3.9+, Docker Desktop

5. 🚀 시작하기 (Getting Started)

5.1. 개발 환경 통일

Python 버전: 3.9+

운영 환경: Docker Desktop, Docker Compose

주요 라이브러리: 
requirements.txt 참조 (ai-service/requirements.txt, backend/pom.xml)

5.2. 설치 및 실행

레포지토리 복제

git clone [본 레포지토리 URL]

cd [프로젝트 폴더명]

가상 환경 생성 및 활성화

# Windows

python -m venv venv

.\venv\Scripts\activate

# macOS / Linux

python3 -m venv venv

source venv/bin/activate

의존성 설치

pip install -r requirements.txt

환경 변수 설정 .env.example 파일을 복사하여 .env 파일을 생성하고, 필요한 API Key 등을 입력합니다.

cp .env.example .env

# .env 파일 열어서 [YOUR_API_KEY] 등 수정

서비스 실행

# 예: FastAPI 실행

uvicorn backend.main:app --reload

6. 🌳 레포지토리 구조

/

├── backend/        # Java Spring 백엔드 서버

├── frontend/       # React + Vite 프론트엔드

├── ai-service/     # FastAPI 기반 AI 서비스 (이미지/동영상 생성, 배경 제거, 업스케일)

├── Docker/         # Docker 설정 파일 및 docker-compose

├── scripts/        # 배치 스크립트, 유틸리티

└── README.md       # 프로젝트 소개 문서

7. 룰 & 가이드라인 (Rules & Guidelines)

7.1. 핵심 수행 규칙

매일 오전 10시 KST : 팀 스크럼 진행 (어제 한 일, 오늘 할 일, 장애물 공유)

문서화: 아키텍처, ERD 등 주요 산출물은 [Notion 링크]` 에 문서화하고 팀원과 공유합니다.

환경 통일: Python 및 주요 라이브러리 버전을 통일하여 개발 환경 차이로 인한 문제를 방지합니다. (requirements.txt 준수)

보안: API Key, DB 접속 정보 등 민감 정보는 .env 파일을 사용하며, 절대로 Git에 커밋하지 않습니다. (.gitignore 확인)

7.2. Git 브랜치 전략

본 프로젝트는 Git Flow를 기반으로 한 브랜치 전략을 따릅니다.

master: 최종 릴리즈(배포) 브랜치. (7주차 발표회)

develop: 개발의 중심이 되는 브랜치.

feature/[기능명]: 신규 기능 개발 브랜치. (예: feature/pdf-processing)

개발 완료 후 develop 브랜치로 Pull Request(PR)

hotfix/[버그명]: master 브랜치의 긴급 버그 수정.

[개발 플로우]

feature 브랜치 생성 (git checkout -b feature/my-feature develop)

기능 개발 및 커밋

develop 브랜치로 PR 요청 (코드 리뷰 진행)

develop 브랜치에 Merge

8. 🗓️ 프로젝트 로드맵 (6-Week Plan)

기간: 2025.10.27 ~ 2025.12.05 (6주)

주차	핵심 목표	주요 산출물

Week 1	초기 환경 설정	개발 환경 구성, API 연동 기본 설계 1차

Week 2	기본 기능 구현	이미지/동영상 생성 기능

Week 3	편집 기능 개발	숏츠 편집기 기능 구현

Week 4	결제 및 구독 시스템	구독/결제 기능 구현

Week 5	크리에이터 라운지	크레딧 매매 기능 구현

Week 6	최적화 및 테스트	최종 테스트 및 발표 준비

9. 📄 산출물 링크 (Documentation)

동영상 생성전 까지

[https://nc-ott-bucket.s3.us-east-1.amazonaws.com/videolink/%E1%84%83%E1%85%A9%E1%86%BC%E1%84%8B%E1%85%A7%E1%86%BC%E1%84%89%E1%85%A1%E1%86%BC%E1%84%89%E1%85%A2%E1%86%BC%E1%84%89%E1%85%A5%E1%86%BC%E1%84%8C%E1%85%A5%E1%86%AB%E1%84%81%E1%85%A1%E1%84%8C%E1%85%B5.mp4](https://nc-ott-bucket.s3.us-east-1.amazonaws.com/videolink/%E1%84%83%E1%85%A9%E1%86%BC%E1%84%8B%E1%85%A7%E1%86%BC%E1%84%89%E1%85%A1%E1%86%BC%E1%84%89%E1%85%A2%E1%86%BC%E1%84%89%E1%85%A5%E1%86%BC%E1%84%8C%E1%85%A5%E1%86%AB%E1%84%81%E1%85%A1%E1%84%8C%E1%85%B5.mp4)

동영상 생성 후와 편집기

[https://nc-ott-bucket.s3.us-east-1.amazonaws.com/videolink/%E1%84%83%E1%85%A9%E1%86%BC%E1%84%8B%E1%85%A7%E1%86%BC%E1%84%89%E1%85%A1%E1%86%BC%E1%84%89%E1%85%A2%E1%86%BC%E1%84%89%E1%85%A5%E1%86%BC%E1%84%92%E1%85%AE%E1%84%8B%E1%85%AA+%E1%84%91%E1%85%A7%E1%86%AB%E1%84%8C%E1%85%B5%E1%86%B8.mp4](https://nc-ott-bucket.s3.us-east-1.amazonaws.com/videolink/%E1%84%83%E1%85%A9%E1%86%BC%E1%84%8B%E1%85%A7%E1%86%BC%E1%84%89%E1%85%A1%E1%86%BC%E1%84%89%E1%85%A2%E1%86%BC%E1%84%89%E1%85%A5%E1%86%BC%E1%84%92%E1%85%AE%E1%84%8B%E1%85%AA+%E1%84%91%E1%85%A7%E1%86%AB%E1%84%8C%E1%85%B5%E1%86%B8.mp4)   

관리자 페이지

[https://nc-ott-bucket.s3.us-east-1.amazonaws.com/videolink/%E1%84%80%E1%85%AA%E1%86%AB%E1%84%85%E1%85%B5%E1%84%8C%E1%85%A1%E1%84%91%E1%85%A6%E1%84%8B%E1%85%B5%E1%84%8C%E1%85%B5.mp4](https://nc-ott-bucket.s3.us-east-1.amazonaws.com/videolink/%E1%84%80%E1%85%AA%E1%86%AB%E1%84%85%E1%85%B5%E1%84%8C%E1%85%A1%E1%84%91%E1%85%A6%E1%84%8B%E1%85%B5%E1%84%8C%E1%85%B5.mp4)    

10. 🏁 최종 결과물 (Final Deliverables)

웹 UI 기반 서비스: AI 숏츠 생성 플랫폼

핵심 기능 모듈:

- 이미지 및 동영상 생성 기능 (Replicate, Comfyui 연동)
- 숏츠 편집 기능 (동영상 편집, 폰트 추가, 배경 사운드 추가)
- 구독 및 결제 시스템
- 크리에이터 라운지 (크레딧 매매 시스템)
- 관리자 페이지 (DB 관리, 유저 관리, 구독/결제 관리)

기술 구현:

- Kafka를 통한 비동기 작업 처리
- 동영상 인코딩 (FFmpeg)
- S3 클라우드 저장소 연동
- 이메일/구글 로그인 인증

최종 발표 자료 및 데모 영상

숏츠 테스트 결과물

[https://nc-ott-bucket.s3.us-east-1.amazonaws.com/videolink/%E1%84%89%E1%85%AD%E1%86%BA%E1%84%8E%E1%85%B3%E1%84%80%E1%85%A7%E1%86%AF%E1%84%80%E1%85%AA%E1%84%86%E1%85%AE%E1%86%AF.mp4

구글 드라이브 링크 ( 관련 파일 일체 )

https://drive.google.com/drive/folders/1BkQN6IqXA-PzdkbBZJCk99Ww8G_zMUJa
](https://nc-ott-bucket.s3.us-east-1.amazonaws.com/videolink/%E1%84%89%E1%85%AD%E1%86%BA%E1%84%8E%E1%85%B3%E1%84%80%E1%85%A7%E1%86%AF%E1%84%80%E1%85%AA%E1%84%86%E1%85%AE%E1%86%AF.mp4)
