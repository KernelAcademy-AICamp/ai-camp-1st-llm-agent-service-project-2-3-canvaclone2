package com.bbanana.service;

import com.bbanana.dto.AIGenerationResponse;
import com.bbanana.entity.Asset;
import com.bbanana.entity.AIGenerationJob;
import com.bbanana.entity.User;
import com.bbanana.repository.AssetRepository;
import com.bbanana.repository.AIGenerationJobRepository;
import com.bbanana.repository.UserRepository;
import com.bbanana.service.S3Service;
import com.bbanana.service.VideoProcessingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;


@Service
@RequiredArgsConstructor
@Slf4j
public class KafkaAIConsumer {

    private final AssetRepository assetRepository;
    private final UserRepository userRepository;
    private final AIGenerationJobRepository jobRepository;
    private final S3Service s3Service;
    private final VideoProcessingService videoProcessingService;

    // 중복 Consumer 제거 - AIGenerationResultConsumer 사용
    // @KafkaListener(
    //         topics = "${kafka.topic.ai-generation-results:ai-generation-results}",
    //         groupId = "${kafka.consumer.group-id:video-processing-group}",
    //         containerFactory = "aiGenerationResultListenerFactory"
    // )
    // @Transactional
    @Deprecated
    public void consumeGenerationResult(
            @Payload AIGenerationResponse response,
            @Header(KafkaHeaders.RECEIVED_KEY) String key,
            Acknowledgment acknowledgment) {
        
        try {
            log.info("Processing AI generation result. RequestId: {}, Status: {}", 
                    response.getRequestId(), response.getStatus());

            User user = userRepository.findById(Long.parseLong(response.getUserId()))
                    .orElseThrow(() -> new RuntimeException("사용자를 찾을 수 없습니다: " + response.getUserId()));

            if ("completed".equals(response.getStatus())) {
                // 결과에서 Replicate URL 추출
                String replicateFileUrl = null;
                String replicateThumbnailUrl = null;
                
                if (response.getResult() != null) {
                    Object output = response.getResult().get("output");
                    if (output instanceof String) {
                        replicateFileUrl = (String) output;
                        replicateThumbnailUrl = (String) output;
                    } else if (output instanceof java.util.List && !((java.util.List<?>) output).isEmpty()) {
                        Object firstOutput = ((java.util.List<?>) output).get(0);
                        if (firstOutput instanceof String) {
                            replicateFileUrl = (String) firstOutput;
                            replicateThumbnailUrl = (String) firstOutput;
                        }
                    }
                }

                if (replicateFileUrl == null || replicateFileUrl.isEmpty()) {
                    replicateFileUrl = "https://via.placeholder.com/800x600";
                    replicateThumbnailUrl = "https://via.placeholder.com/400x300";
                }
                
                // Replicate URL을 S3에 저장
                String s3FileUrl = null;
                String s3ThumbnailUrl = null;
                
                AIGenerationJob job = jobRepository.findByRequestId(response.getRequestId()).orElse(null);
                if (job != null) {
                    try {
                        // resourceType 결정 (mode가 "video"면 "video", 아니면 "image")
                        String resourceType = "video".equals(response.getMode()) ? "video" : "image";
                        String category = "general"; // 기본 카테고리
                        
                        // Replicate URL인 경우에만 S3에 저장
                        if (replicateFileUrl.contains("replicate.delivery") || replicateFileUrl.contains("replicate.com")) {
                            log.info("Uploading Replicate file to S3. RequestId: {}, URL: {}", 
                                    response.getRequestId(), replicateFileUrl);
                            s3FileUrl = s3Service.uploadFileFromUrl(replicateFileUrl, user.getId(), resourceType, category);
                            s3ThumbnailUrl = s3FileUrl; // 썸네일도 동일하게 사용
                            log.info("File uploaded to S3. RequestId: {}, S3 URL: {}", 
                                    response.getRequestId(), s3FileUrl);
                        } else {
                            // 이미 S3 URL인 경우
                            if (replicateFileUrl.contains("amazonaws.com") || replicateFileUrl.contains("s3.")) {
                                s3FileUrl = replicateFileUrl;
                                s3ThumbnailUrl = replicateFileUrl;
                            }
                        }
                    } catch (Exception e) {
                        log.error("Failed to upload file to S3. RequestId: {}, Error: {}", 
                                response.getRequestId(), e.getMessage(), e);
                        // S3 업로드 실패 시 Replicate URL만 저장
                    }
                }
                
                // fileUrl과 thumbnailUrl은 레거시 호환성을 위해 S3 URL 우선, 없으면 Replicate URL
                String displayFileUrl = s3FileUrl != null ? s3FileUrl : replicateFileUrl;
                String displayThumbnailUrl = s3ThumbnailUrl != null ? s3ThumbnailUrl : replicateThumbnailUrl;
                
                // aspectRatio 추출 (Job에서 가져오거나 result에서 추출)
                String aspectRatio = null;
                if (job != null) {
                    // TODO: AIGenerationJob에 aspectRatio 필드 추가 필요
                    // 일단 result에서 추출 시도
                    if (response.getResult() != null && response.getResult().containsKey("aspect_ratio")) {
                        aspectRatio = response.getResult().get("aspect_ratio").toString();
                    }
                }
                
                // Asset 저장
                Asset asset = Asset.builder()
                        .user(user)
                        .mode(response.getMode())
                        .prompt(extractPrompt(response))
                        .modelId(extractModel(response))
                        .fileUrl(displayFileUrl) // 레거시 호환성
                        .s3FileUrl(s3FileUrl)
                        .s3ThumbnailUrl(displayThumbnailUrl) // s3_thumbnail_url만 사용
                        .aspectRatio(aspectRatio)
                        .category("general") // 카테고리 설정
                        .build();

                Asset savedAsset = assetRepository.save(asset);
                log.info("Asset saved successfully. RequestId: {}, AssetId: {}, S3FileUrl: {}, AspectRatio: {}", 
                        response.getRequestId(), savedAsset.getId(), s3FileUrl, aspectRatio);
                
                // 비디오 모드인 경우 HLS 변환 트리거
                if ("video".equals(response.getMode()) && s3FileUrl != null) {
                    try {
                        // VideoProcessingService를 통해 HLS 변환 트리거
                        log.info("비디오 HLS 변환 트리거. AssetId: {}, S3FileUrl: {}", savedAsset.getId(), s3FileUrl);
                        videoProcessingService.processAsset(savedAsset);
                    } catch (Exception e) {
                        log.error("비디오 HLS 변환 트리거 실패. AssetId: {}", savedAsset.getId(), e);
                        // HLS 변환 실패해도 Asset 저장은 성공으로 처리
                    }
                }

                // Job 업데이트
                if (job != null) {
                    job.setStatus("completed");
                    job.setAssetId(asset.getId());
                    job.setResultUrl(displayFileUrl); // S3 URL 우선
                    job.setErrorMessage(null);
                    jobRepository.save(job);
                }

            } else if ("failed".equals(response.getStatus())) {
                // 실패 시 크레딧 환불
                user.setCredits(user.getCredits() + 1);
                userRepository.save(user);
                log.warn("AI generation failed. Credits refunded. RequestId: {}, Error: {}", 
                        response.getRequestId(), response.getErrorMessage());

                // Job 업데이트
                jobRepository.findByRequestId(response.getRequestId()).ifPresent(job -> {
                    job.setStatus("failed");
                    job.setErrorMessage(response.getErrorMessage());
                    jobRepository.save(job);
                });
            } else if ("processing".equals(response.getStatus())) {
                // running 업데이트
                jobRepository.findByRequestId(response.getRequestId()).ifPresent(job -> {
                    job.setStatus("running");
                    jobRepository.save(job);
                });
            }

            // 수동 커밋
            acknowledgment.acknowledge();

        } catch (Exception e) {
            log.error("Error processing AI generation result. RequestId: {}", 
                    response.getRequestId(), e);
            // 에러 발생 시에도 커밋 (무한 재시도 방지)
            acknowledgment.acknowledge();
        }
    }

    private String extractPrompt(AIGenerationResponse response) {
        if (response.getResult() != null && response.getResult().containsKey("prompt")) {
            return response.getResult().get("prompt").toString();
        }
        return "";
    }

    private String extractModel(AIGenerationResponse response) {
        if (response.getResult() != null && response.getResult().containsKey("model")) {
            return response.getResult().get("model").toString();
        }
        return "";
    }
}

