-- Asset 테이블에 Replicate URL과 S3 URL 컬럼 추가
-- 기존 file_url, thumbnail_url은 레거시 호환성을 위해 유지
-- 컬럼이 이미 존재하는 경우를 대비해 조건부 추가

SET @dbname = DATABASE();
SET @tablename = 'assets';
SET @columnname = 'replicate_file_url';
SET @preparedStatement = (SELECT IF(
  (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE
      (TABLE_SCHEMA = @dbname)
      AND (TABLE_NAME = @tablename)
      AND (COLUMN_NAME = @columnname)
  ) > 0,
  'SELECT 1',
  CONCAT('ALTER TABLE ', @tablename, ' ADD COLUMN ', @columnname, ' VARCHAR(500) NULL COMMENT ''Replicate 원본 파일 URL'';')
));
PREPARE alterIfNotExists FROM @preparedStatement;
EXECUTE alterIfNotExists;
DEALLOCATE PREPARE alterIfNotExists;

SET @columnname = 'replicate_thumbnail_url';
SET @preparedStatement = (SELECT IF(
  (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE
      (TABLE_SCHEMA = @dbname)
      AND (TABLE_NAME = @tablename)
      AND (COLUMN_NAME = @columnname)
  ) > 0,
  'SELECT 1',
  CONCAT('ALTER TABLE ', @tablename, ' ADD COLUMN ', @columnname, ' VARCHAR(500) NULL COMMENT ''Replicate 원본 썸네일 URL'';')
));
PREPARE alterIfNotExists FROM @preparedStatement;
EXECUTE alterIfNotExists;
DEALLOCATE PREPARE alterIfNotExists;

SET @columnname = 's3_file_url';
SET @preparedStatement = (SELECT IF(
  (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE
      (TABLE_SCHEMA = @dbname)
      AND (TABLE_NAME = @tablename)
      AND (COLUMN_NAME = @columnname)
  ) > 0,
  'SELECT 1',
  CONCAT('ALTER TABLE ', @tablename, ' ADD COLUMN ', @columnname, ' VARCHAR(500) NULL COMMENT ''S3 파일 URL'';')
));
PREPARE alterIfNotExists FROM @preparedStatement;
EXECUTE alterIfNotExists;
DEALLOCATE PREPARE alterIfNotExists;

SET @columnname = 's3_thumbnail_url';
SET @preparedStatement = (SELECT IF(
  (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE
      (TABLE_SCHEMA = @dbname)
      AND (TABLE_NAME = @tablename)
      AND (COLUMN_NAME = @columnname)
  ) > 0,
  'SELECT 1',
  CONCAT('ALTER TABLE ', @tablename, ' ADD COLUMN ', @columnname, ' VARCHAR(500) NULL COMMENT ''S3 썸네일 URL'';')
));
PREPARE alterIfNotExists FROM @preparedStatement;
EXECUTE alterIfNotExists;
DEALLOCATE PREPARE alterIfNotExists;

-- 기존 데이터 마이그레이션: file_url이 Replicate URL인 경우 replicate_file_url로 복사
-- file_url이 S3 URL인 경우 s3_file_url로 복사
UPDATE assets 
SET 
    replicate_file_url = CASE 
        WHEN file_url IS NOT NULL AND (file_url LIKE '%replicate.delivery%' OR file_url LIKE '%replicate.com%') 
        THEN file_url 
        ELSE NULL 
    END,
    replicate_thumbnail_url = CASE 
        WHEN thumbnail_url IS NOT NULL AND (thumbnail_url LIKE '%replicate.delivery%' OR thumbnail_url LIKE '%replicate.com%') 
        THEN thumbnail_url 
        ELSE NULL 
    END,
    s3_file_url = CASE 
        WHEN file_url IS NOT NULL AND (file_url LIKE '%amazonaws.com%' OR file_url LIKE '%s3.%') 
        THEN file_url 
        ELSE NULL 
    END,
    s3_thumbnail_url = CASE 
        WHEN thumbnail_url IS NOT NULL AND (thumbnail_url LIKE '%amazonaws.com%' OR thumbnail_url LIKE '%s3.%') 
        THEN thumbnail_url 
        ELSE NULL 
    END
WHERE file_url IS NOT NULL OR thumbnail_url IS NOT NULL;

