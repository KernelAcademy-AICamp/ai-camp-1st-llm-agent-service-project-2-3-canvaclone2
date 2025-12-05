#!/bin/bash

# DB에서 mp4 파일 확인 스크립트

DB_NAME="bbanana_dev"
DB_USER="root"
DB_PASSWORD="root"
DB_HOST="localhost"
DB_PORT="3306"

echo "🔍 DB에서 mp4 파일 확인 중..."

# MariaDB/MySQL 연결 시도 (SSL 비활성화)
mysql -h "$DB_HOST" -P "$DB_PORT" -u "$DB_USER" -p"$DB_PASSWORD" --skip-ssl "$DB_NAME" <<EOF
SELECT 
    COUNT(*) as total_video_assets,
    SUM(CASE WHEN file_url LIKE '%/videos/%' OR s3_file_url LIKE '%/videos/%' OR original_file_url LIKE '%/videos/%' THEN 1 ELSE 0 END) as mp4_files_count,
    SUM(CASE WHEN file_url LIKE '%.mp4%' OR s3_file_url LIKE '%.mp4%' OR original_file_url LIKE '%.mp4%' THEN 1 ELSE 0 END) as mp4_extension_count
FROM assets 
WHERE mode = 'video';

SELECT 
    id, 
    mode, 
    category,
    SUBSTRING(file_url, 1, 100) as file_url_preview,
    SUBSTRING(s3_file_url, 1, 100) as s3_file_url_preview,
    SUBSTRING(original_file_url, 1, 100) as original_file_url_preview,
    status,
    video_encoding_type
FROM assets 
WHERE mode = 'video' 
LIMIT 10;
EOF

echo ""
echo "✅ 확인 완료!"

