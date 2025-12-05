-- S3 URL을 CloudFront URL로 변환
-- 파일은 S3에 저장되지만, 접근 URL은 CloudFront를 통해 제공
-- S3 URL 패턴: https://bucket.s3.region.amazonaws.com/key
-- CloudFront URL 패턴: https://<cloudfront-domain>/key

SET @cloudfront_domain = '';

-- s3_file_url 변환
UPDATE assets
SET s3_file_url = CONCAT('https://', @cloudfront_domain, '/', 
    SUBSTRING_INDEX(s3_file_url, '.amazonaws.com/', -1))
WHERE s3_file_url IS NOT NULL
  AND s3_file_url LIKE '%amazonaws.com%'
  AND s3_file_url NOT LIKE CONCAT('%', @cloudfront_domain, '%');

-- s3_thumbnail_url 변환
UPDATE assets
SET s3_thumbnail_url = CONCAT('https://', @cloudfront_domain, '/', 
    SUBSTRING_INDEX(s3_thumbnail_url, '.amazonaws.com/', -1))
WHERE s3_thumbnail_url IS NOT NULL
  AND s3_thumbnail_url LIKE '%amazonaws.com%'
  AND s3_thumbnail_url NOT LIKE CONCAT('%', @cloudfront_domain, '%');

-- hls_playlist_url 변환
UPDATE assets
SET hls_playlist_url = CONCAT('https://', @cloudfront_domain, '/', 
    SUBSTRING_INDEX(hls_playlist_url, '.amazonaws.com/', -1))
WHERE hls_playlist_url IS NOT NULL
  AND hls_playlist_url LIKE '%amazonaws.com%'
  AND hls_playlist_url NOT LIKE CONCAT('%', @cloudfront_domain, '%');

-- original_file_url 변환
UPDATE assets
SET original_file_url = CONCAT('https://', @cloudfront_domain, '/', 
    SUBSTRING_INDEX(original_file_url, '.amazonaws.com/', -1))
WHERE original_file_url IS NOT NULL
  AND original_file_url LIKE '%amazonaws.com%'
  AND original_file_url NOT LIKE CONCAT('%', @cloudfront_domain, '%');

-- encoded_file_url 변환
UPDATE assets
SET encoded_file_url = CONCAT('https://', @cloudfront_domain, '/', 
    SUBSTRING_INDEX(encoded_file_url, '.amazonaws.com/', -1))
WHERE encoded_file_url IS NOT NULL
  AND encoded_file_url LIKE '%amazonaws.com%'
  AND encoded_file_url NOT LIKE CONCAT('%', @cloudfront_domain, '%');

-- file_url 변환 (S3 URL인 경우만, Replicate URL은 제외)
UPDATE assets
SET file_url = CONCAT('https://', @cloudfront_domain, '/', 
    SUBSTRING_INDEX(file_url, '.amazonaws.com/', -1))
WHERE file_url IS NOT NULL
  AND file_url LIKE '%amazonaws.com%'
  AND file_url NOT LIKE CONCAT('%', @cloudfront_domain, '%')
  AND (file_url NOT LIKE '%replicate.delivery%' AND file_url NOT LIKE '%replicate.com%');
