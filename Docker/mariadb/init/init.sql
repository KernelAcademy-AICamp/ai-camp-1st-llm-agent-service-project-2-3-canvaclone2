-- MariaDB 초기화 스크립트
-- 데이터베이스가 이미 존재하면 이 스크립트는 실행되지 않습니다.

CREATE DATABASE IF NOT EXISTS bbanana CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

USE bbanana;

-- 필요한 경우 초기 데이터나 스키마 변경을 여기에 추가할 수 있습니다.
-- Spring Boot JPA가 자동으로 테이블을 생성하므로 여기서는 기본 설정만 합니다.

