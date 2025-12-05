package com.bbanana.service.cdn;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * AWS CloudFront CDN Provider
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AwsCloudFrontCdnProvider implements CdnProvider {
    
    @Value("${aws.cloudfront.distribution-id:}")
    private String distributionId;
    
    @Value("${aws.cloudfront.domain:}")
    private String cloudfrontDomain;
    
    @Override
    public String generateCdnUrl(String originUrl) {
        if (cloudfrontDomain == null || cloudfrontDomain.isEmpty()) {
            // CloudFront 도메인이 설정되지 않으면 원본 URL 반환
            return originUrl;
        }
        
        // S3 URL을 CloudFront URL로 변환
        // 예: https://bucket.s3.region.amazonaws.com/key -> https://d1234.cloudfront.net/key
        if (originUrl.contains("amazonaws.com")) {
            String key = extractKeyFromS3Url(originUrl);
            return String.format("https://%s/%s", cloudfrontDomain, key);
        }
        
        return originUrl;
    }
    
    @Override
    public String invalidateCache(String url) {
        // CloudFront 캐시 무효화는 AWS SDK 필요
        // 현재는 간단히 로그만 남김
        log.info("CloudFront cache invalidation requested for: {}", url);
        return "invalidation-" + System.currentTimeMillis();
    }
    
    @Override
    public String getProviderName() {
        return "aws";
    }
    
    private String extractKeyFromS3Url(String s3Url) {
        int index = s3Url.indexOf(".amazonaws.com/");
        if (index == -1) {
            return s3Url;
        }
        return s3Url.substring(index + ".amazonaws.com/".length());
    }
}

