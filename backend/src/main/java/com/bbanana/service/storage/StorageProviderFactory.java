package com.bbanana.service.storage;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Storage Provider Factory
 * 설정에 따라 AWS S3 또는 Cloudflare R2를 반환
 */
@Component
@RequiredArgsConstructor
public class StorageProviderFactory {
    
    private final AwsS3StorageProvider awsS3StorageProvider;
    private final CloudflareR2StorageProvider cloudflareR2StorageProvider;
    
    @Value("${storage.provider:aws}")
    private String defaultProvider;
    
    /**
     * 기본 Storage Provider 반환
     */
    public StorageProvider getDefaultProvider() {
        return getProvider(defaultProvider);
    }
    
    /**
     * Provider 이름으로 Storage Provider 반환
     */
    public StorageProvider getProvider(String providerName) {
        if (providerName == null || providerName.isEmpty()) {
            providerName = defaultProvider;
        }
        
        switch (providerName.toLowerCase()) {
            case "aws":
                return awsS3StorageProvider;
            case "cloudflare":
                return cloudflareR2StorageProvider;
            default:
                throw new IllegalArgumentException("Unknown storage provider: " + providerName);
        }
    }
}

