package com.bbanana.service.cdn;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Cloudflare CDN Provider
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class CloudflareCdnProvider implements CdnProvider {
    
    @Value("${cloudflare.cdn.zone-id:}")
    private String zoneId;
    
    @Value("${cloudflare.cdn.api-token:}")
    private String apiToken;
    
    @Value("${cloudflare.cdn.domain:}")
    private String cdnDomain;
    
    @Override
    public String generateCdnUrl(String originUrl) {
        if (cdnDomain == null || cdnDomain.isEmpty()) {
            // CDN 도메인이 설정되지 않으면 원본 URL 반환
            return originUrl;
        }
        
        // R2 URL을 Cloudflare CDN URL로 변환
        // 예: https://bucket.r2.dev/key -> https://cdn.example.com/key
        if (originUrl.contains(".r2.dev")) {
            String key = extractKeyFromR2Url(originUrl);
            return String.format("https://%s/%s", cdnDomain, key);
        }
        
        return originUrl;
    }
    
    @Override
    public String invalidateCache(String url) {
        // Cloudflare 캐시 무효화는 API 호출 필요
        // 현재는 간단히 로그만 남김
        log.info("Cloudflare cache invalidation requested for: {}", url);
        return "purge-" + System.currentTimeMillis();
    }
    
    @Override
    public String getProviderName() {
        return "cloudflare";
    }
    
    private String extractKeyFromR2Url(String r2Url) {
        int index = r2Url.indexOf(".r2.dev/");
        if (index == -1) {
            return r2Url;
        }
        return r2Url.substring(index + ".r2.dev/".length());
    }
}

