package com.bbanana.service;

import com.bbanana.dto.AIGenerationRequest;
import com.bbanana.dto.AIGenerationResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.stereotype.Service;

import java.util.UUID;
import java.util.concurrent.ExecutionException;

@Service
@Slf4j
public class KafkaAIService {

    private final KafkaTemplate<String, Object> kafkaTemplate;
    
    public KafkaAIService(@Qualifier("objectKafkaTemplate") KafkaTemplate<String, Object> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
    }

    @Value("${kafka.topic.ai-generation-requests:ai-generation-requests}")
    private String requestTopic;

    @Value("${kafka.topic.ai-generation-results:ai-generation-results}")
    private String resultTopic;
    
    @Value("${kafka.bootstrap-servers:localhost:9092}")
    private String bootstrapServers;

    /**
     * AI 생성 요청을 Kafka에 발행 (RequestId 자동 생성)
     * 
     * @param referenceImage String 또는 List<String> (Nano-Banana 모델용)
     * @param endImage String 끝 이미지 (비디오 생성용, Google Veo 3.1 Fast 등)
     * @param quality String 퀄리티 (Hailuo 모델용)
     * @param resolution String 해상도 (Hailuo 모델용)
     * @param duration Integer 영상 길이 (Hailuo 모델용)
     */
    public String sendGenerationRequest(String userId, String mode, String prompt, String model, String aspectRatio, String image, Object referenceImage, String endImage, String quality, String resolution, Integer duration) {
        String requestId = UUID.randomUUID().toString();
        return sendGenerationRequestWithId(requestId, userId, mode, prompt, model, aspectRatio, image, referenceImage, endImage, quality, resolution, duration);
    }
    
