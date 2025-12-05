package com.bbanana.controller;

import com.bbanana.entity.AIModel;
import com.bbanana.repository.AIModelRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/models")
@RequiredArgsConstructor
@Slf4j
public class ModelController {
    
    private final AIModelRepository modelRepository;
    
    @Value("${ai.video.api-key:}")
    private String videoApiKey;
    
    @Value("${ai.image.api-key:}")
    private String imageApiKey;
    
    private static final String REPLICATE_API_URL = "https://api.replicate.com/v1";
    
    @GetMapping
    public ResponseEntity<List<AIModel>> getModels(@RequestParam(required = false) String mode) {
        List<AIModel> models;
        if (mode != null && !mode.isEmpty()) {
            models = modelRepository.findByModeAndIsActiveTrueOrderByDisplayOrderAsc(mode);
        } else {
            models = modelRepository.findByIsActiveTrueOrderByDisplayOrderAsc();
        }
        return ResponseEntity.ok(models);
    }
    
    @GetMapping("/{modelId}/schema")
    @SuppressWarnings("unchecked")
    public Mono<ResponseEntity<Map<String, Object>>> getModelSchema(@PathVariable String modelId) {
        log.info("모델 스키마 조회 요청: {}", modelId);
        
        // 모델 ID를 Replicate 모델 이름으로 변환
        String replicateModelName = getReplicateModelName(modelId);
        if (replicateModelName == null) {
            return Mono.just(ResponseEntity.badRequest().<Map<String, Object>>body(Map.of("error", "지원하지 않는 모델입니다: " + modelId)));
        }
        
        // API 키 선택 (비디오 모델이면 videoApiKey, 이미지 모델이면 imageApiKey)
        String apiKey = isVideoModel(modelId) ? videoApiKey : imageApiKey;
        if (apiKey == null || apiKey.isEmpty()) {
            return Mono.just(ResponseEntity.badRequest().<Map<String, Object>>body(Map.of("error", "API 키가 설정되지 않았습니다.")));
        }
        
        WebClient webClient = WebClient.builder()
                .baseUrl(REPLICATE_API_URL)
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Token " + apiKey)
                .build();
        
        return webClient
                .get()
                .uri("/models/" + replicateModelName)
                .retrieve()
                .bodyToMono(new org.springframework.core.ParameterizedTypeReference<Map<String, Object>>() {})
                .map(modelInfo -> {
                    // latest_version.openapi_schema.components.schemas.Input 추출
                    Object latestVersionObj = modelInfo.get("latest_version");
                    if (latestVersionObj == null || !(latestVersionObj instanceof Map)) {
                        return ResponseEntity.<Map<String, Object>>ok(Map.of("error", "모델 버전 정보를 찾을 수 없습니다."));
                    }
                    Map<String, Object> latestVersion = (Map<String, Object>) latestVersionObj;
                    
                    Object openapiSchemaObj = latestVersion.get("openapi_schema");
                    if (openapiSchemaObj == null || !(openapiSchemaObj instanceof Map)) {
                        return ResponseEntity.<Map<String, Object>>ok(Map.of("error", "OpenAPI 스키마를 찾을 수 없습니다."));
                    }
                    Map<String, Object> openapiSchema = (Map<String, Object>) openapiSchemaObj;
                    
                    Object componentsObj = openapiSchema.get("components");
                    if (componentsObj == null || !(componentsObj instanceof Map)) {
                        return ResponseEntity.<Map<String, Object>>ok(Map.of("error", "Components를 찾을 수 없습니다."));
                    }
                    Map<String, Object> components = (Map<String, Object>) componentsObj;
                    
                    Object schemasObj = components.get("schemas");
                    if (schemasObj == null || !(schemasObj instanceof Map)) {
                        return ResponseEntity.<Map<String, Object>>ok(Map.of("error", "Schemas를 찾을 수 없습니다."));
                    }
                    Map<String, Object> schemas = (Map<String, Object>) schemasObj;
                    
                    Object inputSchemaObj = schemas.get("Input");
                    if (inputSchemaObj == null || !(inputSchemaObj instanceof Map)) {
                        return ResponseEntity.<Map<String, Object>>ok(Map.of("error", "Input 스키마를 찾을 수 없습니다."));
                    }
                    Map<String, Object> inputSchema = (Map<String, Object>) inputSchemaObj;
                    
                    log.info("모델 스키마 조회 성공: {}", modelId);
                    return ResponseEntity.<Map<String, Object>>ok(inputSchema);
                })
                .onErrorResume(error -> {
                    log.error("모델 스키마 조회 실패: {}", error.getMessage(), error);
                    // 에러 상세 정보 로깅
                    if (error instanceof org.springframework.web.reactive.function.client.WebClientResponseException) {
                        org.springframework.web.reactive.function.client.WebClientResponseException webClientError = 
                            (org.springframework.web.reactive.function.client.WebClientResponseException) error;
                        log.error("Replicate API 응답: 상태={}, 본문={}", 
                            webClientError.getStatusCode(), 
                            webClientError.getResponseBodyAsString());
                    }
                    return Mono.just(ResponseEntity.status(500).body(Map.of(
                        "error", "스키마 조회 실패: " + error.getMessage(),
                        "details", error.getClass().getSimpleName()
                    )));
                });
    }
    
    private String getReplicateModelName(String modelId) {
        Map<String, String> modelMapping = new HashMap<>();
        // 비디오 모델
        modelMapping.put("hailuo-2.3", "minimax/hailuo-2.3");
        modelMapping.put("hailuo-2.3-fast", "minimax/hailuo-2.3-fast");
        modelMapping.put("hailuo2.3", "minimax/hailuo-02-fast"); // 레거시 호환
        modelMapping.put("sora-2", "openai/sora-2");
        modelMapping.put("veo3.1", "google/veo-3");
        modelMapping.put("veo3.1-fast", "google/veo-3.1-fast");
        modelMapping.put("seedance-v1", "stability-ai/stable-video-diffusion");
        // 이미지 모델
        modelMapping.put("nano-banana", "google/nano-banana");
        modelMapping.put("nano-banana-pro", "google/nano-banana-pro");
        modelMapping.put("google-imagen-3", "google/imagen-3");
        modelMapping.put("seedean-v3", "black-forest-labs/flux-dev");
        modelMapping.put("stable-diffusion", "stability-ai/stable-diffusion");
        modelMapping.put("midjourney", "prompthero/openjourney-v4");
        
        return modelMapping.get(modelId);
    }
    
    private boolean isVideoModel(String modelId) {
        return modelId.startsWith("hailuo") || 
               modelId.equals("sora-2") || 
               modelId.equals("veo3.1") || 
               modelId.equals("veo3.1-fast") || 
               modelId.equals("seedance-v1");
    }
}

