package com.bbanana.service.cdn;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * CDN Provider Factory
 */
@Component
@RequiredArgsConstructor
public class CdnProviderFactory {
    
    private final AwsCloudFrontCdnProvider awsCloudFrontCdnProvider;
    private final CloudflareCdnProvider cloudflareCdnProvider;
    
    @Value("${storage.cdn.provider:aws}")
    private String defaultProvider;
    
    /**
     * 기본 CDN Provider 반환
     */
    public CdnProvider getDefaultProvider() {
        return getProvider(defaultProvider);
    }
    
    /**
     * Provider 이름으로 CDN Provider 반환
     */
    public CdnProvider getProvider(String providerName) {
        if (providerName == null || providerName.isEmpty()) {
            providerName = defaultProvider;
        }
        
        switch (providerName.toLowerCase()) {
            case "aws":
                return awsCloudFrontCdnProvider;
            case "cloudflare":
                return cloudflareCdnProvider;
            default:
                throw new IllegalArgumentException("Unknown CDN provider: " + providerName);
        }
    }
}

