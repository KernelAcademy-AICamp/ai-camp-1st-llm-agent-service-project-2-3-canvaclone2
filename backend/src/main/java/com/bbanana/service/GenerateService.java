package com.bbanana.service;

import com.bbanana.dto.GenerateRequest;
import com.bbanana.dto.GenerateStartResponse;
import com.bbanana.entity.AIGenerationJob;
import com.bbanana.entity.User;
import com.bbanana.repository.AIGenerationJobRepository;
import com.bbanana.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import reactor.core.publisher.Mono;

@Service
@RequiredArgsConstructor
@Slf4j
public class GenerateService {
    
    private final UserRepository userRepository;
    private final AIGenerationJobRepository jobRepository;
    private final KafkaAIService kafkaAIService;
    
    /**
     * Kafka 비동기 큐 기반 생성 시작
     * - 크레딧 차감
     * - Job(queued) 저장
     * - Kafka 요청 발행
     * - requestId 반환
     */
    @Transactional
    public Mono<GenerateStartResponse> generate(GenerateRequest request, String email) {
        return Mono.fromCallable(() -> {
            log.info("GenerateService.generate() 시작 - Email: {}, Model: {}", email, request.getModel());
            
            // 사용자 조회
            if (email == null || email.isEmpty()) {
                log.error("사용자 이메일이 없습니다. 인증이 필요합니다.");
                throw new RuntimeException("로그인이 필요합니다. 로그인 후 다시 시도해주세요.");
            }
            
            log.info("사용자 조회 시도 - Email: {}", email);
            User user = userRepository.findByEmail(email)
                    .orElseThrow(() -> {
                        log.error("사용자를 찾을 수 없습니다 - Email: {}", email);
                        return new RuntimeException("사용자를 찾을 수 없습니다. Email: " + email);
                    });
            log.info("사용자 조회 성공 - UserId: {}, Credits: {}", user.getId(), user.getCredits());
            
            // 모델별 크레딧 비용 계산
            int creditCost = getModelCreditCost(request.getModel());
            log.info("크레딧 비용 계산 - Model: {}, Cost: {}", request.getModel(), creditCost);
            
            // 크레딧 차감
            if (user.getCredits() < creditCost) {
                log.error("크레딧 부족 - 필요: {}, 보유: {}", creditCost, user.getCredits());
                throw new RuntimeException("크레딧이 부족합니다. 필요: " + creditCost + ", 보유: " + user.getCredits());
            }
            user.setCredits(user.getCredits() - creditCost);
            log.info("크레딧 차감 완료 - 차감 후 크레딧: {}", user.getCredits());
            userRepository.save(user);
            log.info("사용자 정보 저장 완료");
            
            // 요청 데이터 상세 로깅
            log.info("=== 생성 요청 데이터 상세 ===");
            log.info("Mode: {}", request.getMode());
            log.info("Model: {}", request.getModel());
            log.info("AspectRatio: {}", request.getAspectRatio());
            log.info("Prompt: {}", request.getPrompt() != null ? request.getPrompt().substring(0, Math.min(100, request.getPrompt().length())) : "null");
            log.info("Image: {}", request.getImage() != null ? ("있음 (길이: " + request.getImage().length() + ")") : "없음");
            log.info("ReferenceImage 타입: {}", request.getReferenceImage() != null ? request.getReferenceImage().getClass().getName() : "null");
            log.info("EndImage: {}", request.getEndImage() != null ? ("있음 (길이: " + request.getEndImage().length() + ")") : "없음");
            
            // 나노바나나 모델인지 확인
            boolean isNanoBanana = request.getModel() != null && 
                    (request.getModel().toLowerCase().contains("nano-banana"));
            log.info("나노바나나 모델 여부: {}", isNanoBanana);
            
            // referenceImage 처리
            Object referenceImageForKafka = null;
            if (request.getReferenceImage() != null) {
                if (isNanoBanana) {
                    // 나노바나나 모델: 배열 전체를 전달 (FastAPI에서 image_input 배열로 처리)
                    if (request.getReferenceImage() instanceof java.util.List) {
                        referenceImageForKafka = request.getReferenceImage();
                        @SuppressWarnings("unchecked")
                        java.util.List<String> refImageList = (java.util.List<String>) request.getReferenceImage();
                        log.info("나노바나나 모델: ReferenceImage 배열 전체 전달 ({}개 이미지)", refImageList.size());
                        for (int i = 0; i < refImageList.size(); i++) {
                            String img = refImageList.get(i);
                            log.info("  - 참조 이미지 {}: 길이 {}", i + 1, img != null ? img.length() : 0);
                        }
                    } else if (request.getReferenceImage() instanceof String) {
                        // 단일 값인 경우 배열로 변환
                        referenceImageForKafka = java.util.List.of((String) request.getReferenceImage());
                        log.info("나노바나나 모델: ReferenceImage 단일 값을 배열로 변환 (길이: {})", 
                                ((String) request.getReferenceImage()).length());
                    } else {
                        log.warn("나노바나나 모델: ReferenceImage가 예상하지 못한 타입입니다: {}", 
                                request.getReferenceImage().getClass().getName());
                    }
                } else {
                    // 일반 모델: 첫 번째 값만 사용
                    if (request.getReferenceImage() instanceof java.util.List) {
                        @SuppressWarnings("unchecked")
                        java.util.List<String> refImageList = (java.util.List<String>) request.getReferenceImage();
                        if (!refImageList.isEmpty()) {
                            referenceImageForKafka = refImageList.get(0);
                            log.info("일반 모델: ReferenceImage 배열에서 첫 번째 값 사용 (총 {}개, 길이: {})", 
                                    refImageList.size(), refImageList.get(0) != null ? refImageList.get(0).length() : 0);
                        }
                    } else if (request.getReferenceImage() instanceof String) {
                        referenceImageForKafka = request.getReferenceImage();
                        log.info("일반 모델: ReferenceImage 단일 값 사용 (길이: {})", 
                                ((String) request.getReferenceImage()).length());
                    }
                }
            } else {
                log.info("ReferenceImage 없음");
            }
            
            log.info("최종 전송할 Image: {}", request.getImage() != null ? ("있음 (길이: " + request.getImage().length() + ")") : "없음");
            log.info("최종 전송할 ReferenceImage: {}", referenceImageForKafka != null ? 
                    (referenceImageForKafka instanceof java.util.List ? 
                            "배열 (" + ((java.util.List<?>) referenceImageForKafka).size() + "개)" : 
                            "단일 값 (길이: " + ((String) referenceImageForKafka).length() + ")") : "없음");
            log.info("=== 생성 요청 데이터 상세 끝 ===");
            
            // RequestId를 먼저 생성 (Kafka 전송 전에 Job 저장하기 위함)
            final String requestId = java.util.UUID.randomUUID().toString();
            log.info("RequestId 생성: {}", requestId);
            
            // Job 저장 (queued) - Kafka 메시지 전송 **전에** 먼저 저장
            try {
                log.info("Job 저장 시도 - RequestId: {}", requestId);
                AIGenerationJob job = AIGenerationJob.builder()
                        .requestId(requestId)
                        .user(user)
                        .mode(request.getMode())
                        .prompt(request.getPrompt())
                        .modelId(request.getModel())
                        .status("queued")
                        .build();
                jobRepository.saveAndFlush(job); // flush를 통해 즉시 DB 반영
                log.info("Job 저장 완료 - RequestId: {}, Status: queued", requestId);
            } catch (Exception e) {
                log.error("Job 저장 실패 - RequestId: {}", requestId, e);
                throw new RuntimeException("Job 저장 실패: " + e.getMessage(), e);
            }
            
            // Kafka 메시지 전송 (Job 저장 **후에** 전송)
            try {
                log.info("Kafka 메시지 전송 시도...");
                log.info("전송할 데이터 - userId: {}, mode: {}, model: {}, image: {}, referenceImage 타입: {}", 
                        user.getId(), request.getMode(), request.getModel(), 
                        request.getImage() != null ? "있음" : "없음",
                        referenceImageForKafka != null ? referenceImageForKafka.getClass().getName() : "null");
                
                kafkaAIService.sendGenerationRequestWithId(
                        requestId,
                        String.valueOf(user.getId()),
                        request.getMode(),
                        request.getPrompt(),
                        request.getModel(),
                        request.getAspectRatio() != null ? request.getAspectRatio() : "16:9",
                        request.getImage(),
                        referenceImageForKafka,
                        request.getEndImage(),
                        request.getQuality(),
                        request.getResolution(),
                        request.getDuration()
                );
                log.info("Kafka 메시지 전송 완료 - RequestId: {}", requestId);
            } catch (Exception e) {
                log.error("=== Kafka 메시지 전송 실패 ===");
                log.error("에러 타입: {}", e.getClass().getName());
                log.error("에러 메시지: {}", e.getMessage());
                if (e.getCause() != null) {
                    log.error("원인: {}", e.getCause().getMessage());
                    log.error("원인 타입: {}", e.getCause().getClass().getName());
                }
                log.error("스택 트레이스:", e);
                log.error("=== Kafka 메시지 전송 실패 끝 ===");
                // Kafka 전송 실패 시 Job 상태를 failed로 업데이트
                try {
                    AIGenerationJob failedJob = jobRepository.findByRequestId(requestId).orElse(null);
                    if (failedJob != null) {
                        failedJob.setStatus("failed");
                        failedJob.setErrorMessage("Kafka 메시지 전송 실패: " + e.getMessage());
                        jobRepository.save(failedJob);
                    }
                } catch (Exception updateEx) {
                    log.error("Job 상태 업데이트 실패", updateEx);
                }
                throw new RuntimeException("Kafka 메시지 전송 실패: " + e.getMessage(), e);
            }

            GenerateStartResponse response = GenerateStartResponse.builder()
                    .requestId(requestId)
                    .status("queued")
                    .build();
            log.info("GenerateService.generate() 성공 - RequestId: {}", requestId);
            return response;
        })
        .onErrorMap(error -> {
            log.error("GenerateService.generate() 에러 발생", error);
            log.error("에러 상세 - Type: {}, Message: {}", error.getClass().getName(), error.getMessage());
            if (error.getCause() != null) {
                log.error("원인: {}", error.getCause().getMessage());
            }
            return error;
        });
    }
    
