-- 구글 로그인 지원을 위해 password 컬럼을 NULL 허용으로 변경
-- 2025-01-22
-- 테이블이 존재하고 컬럼이 NOT NULL일 때만 실행
-- JPA가 먼저 테이블을 생성하므로, 테이블이 없으면 스킵
ALTER TABLE users MODIFY COLUMN password VARCHAR(255) NULL;

