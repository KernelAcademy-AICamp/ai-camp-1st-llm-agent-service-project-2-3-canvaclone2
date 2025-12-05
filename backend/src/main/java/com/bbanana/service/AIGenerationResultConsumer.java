package com.bbanana.service;

import com.bbanana.dto.AIGenerationResponse;
import com.bbanana.entity.AIGenerationJob;
import com.bbanana.entity.Asset;
import com.bbanana.entity.User;
import com.bbanana.repository.AIGenerationJobRepository;
import com.bbanana.repository.AssetRepository;
import com.bbanana.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * AI 생성 결과를 Kafka에서 수신하여 처리하는 Consumer
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AIGenerationResultConsumer {

    private final AIGenerationJobRepository jobRepository;
    private final AssetRepository assetRepository;
    private final UserRepository userRepository;
    private final S3Service s3Service;
    private final VideoProcessingService videoProcessingService;

    /**
     * AI 생성 결과를 Kafka로부터 수신
     */
    @KafkaListener(topics = "${kafka.topic.ai-generation-results:ai-generation-results}", groupId = "${kafka.consumer.group-id:video-processing-group}", containerFactory = "aiGenerationResultListenerFactory")
    @Transactional
    public void consumeAIGenerationResult(
            @Payload String message,
            Acknowledgment acknowledgment,
            @Header(KafkaHeaders.RECEIVED_TOPIC) String topic,
            @Header(KafkaHeaders.RECEIVED_PARTITION) int partition,
            @Header(KafkaHeaders.OFFSET) long offset,
            @Header(KafkaHeaders.RECEIVED_KEY) String key) {
        log.info("=== Kafka Consumer 메시지 수신 ===");
        log.info("Topic: {}, Partition: {}, Offset: {}, Key: {}", topic, partition, offset, key);
        log.info("Raw Message: {}", message);

        // response 변수를 try 블록 밖에서 선언하고 final 처리를 위해 내부에서 새로운 final 변수 사용
        AIGenerationResponse tempResponse = null;

        try {
            // JSON 파싱
            com.fasterxml.jackson.databind.ObjectMapper objectMapper = new com.fasterxml.jackson.databind.ObjectMapper();
            objectMapper.configure(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES,
                    false);
            tempResponse = objectMapper.readValue(message, AIGenerationResponse.class);

            // 람다식에서 사용하기 위한 final 변수
            final AIGenerationResponse response = tempResponse;

            log.info("Received AI generation result. RequestId: {}, Status: {}, UserId: {}, Mode: {}",
                    response.getRequestId(), response.getStatus(), response.getUserId(), response.getMode());

            // DB에서 Job 조회
            AIGenerationJob job = jobRepository.findByRequestId(response.getRequestId())
                    .orElseThrow(() -> new RuntimeException("Job not found: " + response.getRequestId()));

            // 중복 처리 방지: 이미 완료된 Job은 건너뛰기
            if ("completed".equals(job.getStatus()) || "failed".equals(job.getStatus())) {
                log.warn(
                        "Job already processed. RequestId: {}, CurrentStatus: {}, ReceivedStatus: {}. Skipping duplicate processing.",
                        response.getRequestId(), job.getStatus(), response.getStatus());
                // 이미 처리된 경우에도 ACK (무한 재시도 방지)
                if (acknowledgment != null) {
                    acknowledgment.acknowledge();
                }
                return;
            }

            // Job 상태 업데이트
            job.setStatus(response.getStatus());

            if ("completed".equals(response.getStatus()) && response.getResult() != null) {
                // 성공한 경우 결과 URL 저장
                Object output = response.getResult().get("output");
                if (output != null) {
                    String resultUrl = null;

                    // output이 배열인 경우 첫 번째 요소 사용
                    if (output instanceof java.util.List) {
                        java.util.List<?> outputList = (java.util.List<?>) output;
                        if (!outputList.isEmpty()) {
                            resultUrl = outputList.get(0).toString();
                        }
                    } else {
                        resultUrl = output.toString();
                    }

                    if (resultUrl != null) {
                        log.info("Job completed successfully. RequestId: {}, ResultUrl: {}",
                                response.getRequestId(), resultUrl);

                        // Asset 생성 및 저장
                        User user = job.getUser();
                        if (user == null) {
                            log.error("Job has no user associated. RequestId: {}, JobId: {}",
                                    response.getRequestId(), job.getId());
                            throw new RuntimeException("Job has no user associated: " + response.getRequestId());
                        }

                        // Replicate URL 저장 (원본 URL)
                        String replicateFileUrl = resultUrl;
                        String replicateThumbnailUrl = resultUrl;

                        // Replicate URL을 S3에 저장
                        String s3FileUrl = null;
                        String s3ThumbnailUrl = null;
                        String tempS3FileUrl = null; // 동영상의 경우 임시 경로
                        try {
                            String resourceType = "video".equals(job.getMode()) ? "video" : "image";
                            String category = "general";

                            if (resultUrl.contains("replicate.delivery") || resultUrl.contains("replicate.com")) {
                                log.info("Uploading Replicate file to S3. RequestId: {}, URL: {}",
                                        response.getRequestId(), resultUrl);
                                tempS3FileUrl = s3Service.uploadFileFromUrl(resultUrl, user.getId(), resourceType,
                                        category);
                                s3ThumbnailUrl = tempS3FileUrl;
                                log.info("File uploaded to S3 (temporary path). RequestId: {}, S3 URL: {}",
                                        response.getRequestId(), tempS3FileUrl);
                            } else {
                                log.info("File URL is not from Replicate, skipping S3 upload. URL: {}", resultUrl);
                                if (resultUrl.contains("amazonaws.com") || resultUrl.contains("s3.")) {
                                    tempS3FileUrl = resultUrl;
                                    s3ThumbnailUrl = resultUrl;
                                }
                            }
                        } catch (Exception e) {
                            log.error("Failed to upload file to S3. RequestId: {}, Error: {}",
                                    response.getRequestId(), e.getMessage(), e);
                        }

                        String displayFileUrl = tempS3FileUrl != null ? tempS3FileUrl : replicateFileUrl;
                        String displayThumbnailUrl = s3ThumbnailUrl != null ? s3ThumbnailUrl : replicateThumbnailUrl;

                        String aspectRatio = null;
                        if (response.getResult() != null && response.getResult().containsKey("aspect_ratio")) {
                            aspectRatio = response.getResult().get("aspect_ratio").toString();
                        }

                        // Asset 생성 (임시 s3FileUrl로 저장, 동영상의 경우 나중에 올바른 경로로 이동)
                        // 비디오의 경우 HLS 변환 완료 전까지 status = "processing"
                        // 이미지의 경우 바로 사용 가능하므로 status = "ready"
                        String initialStatus = "video".equals(job.getMode()) ? "processing" : "ready";
                        log.info("Creating Asset with initial status: {}. RequestId: {}, Mode: {}", 
                                initialStatus, response.getRequestId(), job.getMode());
                        
                        Asset asset = Asset.builder()
                                .user(user)
                                .mode(job.getMode())
                                .prompt(job.getPrompt())
                                .modelId(job.getModelId())
                                .fileUrl(displayFileUrl)
                                .s3FileUrl(tempS3FileUrl)
                                .s3ThumbnailUrl(displayThumbnailUrl) // s3_thumbnail_url만 사용
                                .aspectRatio(aspectRatio)
                                .category("general") // 카테고리 설정
                                .status(initialStatus) // 비디오는 processing, 이미지는 ready
                                .build();

                        Asset savedAsset = assetRepository.save(asset);
                        job.setAssetId(savedAsset.getId());

                        // 동영상의 경우 올바른 경로로 이동: users/{userId}/videos/{category}/{assetId}/mp4
                        if ("video".equals(job.getMode()) && tempS3FileUrl != null) {
                            try {
                                String category = savedAsset.getCategory() != null
                                        && !savedAsset.getCategory().isEmpty()
                                                ? savedAsset.getCategory()
                                                : "general";
                                log.info(
                                        "Moving video file to correct path. AssetId: {}, Category: {}, TempS3FileUrl: {}",
                                        savedAsset.getId(), category, tempS3FileUrl);

                                // Replicate URL에서 파일명 추출
                                String originalFileName = "video.mp4";
                                if (replicateFileUrl != null && !replicateFileUrl.isEmpty()) {
                                    try {
                                        java.net.URL url = new java.net.URL(replicateFileUrl);
                                        String path = url.getPath();
                                        originalFileName = path.substring(path.lastIndexOf('/') + 1);
                                    } catch (Exception e) {
                                        log.warn("Failed to extract filename from Replicate URL: {}", replicateFileUrl);
                                    }
                                }

                                s3FileUrl = s3Service.moveFileToVideoPath(user.getId(), category, savedAsset.getId(),
                                        tempS3FileUrl, originalFileName);
                                savedAsset.setS3FileUrl(s3FileUrl);
                                savedAsset.setFileUrl(s3FileUrl);

                                // 썸네일 URL도 업데이트 (비디오 파일 자체를 가리키고 있었으므로)
                                if (savedAsset.getS3ThumbnailUrl() != null
                                        && savedAsset.getS3ThumbnailUrl().equals(tempS3FileUrl)) {
                                    savedAsset.setS3ThumbnailUrl(s3FileUrl);
                                }

                                savedAsset = assetRepository.save(savedAsset);
                                log.info("Video file moved to correct path. AssetId: {}, FinalS3FileUrl: {}",
                                        savedAsset.getId(), s3FileUrl);
                            } catch (Exception e) {
                                log.error("Failed to move video file to correct path. AssetId: {}, Error: {}",
                                        savedAsset.getId(), e.getMessage(), e);
                                // 이동 실패 시 임시 경로 유지
                                s3FileUrl = tempS3FileUrl;
                            }
                        } else {
                            s3FileUrl = tempS3FileUrl;
                        }

                        job.setResultUrl(s3FileUrl != null ? s3FileUrl : replicateFileUrl);
                        log.info(
                                "Asset saved successfully. RequestId: {}, AssetId: {}, S3FileUrl: {}, AspectRatio: {}",
                                response.getRequestId(), savedAsset.getId(), s3FileUrl, aspectRatio);

                        if ("video".equals(job.getMode()) && s3FileUrl != null) {
                            try {
                                // 중복 처리 방지: Asset을 다시 조회하여 최신 상태 확인
                                Asset latestAsset = assetRepository.findById(savedAsset.getId())
                                        .orElse(savedAsset);

                                // 이미 HLS 변환이 완료되었거나 처리 중인 경우 건너뛰기
                                if (latestAsset.getHlsPlaylistUrl() != null
                                        && !latestAsset.getHlsPlaylistUrl().isEmpty()) {
                                    log.info("비디오 HLS 변환 이미 완료됨. AssetId: {}, HlsPlaylistUrl: {}. 중복 처리 건너뜀.",
                                            latestAsset.getId(), latestAsset.getHlsPlaylistUrl());
                                } else if ("hls".equals(latestAsset.getVideoEncodingType())) {
                                    log.info("비디오 HLS 인코딩 이미 완료됨. AssetId: {}, VideoEncodingType: {}. 중복 처리 건너뜀.",
                                            latestAsset.getId(), latestAsset.getVideoEncodingType());
                                } else {
                                    final Long assetIdForHls = latestAsset.getId();
                                    log.info("비디오 HLS 변환 예약 (Transaction Commit 후 실행). AssetId: {}, S3FileUrl: {}", assetIdForHls,
                                            s3FileUrl);
                                            
                                    TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                                        @Override
                                        public void afterCommit() {
                                            try {
                                                log.info("Transaction committed. Triggering HLS conversion for AssetId: {}", assetIdForHls);
                                                // 최신 상태의 Asset을 다시 조회해서 넘겨주는 것이 안전함 (비록 processAsset 내부에서도 조회하지만)
                                                // 여기서는 간단히 latestAsset을 넘기거나, 새로 조회해서 넘김
                                                // processAsset 내부에서 다시 조회하므로 latestAsset 객체 자체를 넘겨도 무방 (ID만 사용됨)
                                                videoProcessingService.processAsset(latestAsset);
                                            } catch (Exception e) {
                                                log.error("비디오 HLS 변환 트리거 실패 (After Commit). AssetId: {}", assetIdForHls, e);
                                            }
                                        }
                                    });
                                }
                            } catch (Exception e) {
                                log.error("비디오 HLS 변환 트리거 실패. AssetId: {}", savedAsset.getId(), e);
                            }
                        }
                    }
                }
            } else if ("failed".equals(response.getStatus())) {
                job.setErrorMessage(response.getErrorMessage());
                log.error("Job failed. RequestId: {}, Error: {}",
                        response.getRequestId(), response.getErrorMessage());
            }

            // DB에 즉시 반영
            jobRepository.saveAndFlush(job);

            // 수동 커밋
            if (acknowledgment != null) {
                acknowledgment.acknowledge();
            }

        } catch (Exception e) {
            // 에러 로깅 시 tempResponse 사용 (null 체크 포함)
            String requestId = (tempResponse != null) ? tempResponse.getRequestId() : "unknown";
            log.error("Failed to process AI generation result. RequestId: {}", requestId, e);

            // 에러 발생 시에도 커밋 (무한 재시도 방지)
            if (acknowledgment != null) {
                acknowledgment.acknowledge();
            }
        }
    }
}