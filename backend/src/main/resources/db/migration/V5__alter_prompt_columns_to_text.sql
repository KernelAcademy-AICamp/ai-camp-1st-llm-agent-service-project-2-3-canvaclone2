-- V5__alter_prompt_columns_to_text.sql
-- 프롬프트 컬럼을 TEXT 타입으로 변경 (긴 프롬프트 지원)

-- ai_generation_jobs 테이블의 prompt 컬럼을 TEXT로 변경
ALTER TABLE ai_generation_jobs MODIFY COLUMN prompt TEXT NOT NULL;

-- assets 테이블의 prompt 컬럼을 TEXT로 변경
ALTER TABLE assets MODIFY COLUMN prompt TEXT NOT NULL;

