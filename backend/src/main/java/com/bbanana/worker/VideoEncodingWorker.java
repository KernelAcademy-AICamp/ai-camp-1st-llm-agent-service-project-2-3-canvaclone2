package com.bbanana.worker;

import com.bbanana.event.VideoEncodingRequestEvent;
import com.bbanana.service.S3Service;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.UUID;

/**
 * 동영상 인코딩 Worker
 * Kafka를 통해 인코딩 요청 이벤트를 수신하여 동영상 인코딩 처리
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class VideoEncodingWorker {
    
    private final S3Service s3Service;
    
    @Value("${video.processing.temp-dir:temp/}")
    private String tempDir;
    
    @Value("${video.processing.ffmpeg-path:ffmpeg}")
    private String ffmpegPath;
    
    /**
     * Kafka Consumer: 동영상 인코딩 요청 이벤트 수신
     */
    @KafkaListener(
            topics = "${kafka.topic.video-encoding-request:video-encoding-request}",
            groupId = "${kafka.consumer.group-id:video-processing-group}"
    )
    public void handleVideoEncodingRequest(
            VideoEncodingRequestEvent event,
            Acknowledgment acknowledgment
    ) {
        try {
            log.info("Received video encoding request. S3 URL: {}, User ID: {}", 
                    event.getS3Url(), event.getUserId());
            
            // 동영상 인코딩 처리
            processEncoding(event);
            
            // Kafka ACK
            acknowledgment.acknowledge();
            
            log.info("Video encoding completed. S3 URL: {}", event.getS3Url());
            
        } catch (Exception e) {
            log.error("Failed to process video encoding. S3 URL: {}", event.getS3Url(), e);
            // ACK는 하지 않음 (재시도 가능하도록)
        }
    }
    
    /**
     * 동영상 인코딩 처리
     */
    private void processEncoding(VideoEncodingRequestEvent event) throws Exception {
        log.info("Starting video encoding. S3 URL: {}, Storage: {}", 
                event.getS3Url(), event.getStorageProvider());
        
        // 임시 디렉토리 생성
        Path tempDirPath = Paths.get(tempDir);
        if (!Files.exists(tempDirPath)) {
            Files.createDirectories(tempDirPath);
        }
        
        // 원본 파일 다운로드 (S3에서)
        String tempFileName = "encoding_" + UUID.randomUUID().toString() + ".mp4";
        Path tempVideoPath = tempDirPath.resolve(tempFileName);
        
        try {
            // S3에서 파일 다운로드
            byte[] videoData = s3Service.downloadFile(event.getS3Url());
            Files.write(tempVideoPath, videoData);
            
            log.info("Video downloaded from S3. S3 URL: {}", event.getS3Url());
            
            // FFmpeg로 인코딩 (예: H.264 코덱으로 재인코딩)
            Path encodedVideoPath = tempDirPath.resolve("encoded_" + tempFileName);
            encodeVideo(tempVideoPath, encodedVideoPath);
            
            log.info("Video encoded. Original: {}, Encoded: {}", tempVideoPath, encodedVideoPath);
            
            // 인코딩된 파일을 S3에 업로드
            String outputS3Key = String.format("users/%d/video/encoded/%s", 
                    event.getUserId(), event.getFileName());
            String outputS3Url = s3Service.uploadFileToS3(encodedVideoPath, outputS3Key, "video/mp4");
            
            log.info("Encoded video uploaded to S3. S3 URL: {}", outputS3Url);
            
            // 임시 파일 정리
            Files.deleteIfExists(tempVideoPath);
            Files.deleteIfExists(encodedVideoPath);
            
        } catch (Exception e) {
            // 에러 발생 시 임시 파일 정리
            Files.deleteIfExists(tempVideoPath);
            throw e;
        }
    }
    
    /**
     * FFmpeg를 사용하여 동영상 인코딩
     */
    private void encodeVideo(Path inputPath, Path outputPath) throws IOException, InterruptedException {
        // FFmpeg 명령어: H.264 코덱으로 재인코딩
        ProcessBuilder pb = new ProcessBuilder(
                ffmpegPath,
                "-i", inputPath.toString(),
                "-c:v", "libx264",
                "-preset", "medium",
                "-crf", "23",
                "-c:a", "aac",
                "-b:a", "128k",
                "-y", // 덮어쓰기
                outputPath.toString()
        );
        
        Process process = pb.start();
        int exitCode = process.waitFor();
        
        if (exitCode != 0) {
            // 에러 메시지 읽기
            try (java.io.InputStream errorStream = process.getErrorStream()) {
                String errorMessage = new String(errorStream.readAllBytes());
                throw new IOException("FFmpeg encoding failed with exit code " + exitCode + ": " + errorMessage);
            }
        }
        
        if (!Files.exists(outputPath)) {
            throw new IOException("Encoded video file was not created: " + outputPath);
        }
    }
}

