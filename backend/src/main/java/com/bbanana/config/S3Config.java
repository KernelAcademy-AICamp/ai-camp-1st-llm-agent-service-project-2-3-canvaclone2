package com.bbanana.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

@Configuration
public class S3Config {
    
    @Value("${aws.s3.access-key:}")
    private String accessKey;
    
    @Value("${aws.s3.secret-key:}")
    private String secretKey;
    
    @Value("${aws.s3.region:ap-northeast-2}")
    private String region;
    
    @Bean
    public S3Client s3Client() {
        if (accessKey.isEmpty() || secretKey.isEmpty()) {
            // 설정이 없으면 null 반환 (로컬 파일 시스템 사용)
            return null;
        }
        
        AwsBasicCredentials awsCreds = AwsBasicCredentials.create(accessKey, secretKey);
        
        return S3Client.builder()
                .region(Region.of(region))
                .credentialsProvider(StaticCredentialsProvider.create(awsCreds))
                .build();
    }
    
    @Value("${aws.s3.bucket-name:}")
    private String bucketName;
    
    public String getBucketName() {
        return bucketName;
    }
}