    /**
     * requestId로 Job 조회
     */
    public AIGenerationJob getJobByRequestId(String requestId) {
        return jobRepository.findByRequestId(requestId)
                .orElseThrow(() -> new RuntimeException("생성 요청을 찾을 수 없습니다: " + requestId));
    }
    
    /**
     * 모델별 크레딧 비용 조회
     */
    private int getModelCreditCost(String model) {
        // 모델별 크레딧 비용 매핑
        switch (model != null ? model.toLowerCase() : "") {
            // 이미지 모델
            case "nano-banana":
                return 1;
            case "google-imagen-3":
                return 1;  // 무료 모델과 동일
            case "stable-diffusion":
                return 1;
            case "seedean-v3":
                return 2;
            case "midjourney":
                return 3;
            case "dalle-3":
                return 2;

            // Vision 모델들 (이미지 분석용)
            case "llava":
                return 0;  // 무료
            case "moondream":
                return 0;  // 무료
            case "clip-vit":
                return 0;  // 무료
            case "blip":
                return 0;  // 무료

            // 비디오 모델
            case "veo3.1":
                return 5;
            case "hailuo-2.3":
            case "hailuo-2.3-fast":
            case "hailuo2.3": // 레거시 호환
                return 4;
            case "seedance-v1":
                return 3;

            // 기본값
            default:
                return 1;
        }
    }
}
