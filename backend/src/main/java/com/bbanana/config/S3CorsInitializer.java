package com.bbanana.config;

import com.bbanana.service.S3Service;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class S3CorsInitializer {

    private final S3Service s3Service;

    @EventListener(ApplicationReadyEvent.class)
    public void initS3Cors() {
        log.info("Initializing S3 CORS configuration...");
        try {
            // 기본 버킷에 대해 CORS 설정 적용
            s3Service.configureBucketCors(null);
            log.info("S3 CORS configuration initialized successfully.");
        } catch (Exception e) {
            log.error("Failed to initialize S3 CORS configuration: {}", e.getMessage());
            // 초기화 실패가 애플리케이션 시작을 막지 않도록 함
        }
    }
}

