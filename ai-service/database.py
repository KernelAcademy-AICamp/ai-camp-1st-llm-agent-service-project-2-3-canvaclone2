# 데이터베이스 연결 및 세션 관리 모듈
# docs/ARCHITECTURE.md의 "MariaDB" 컴포넌트 구현
# SQLAlchemy를 사용하여 데이터베이스 연결 및 ORM 기능 제공

from sqlalchemy import create_engine
from sqlalchemy.ext.declarative import declarative_base
from sqlalchemy.orm import sessionmaker
import os
from dotenv import load_dotenv

# 환경 변수 로드 (.env 파일에서 DB 설정값 읽기)
load_dotenv()

# MariaDB 연결 설정
# docs/ARCHITECTURE.md의 데이터베이스 설정에 따라 환경 변수로 구성
DB_HOST = os.getenv("DB_HOST", "localhost")  # DB 서버 호스트
DB_PORT = os.getenv("DB_PORT", "3306")  # DB 포트 (기본 MariaDB 포트)
DB_USER = os.getenv("DB_USER", "root")  # DB 사용자명
DB_PASSWORD = os.getenv("DB_PASSWORD", "root")  # DB 비밀번호
DB_NAME = os.getenv("DB_NAME", "bbanana_dev")  # 데이터베이스 이름

# SQLAlchemy 데이터베이스 URL 구성
# PyMySQL 드라이버 사용, UTF-8 인코딩 설정
DATABASE_URL = f"mysql+pymysql://{DB_USER}:{DB_PASSWORD}@{DB_HOST}:{DB_PORT}/{DB_NAME}?charset=utf8mb4"

# SQLAlchemy 엔진 생성
# 연결 풀링 및 연결 관리 설정
engine = create_engine(
    DATABASE_URL,
    pool_pre_ping=True,  # 연결 유효성 검사 (연결 끊김 방지)
    pool_recycle=3600,  # 1시간마다 연결 재활용 (타임아웃 방지)
    echo=False  # SQL 쿼리 로깅 비활성화 (프로덕션에서 성능 향상)
)

# 데이터베이스 세션 팩토리 생성
# autocommit=False: 명시적 commit 필요
# autoflush=False: 명시적 flush 필요
SessionLocal = sessionmaker(autocommit=False, autoflush=False, bind=engine)

# SQLAlchemy 기본 클래스
# 모든 모델 클래스의 부모 클래스로 사용
Base = declarative_base()

def get_db():
    """
    FastAPI 의존성 주입을 위한 데이터베이스 세션 생성기

    FastAPI의 Depends()와 함께 사용하여 각 요청마다 새로운 DB 세션 제공
    요청 처리 완료 후 자동으로 세션 정리 (컨텍스트 매니저 패턴)

    Yields:
        Session: SQLAlchemy 데이터베이스 세션 객체
    """
    db = SessionLocal()
    try:
        yield db
    finally:
        db.close()

def init_db():
    """
    데이터베이스 초기화 함수

    현재는 별도 초기화 로직 없음 (테이블은 Spring Boot에서 Flyway로 관리)
    필요시 SQLAlchemy 모델 기반 테이블 생성 가능

    docs/ARCHITECTURE.md의 데이터베이스 스키마 관리 방식:
    - 메인 스키마: Spring Boot + Flyway
    - AI 서비스: 독립적 스키마 또는 공유 스키마 사용 가능
    """
    # 여기서 필요한 테이블을 생성할 수 있습니다
    # Base.metadata.create_all(bind=engine)
    pass

