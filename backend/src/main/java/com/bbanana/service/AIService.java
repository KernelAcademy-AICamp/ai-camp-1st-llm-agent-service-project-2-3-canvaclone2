package com.bbanana.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.util.HashMap;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Slf4j
public class AIService {
    
    @Value("${ai.image.provider:replicate}")
    private String imageProvider;
    
    @Value("${ai.image.api-key:}")
    private String imageApiKey;
    
    @Value("${ai.video.provider:replicate}")
    private String videoProvider;
    
    @Value("${ai.video.api-key:}")
    private String videoApiKey;
    
    private static final String REPLICATE_API_URL = "https://api.replicate.com/v1";
    
    public Mono<Map<String, Object>> generateImage(String prompt, String model, String aspectRatio) {
        if (imageApiKey.isEmpty()) {
            log.warn("AI Image API key is not configured");
            return Mono.error(new RuntimeException("AI 이미지 생성 서비스가 설정되지 않았습니다."));
        }
        
        if ("replicate".equals(imageProvider)) {
            return generateWithReplicate(prompt, model, "image", aspectRatio);
        }
        
        return Mono.error(new RuntimeException("지원하지 않는 이미지 생성 제공자입니다."));
    }
    
    public Mono<Map<String, Object>> generateVideo(String prompt, String model, String aspectRatio) {
        if (videoApiKey.isEmpty()) {
            log.warn("AI Video API key is not configured");
            return Mono.error(new RuntimeException("AI 영상 생성 서비스가 설정되지 않았습니다."));
        }
        
        if ("replicate".equals(videoProvider)) {
            return generateWithReplicate(prompt, model, "video", aspectRatio);
        }
        
        return Mono.error(new RuntimeException("지원하지 않는 영상 생성 제공자입니다."));
    }
    
    private Mono<Map<String, Object>> generateWithReplicate(String prompt, String model, String type, String aspectRatio) {
        String apiKey = "image".equals(type) ? imageApiKey : videoApiKey;
        
        WebClient webClient = WebClient.builder()
                .baseUrl(REPLICATE_API_URL)
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Token " + apiKey)
                .defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .build();
        
        Map<String, Object> input = new HashMap<>();
        input.put("prompt", prompt);
        
        // 모델별 추가 파라미터 설정
        if (model.contains("flux")) {
            input.put("aspect_ratio", aspectRatio != null ? aspectRatio : "16:9");
            input.put("output_format", "mp4");
        } else if ("video".equals(type) && aspectRatio != null) {
            // 비디오 모델에 aspectRatio 전달
            input.put("aspect_ratio", aspectRatio);
        }
        
        Map<String, Object> requestBody = new HashMap<>();
        requestBody.put("version", getModelVersion(model, type));
        requestBody.put("input", input);
        
        return webClient
                .post()
                .uri("/predictions")
                .bodyValue(requestBody)
                .retrieve()
                .bodyToMono(new org.springframework.core.ParameterizedTypeReference<Map<String, Object>>() {})
                .doOnError(error -> log.error("AI generation failed: {}", error.getMessage()));
    }
    
    private String getModelVersion(String model, String type) {
        // Replicate 모델 버전 매핑
        Map<String, String> modelVersions = new HashMap<>();
        
        if ("image".equals(type)) {
            modelVersions.put("nano-banana", "black-forest-labs/flux-dev");
            modelVersions.put("flux", "black-forest-labs/flux-dev");
            modelVersions.put("stable-diffusion", "stability-ai/stable-diffusion");
            modelVersions.put("midjourney", "prompthero/openjourney-v4");
            modelVersions.put("google-imagen-3", "google/imagen-3");
            modelVersions.put("seedean-v3", "black-forest-labs/flux-dev");
            modelVersions.put("dalle-3", "openai/dall-e-3");
        } else {
            modelVersions.put("sora", "stability-ai/stable-video-diffusion");
            modelVersions.put("runway", "anotherjesse/zeroscope-v2-xl");
            modelVersions.put("veo3.1", "runwayml/gen-3");
            modelVersions.put("hailuo-2.3", "minimax/hailuo-2.3");
            modelVersions.put("hailuo-2.3-fast", "minimax/hailuo-2.3-fast");
            modelVersions.put("hailuo2.3", "minimax/hailuo-02-fast"); // 레거시 호환
            modelVersions.put("seedance-v1", "stability-ai/stable-video-diffusion");
        }
        
        return modelVersions.getOrDefault(model, modelVersions.get("flux"));
    }
    
    public Mono<Map<String, Object>> checkGenerationStatus(String predictionId, String type) {
        String apiKey = "image".equals(type) ? imageApiKey : videoApiKey;
        
        WebClient webClient = WebClient.builder()
                .baseUrl(REPLICATE_API_URL)
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Token " + apiKey)
                .build();
        
        return webClient
                .get()
                .uri("/predictions/" + predictionId)
                .retrieve()
                .bodyToMono(new org.springframework.core.ParameterizedTypeReference<Map<String, Object>>() {});
    }
}

