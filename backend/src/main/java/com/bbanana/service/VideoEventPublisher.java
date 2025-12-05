package com.bbanana.service;

import com.bbanana.event.VideoUploadCompletedEvent;
import com.bbanana.event.VideoEncodingRequestEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.stereotype.Service;

import java.util.concurrent.CompletableFuture;

/**
 * 비디오 이벤트 발행 서비스
 * Kafka를 통해 변환 서버로 이벤트 전송
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class VideoEventPublisher {
    
    private final KafkaTemplate<String, VideoUploadCompletedEvent> kafkaTemplate;
    private final KafkaTemplate<String, VideoEncodingRequestEvent> encodingKafkaTemplate;
    
    @Value("${kafka.topic.video-upload-completed:video-upload-completed}")
    private String topicName;
    
    @Value("${kafka.topic.video-encoding-request:video-encoding-request}")
    private String encodingTopicName;
    
    /**
     * 비디오 업로드 완료 이벤트 발행
     */
    public void publishVideoUploadCompleted(VideoUploadCompletedEvent event) {
        try {
            Long videoId = event.getVideoId();
            String videoIdStr = videoId != null ? String.valueOf(videoId) : "unknown";
            
            CompletableFuture<SendResult<String, VideoUploadCompletedEvent>> future = 
                    kafkaTemplate.send(topicName, videoIdStr, event);
            
            future.whenComplete((result, exception) -> {
                if (exception == null && result != null) {
                    log.info("Video upload completed event published successfully. Video ID: {}, Offset: {}", 
                            videoId, result.getRecordMetadata().offset());
                } else {
                    log.error("Failed to publish video upload completed event. Video ID: {}", 
                            videoId, exception);
                }
            });
        } catch (Exception e) {
            log.error("Error publishing video upload completed event. Video ID: {}", 
                    event.getVideoId(), e);
            throw new RuntimeException("Failed to publish event", e);
        }
    }
    
    /**
     * 동영상 인코딩 요청 이벤트 발행
     */
    public void publishEncodingRequest(VideoEncodingRequestEvent event) {
        try {
            String s3Key = event.getS3Key();
            String key = s3Key != null ? s3Key : "unknown";
            
            CompletableFuture<SendResult<String, VideoEncodingRequestEvent>> future = 
                    encodingKafkaTemplate.send(encodingTopicName, key, event);
            
            future.whenComplete((result, exception) -> {
                if (exception == null && result != null) {
                    log.info("Video encoding request event published successfully. S3 Key: {}, Offset: {}", 
                            s3Key, result.getRecordMetadata().offset());
                } else {
                    log.error("Failed to publish video encoding request event. S3 Key: {}", 
                            s3Key, exception);
                }
            });
        } catch (Exception e) {
            log.error("Error publishing video encoding request event. S3 Key: {}", 
                    event.getS3Key(), e);
            throw new RuntimeException("Failed to publish encoding event", e);
        }
    }
}

