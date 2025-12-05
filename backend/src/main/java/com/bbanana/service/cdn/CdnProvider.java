package com.bbanana.service.cdn;

/**
 * CDN Provider 인터페이스
 * AWS CloudFront와 Cloudflare CDN을 추상화
 */
public interface CdnProvider {
    
    /**
     * CDN URL 생성
     * 
     * @param originUrl 원본 파일 URL (S3/R2)
     * @return CDN URL
     */
    String generateCdnUrl(String originUrl);
    
    /**
     * CDN 캐시 무효화
     * 
     * @param url 무효화할 URL
     * @return 무효화 ID
     */
    String invalidateCache(String url);
    
    /**
     * Provider 이름
     * 
     * @return "aws" or "cloudflare"
     */
    String getProviderName();
}

