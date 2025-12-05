-- hls_playlist_url, thumbnail_url, s3_thumbnail_url에 빠진 general 추가
-- users/{userId}/assets/{assetId}/... -> users/{userId}/assets/general/{assetId}/...

-- hls_playlist_url 업데이트 (general이 빠진 경우)
UPDATE assets
SET hls_playlist_url = CONCAT(
    SUBSTRING_INDEX(hls_playlist_url, '/assets/', 1),
    '/assets/general/',
    SUBSTRING_INDEX(hls_playlist_url, '/assets/', -1)
)
WHERE mode = 'video'
  AND hls_playlist_url IS NOT NULL
  AND hls_playlist_url LIKE '%/assets/%/hls/%'
  AND hls_playlist_url NOT LIKE '%/assets/general/%';

-- thumbnail_url 업데이트 (general이 빠진 경우)
UPDATE assets
SET thumbnail_url = CONCAT(
    SUBSTRING_INDEX(thumbnail_url, '/assets/', 1),
    '/assets/general/',
    SUBSTRING_INDEX(thumbnail_url, '/assets/', -1)
)
WHERE mode = 'video'
  AND thumbnail_url IS NOT NULL
  AND thumbnail_url LIKE '%/assets/%/thumbnails/%'
  AND thumbnail_url NOT LIKE '%/assets/general/%';

-- s3_thumbnail_url 업데이트 (general이 빠진 경우)
UPDATE assets
SET s3_thumbnail_url = CONCAT(
    SUBSTRING_INDEX(s3_thumbnail_url, '/assets/', 1),
    '/assets/general/',
    SUBSTRING_INDEX(s3_thumbnail_url, '/assets/', -1)
)
WHERE mode = 'video'
  AND s3_thumbnail_url IS NOT NULL
  AND s3_thumbnail_url LIKE '%/assets/%/thumbnails/%'
  AND s3_thumbnail_url NOT LIKE '%/assets/general/%';