    /**
     * AI 생성 요청을 Kafka에 발행 (RequestId 지정)
     * 
     * @param requestId 미리 생성된 RequestId
     * @param referenceImage String 또는 List<String> (Nano-Banana 모델용)
     * @param endImage String 끝 이미지 (비디오 생성용, Google Veo 3.1 Fast 등)
     * @param quality String 퀄리티 (Hailuo 모델용)
     * @param resolution String 해상도 (Hailuo 모델용)
     * @param duration Integer 영상 길이 (Hailuo 모델용)
     */
    public String sendGenerationRequestWithId(String requestId, String userId, String mode, String prompt, String model, String aspectRatio, String image, Object referenceImage, String endImage, String quality, String resolution, Integer duration) {
        
        log.info("=== Kafka 메시지 생성 시작 ===");
        log.info("RequestId: {}", requestId);
        log.info("Kafka Bootstrap Servers: {}", bootstrapServers);
        log.info("Kafka Topic: {}", requestTopic);
        log.info("ReferenceImage 타입: {}", referenceImage != null ? referenceImage.getClass().getName() : "null");
        if (referenceImage instanceof java.util.List) {
            @SuppressWarnings("unchecked")
            java.util.List<String> refList = (java.util.List<String>) referenceImage;
            log.info("ReferenceImage 배열 크기: {}", refList.size());
        }
        
        try {
            AIGenerationRequest request = AIGenerationRequest.builder()
                    .requestId(requestId)
                    .userId(userId)
                    .mode(mode)
                    .prompt(prompt)
                    .model(model)
                    .aspectRatio(aspectRatio)
                    .image(image)
                    .referenceImage(referenceImage)
                    .endImage(endImage)
                    .quality(quality)
                    .resolution(resolution)
                    .duration(duration)
                    .timestamp(System.currentTimeMillis())
                    .build();
            
            log.info("AIGenerationRequest 객체 생성 완료");
            log.info("Request referenceImage 타입: {}", request.getReferenceImage() != null ? request.getReferenceImage().getClass().getName() : "null");
            
            log.info("Kafka 메시지 전송 시도 - Topic: {}", requestTopic);
            
            // Kafka 연결 상태 확인
            try {
                // 동기적으로 전송하고 결과를 기다림 (전송 실패 시 즉시 예외 발생)
                SendResult<String, Object> result = kafkaTemplate.send(requestTopic, requestId, request).get();
                log.info("AI generation request sent successfully. RequestId: {}, Topic: {}, Partition: {}, Offset: {}",
                        requestId, result.getRecordMetadata().topic(),
                        result.getRecordMetadata().partition(),
                        result.getRecordMetadata().offset());
            } catch (ExecutionException e) {
                Throwable cause = e.getCause();
                String errorMessage = "알 수 없는 오류";
                String errorType = "Unknown";
                
                if (cause != null) {
                    errorType = cause.getClass().getSimpleName();
                    errorMessage = cause.getMessage();
                    
                    // 더 상세한 에러 정보 로깅
                    log.error("=== Kafka 메시지 전송 실패 상세 ===");
                    log.error("RequestId: {}", requestId);
                    log.error("Topic: {}", requestTopic);
                    log.error("에러 타입: {}", errorType);
                    log.error("에러 메시지: {}", errorMessage);
                    log.error("에러 클래스: {}", cause.getClass().getName());
                    
                    // 특정 에러 타입별 상세 정보
                    if (cause instanceof org.apache.kafka.common.errors.TimeoutException) {
                        log.error("Kafka 타임아웃: Kafka 서버에 연결할 수 없습니다. Kafka 서버가 실행 중인지 확인하세요.");
                        errorMessage = "Kafka 서버 연결 타임아웃: Kafka 서버가 실행 중인지 확인하세요.";
                    } else if (cause instanceof org.apache.kafka.common.errors.LeaderNotAvailableException) {
                        log.error("Kafka 리더 없음: 토픽 '{}'의 리더를 찾을 수 없습니다. 토픽이 생성되었는지 확인하세요.", requestTopic);
                        errorMessage = String.format("Kafka 토픽 '%s'의 리더를 찾을 수 없습니다. 토픽이 생성되었는지 확인하세요.", requestTopic);
                    } else if (cause instanceof org.apache.kafka.common.errors.UnknownTopicOrPartitionException) {
                        log.error("Kafka 토픽 없음: 토픽 '{}'이(가) 존재하지 않습니다. 토픽을 생성하세요.", requestTopic);
                        errorMessage = String.format("Kafka 토픽 '%s'이(가) 존재하지 않습니다. 토픽을 생성하세요.", requestTopic);
                    } else if (cause instanceof org.apache.kafka.common.errors.SerializationException) {
                        log.error("Kafka 직렬화 오류: 메시지 직렬화 중 오류가 발생했습니다.");
                        errorMessage = "Kafka 메시지 직렬화 오류: referenceImage 타입을 확인하세요.";
                    }
                    
                    log.error("스택 트레이스:", cause);
                    log.error("=== Kafka 메시지 전송 실패 상세 끝 ===");
                } else {
                    log.error("Kafka 메시지 전송 실패 - 원인 없음", e);
                    errorMessage = e.getMessage();
                }
                
                throw new RuntimeException("AI 생성 요청 전송 실패: " + errorMessage, cause != null ? cause : e);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                log.error("Kafka 메시지 전송 중 인터럽트 발생 - RequestId: {}", requestId, e);
                throw new RuntimeException("AI 생성 요청 전송 중 인터럽트 발생: " + e.getMessage(), e);
            } catch (Exception e) {
                log.error("Kafka 메시지 전송 중 예상치 못한 예외 발생 - RequestId: {}", requestId, e);
                log.error("예외 타입: {}", e.getClass().getName());
                log.error("예외 메시지: {}", e.getMessage());
                throw new RuntimeException("AI 생성 요청 전송 실패: " + e.getMessage(), e);
            }

            return requestId;
        } catch (Exception e) {
            log.error("Error sending AI generation request. RequestId: {}", requestId, e);
            throw new RuntimeException("AI 생성 요청 전송 실패: " + e.getMessage(), e);
        }
    }

    /**
     * 결과 토픽에서 응답을 받기 위한 메서드 (실제로는 Consumer에서 처리)
     */
    public void handleGenerationResponse(AIGenerationResponse response) {
        log.info("Received AI generation response. RequestId: {}, Status: {}", 
                response.getRequestId(), response.getStatus());
        // 여기서는 로깅만 하고, 실제 처리는 Consumer에서 수행
    }
}

