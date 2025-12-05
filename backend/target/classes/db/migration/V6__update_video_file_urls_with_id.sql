-- MP4 파일들의 file_url을 실제 S3 경로 형식으로 업데이트
-- users/{userId}/video/general/... -> users/{userId}/videos/general/{id}/...
-- 예: https://bucket.s3.region.amazonaws.com/users/1/video/general/video.mp4
--  -> https://bucket.s3.region.amazonaws.com/users/1/videos/general/40/video.mp4 (id=40인 경우)

-- file_url 업데이트 (단수형 /video/general/ -> 복수형 /videos/general/{id}/)
UPDATE assets
SET file_url = CONCAT(
    SUBSTRING_INDEX(file_url, '/video/general/', 1),
    '/videos/general/',
    id,
    '/',
    SUBSTRING_INDEX(file_url, '/video/general/', -1)
)
WHERE mode = 'video'
  AND file_url IS NOT NULL
  AND file_url LIKE '%/video/general/%'
  AND file_url NOT LIKE '%/videos/general/%/%';

-- s3_file_url 업데이트 (단수형 /video/general/ -> 복수형 /videos/general/{id}/)
UPDATE assets
SET s3_file_url = CONCAT(
    SUBSTRING_INDEX(s3_file_url, '/video/general/', 1),
    '/videos/general/',
    id,
    '/',
    SUBSTRING_INDEX(s3_file_url, '/video/general/', -1)
)
WHERE mode = 'video'
  AND s3_file_url IS NOT NULL
  AND s3_file_url LIKE '%/video/general/%'
  AND s3_file_url NOT LIKE '%/videos/general/%/%';

-- original_file_url 업데이트 (단수형 /video/general/ -> 복수형 /videos/general/{id}/)
UPDATE assets
SET original_file_url = CONCAT(
    SUBSTRING_INDEX(original_file_url, '/video/general/', 1),
    '/videos/general/',
    id,
    '/',
    SUBSTRING_INDEX(original_file_url, '/video/general/', -1)
)
WHERE mode = 'video'
  AND original_file_url IS NOT NULL
  AND original_file_url LIKE '%/video/general/%'
  AND original_file_url NOT LIKE '%/videos/general/%/%';
