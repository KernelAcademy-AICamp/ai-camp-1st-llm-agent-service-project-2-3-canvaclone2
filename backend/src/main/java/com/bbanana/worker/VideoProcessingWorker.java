package com.bbanana.worker;

import com.bbanana.entity.Asset;
import com.bbanana.event.VideoUploadCompletedEvent;
import com.bbanana.repository.AssetRepository;
import com.bbanana.service.storage.StorageProvider;
import com.bbanana.service.storage.StorageProviderFactory;
import com.bbanana.service.VideoProcessingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;

/**
 * 비디오 변환 서버 (Worker)
 * Kafka를 통해 업로드 완료 이벤트를 수신하여 비디오 변환 처리
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class VideoProcessingWorker {
    
    private final AssetRepository assetRepository;
    private final StorageProviderFactory storageProviderFactory;
    private final VideoProcessingService videoProcessingService;
    
    @org.springframework.beans.factory.annotation.Value("${video.processing.temp-dir:temp/}")
    private String tempDir;
    
    @org.springframework.beans.factory.annotation.Value("${aws.s3.bucket-name:nc-ott-bucket}")
    private String defaultBucketName;
    
    @org.springframework.beans.factory.annotation.Value("${aws.s3.input-bucket:nc-ott-bucket-input}")
    private String defaultInputBucket;
    
    @org.springframework.beans.factory.annotation.Value("${aws.s3.output-bucket:nc-ott-bucket-output}")
    private String defaultOutputBucket;
    
    /**
     * Kafka Consumer: 비디오 업로드 완료 이벤트 수신
     */
    @org.springframework.kafka.annotation.KafkaListener(
            topics = "${kafka.topic.video-upload-completed:video-upload-completed}",
            groupId = "${kafka.consumer.group-id:video-processing-group}"
    )
    public void handleVideoUploadCompleted(
            VideoUploadCompletedEvent event,
            Acknowledgment acknowledgment
    ) {
        try {
            Long assetId = event.getAssetId() != null ? event.getAssetId() : event.getVideoId(); // 호환성
            log.info("Received video upload completed event. Asset ID: {}", assetId);
            
            Asset asset = assetRepository.findById(assetId)
                    .orElseThrow(() -> new RuntimeException("비디오를 찾을 수 없습니다: " + assetId));
            
            if (!"video".equals(asset.getMode())) {
                throw new RuntimeException("해당 Asset은 비디오가 아닙니다: " + assetId);
            }
            
            // 비디오 변환 처리
            processVideo(asset, event);
            
            // Kafka ACK
            acknowledgment.acknowledge();
            
            log.info("Video processing completed. Asset ID: {}", assetId);
            
        } catch (Exception e) {
            Long assetId = event.getAssetId() != null ? event.getAssetId() : event.getVideoId(); // 호환성
            log.error("Failed to process video. Asset ID: {}", assetId, e);
            
            // 에러 발생 시 Asset 상태 업데이트
            try {
                Asset asset = assetRepository.findById(assetId).orElse(null);
                if (asset != null) {
                    asset.setStatus("failed");
                    assetRepository.save(asset);
                }
            } catch (Exception ex) {
                log.error("Failed to update asset status", ex);
            }
            
            // ACK는 하지 않음 (재시도 가능하도록)
        }
    }
    
    /**
     * 비디오 변환 처리
     */
    private void processVideo(Asset asset, VideoUploadCompletedEvent event) throws Exception {
        log.info("Starting video processing. Asset ID: {}, Storage: {}, CDN: {}", 
                asset.getId(), event.getStorageProvider(), event.getCdnProvider());
        
        // Storage Provider 선택
        StorageProvider storageProvider = storageProviderFactory.getProvider(event.getStorageProvider());
        
        // Input Bucket 결정: 이벤트의 inputBucket > 기본 input 버킷 > 기본 버킷
        String inputBucket = event.getInputBucket();
        if (inputBucket == null || inputBucket.isEmpty()) {
            inputBucket = defaultInputBucket;
        }
        if (inputBucket == null || inputBucket.isEmpty()) {
            inputBucket = defaultBucketName;
        }
        
        // Output Bucket 결정: 이벤트의 outputBucket > 기본 output 버킷 > inputBucket > 기본 버킷
        String outputBucket = event.getOutputBucket();
        if (outputBucket == null || outputBucket.isEmpty()) {
            outputBucket = defaultOutputBucket;
        }
        if (outputBucket == null || outputBucket.isEmpty()) {
            outputBucket = inputBucket; // inputBucket과 동일하게 사용
        }
        if (outputBucket == null || outputBucket.isEmpty()) {
            outputBucket = defaultBucketName;
        }
        
        log.info("버킷 결정 완료. Asset ID: {}, InputBucket: {}, OutputBucket: {}", 
                asset.getId(), inputBucket, outputBucket);
        
        // 임시 디렉토리 생성
        Path tempDirPath = Paths.get(tempDir);
        if (!Files.exists(tempDirPath)) {
            Files.createDirectories(tempDirPath);
        }
        
        // 원본 파일 다운로드 (Input Bucket에서)
        Path tempVideoPath = tempDirPath.resolve("video_" + asset.getId() + ".mp4");
        log.info("파일 다운로드 시작. Asset ID: {}, InputBucket: {}, S3Key: {}", 
                asset.getId(), inputBucket, event.getS3Key());
        try (InputStream inputStream = storageProvider.downloadFile(inputBucket, event.getS3Key())) {
            Files.copy(inputStream, tempVideoPath, StandardCopyOption.REPLACE_EXISTING);
        }
        
        log.info("Video downloaded from storage. Asset ID: {}", asset.getId());
        
        // 비디오 처리 (메타데이터 추출, 썸네일 생성, HLS 변환)
        videoProcessingService.processVideoWithStorage(
                asset, 
                tempVideoPath, 
                storageProvider, 
                outputBucket,
                event.getCdnProvider()
        );
        
        // 임시 파일 정리
        Files.deleteIfExists(tempVideoPath);
        
        log.info("Video processing completed. Asset ID: {}", asset.getId());
    }
}

