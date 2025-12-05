package com.bbanana.service;

import com.bbanana.entity.User;
import com.bbanana.entity.Video;
import com.bbanana.entity.UploadSession;
import com.bbanana.repository.UserRepository;
import com.bbanana.repository.VideoRepository;
import com.bbanana.repository.UploadSessionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;

import java.io.IOException;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Slf4j
public class VideoService {
    
    private final VideoRepository videoRepository;
    private final UploadSessionRepository uploadSessionRepository;
    private final UserRepository userRepository;
    private final S3Service s3Service;
    
    public List<Video> getVideos(User user, String category, String keyword, String status) {
        if (keyword != null && !keyword.isEmpty()) {
            if (category != null && !category.isEmpty()) {
                return videoRepository.searchByUserAndCategoryAndKeyword(user, category, keyword);
            } else {
                return videoRepository.searchByUserAndKeyword(user, keyword);
            }
        } else if (category != null && !category.isEmpty()) {
            return videoRepository.findByUserAndCategoryOrderByCreatedAtDesc(user, category);
        } else if (status != null && !status.isEmpty()) {
            return videoRepository.findByUserAndStatusOrderByCreatedAtDesc(user, status);
        } else {
            return videoRepository.findByUserOrderByCreatedAtDesc(user);
        }
    }
    
    public ResponseEntity<?> getVideo(Long id, String email) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("사용자를 찾을 수 없습니다."));
        
        Video video = videoRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("비디오를 찾을 수 없습니다."));
        
        if (!video.getUser().getId().equals(user.getId())) {
            return ResponseEntity.status(403).body("권한이 없습니다.");
        }
        
        // 조회수 증가
        video.setViews(video.getViews() + 1);
        videoRepository.save(video);
        
        return ResponseEntity.ok(video);
    }
    
    public ResponseEntity<?> updateVideo(Long id, Map<String, Object> request, String email) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("사용자를 찾을 수 없습니다."));
        
        Video video = videoRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("비디오를 찾을 수 없습니다."));
        
        if (!video.getUser().getId().equals(user.getId())) {
            return ResponseEntity.status(403).body("권한이 없습니다.");
        }
        
        if (request.containsKey("title")) {
            video.setTitle((String) request.get("title"));
        }
        if (request.containsKey("description")) {
            video.setDescription((String) request.get("description"));
        }
        if (request.containsKey("category")) {
            video.setCategory((String) request.get("category"));
        }
        if (request.containsKey("tags")) {
            video.setTags((String) request.get("tags"));
        }
        if (request.containsKey("isPublic")) {
            video.setIsPublic((Boolean) request.get("isPublic"));
        }
        
        video = videoRepository.save(video);
        return ResponseEntity.ok(video);
    }
    
    public void deleteVideo(Long id, String email) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("사용자를 찾을 수 없습니다."));
        
        Video video = videoRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("비디오를 찾을 수 없습니다."));
        
        if (!video.getUser().getId().equals(user.getId())) {
            throw new RuntimeException("권한이 없습니다.");
        }
        
        // S3에서 파일 삭제
        if (video.getOriginalFileUrl() != null && 
            (video.getOriginalFileUrl().contains("amazonaws.com") || video.getOriginalFileUrl().contains("s3."))) {
            try {
                s3Service.deleteFile(video.getOriginalFileUrl());
                log.info("S3 video file deleted successfully. VideoId: {}, FileUrl: {}", id, video.getOriginalFileUrl());
            } catch (Exception e) {
                log.error("Failed to delete S3 video file, but continuing with video deletion. VideoId: {}, FileUrl: {}, Error: {}", 
                        id, video.getOriginalFileUrl(), e.getMessage(), e);
            }
        }
        
        // HLS 플레이리스트 삭제
        if (video.getHlsPlaylistUrl() != null && 
            (video.getHlsPlaylistUrl().contains("amazonaws.com") || video.getHlsPlaylistUrl().contains("s3."))) {
            try {
                s3Service.deleteFile(video.getHlsPlaylistUrl());
                log.info("S3 HLS playlist deleted successfully. VideoId: {}, PlaylistUrl: {}", id, video.getHlsPlaylistUrl());
            } catch (Exception e) {
                log.warn("Failed to delete S3 HLS playlist, but continuing with video deletion. VideoId: {}, Error: {}", 
                        id, e.getMessage());
            }
        }
        
        // 썸네일 삭제
        if (video.getThumbnailUrl() != null && 
            (video.getThumbnailUrl().contains("amazonaws.com") || video.getThumbnailUrl().contains("s3."))) {
            try {
                s3Service.deleteFile(video.getThumbnailUrl());
                log.info("S3 thumbnail deleted successfully. VideoId: {}, ThumbnailUrl: {}", id, video.getThumbnailUrl());
            } catch (Exception e) {
                log.warn("Failed to delete S3 thumbnail, but continuing with video deletion. VideoId: {}, Error: {}", 
                        id, e.getMessage());
            }
        }
        
        videoRepository.delete(video);
        log.info("Video deleted successfully. VideoId: {}", id);
    }
    
    public ResponseEntity<?> getUploadProgress(String uploadId, String email) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("사용자를 찾을 수 없습니다."));
        
        UploadSession session = uploadSessionRepository.findByUploadId(uploadId)
                .orElseThrow(() -> new RuntimeException("업로드 세션을 찾을 수 없습니다."));
        
        if (!session.getUser().getId().equals(user.getId())) {
            return ResponseEntity.status(403).body("권한이 없습니다.");
        }
        
        int progress = (int) ((double) session.getUploadedChunks() / session.getTotalChunks() * 100);
        
        Map<String, Object> response = new java.util.HashMap<>();
        response.put("uploadId", uploadId);
        response.put("progress", progress);
        response.put("uploadedChunks", session.getUploadedChunks());
        response.put("totalChunks", session.getTotalChunks());
        response.put("status", session.getStatus());
        
        return ResponseEntity.ok(response);
    }
    
    public ResponseEntity<?> streamVideo(Long id, String quality, String email) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("사용자를 찾을 수 없습니다."));
        
        Video video = videoRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("비디오를 찾을 수 없습니다."));
        
        if (!video.getUser().getId().equals(user.getId()) && !video.getIsPublic()) {
            return ResponseEntity.status(403).body("권한이 없습니다.");
        }
        
        String playlistUrl = video.getHlsPlaylistUrl();
        if (playlistUrl == null || playlistUrl.isEmpty()) {
            return ResponseEntity.status(404).body("HLS 스트림을 사용할 수 없습니다.");
        }
        
        // HLS 플레이리스트 파일을 S3에서 가져와서 반환
        try {
            byte[] playlistData = s3Service.downloadFile(playlistUrl);
            
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.parseMediaType("application/vnd.apple.mpegurl"));
            headers.set("Access-Control-Allow-Origin", "*");
            // HLS 플레이리스트 캐시 설정 (1시간)
            headers.set("Cache-Control", "public, max-age=3600");
            headers.set("Accept-Ranges", "bytes");
            
            return ResponseEntity.ok()
                    .headers(headers)
                    .body(playlistData);
        } catch (IOException e) {
            log.error("Failed to stream video: {}", e.getMessage(), e);
            return ResponseEntity.status(500).body("스트림을 로드할 수 없습니다.");
        }
    }
    
    public ResponseEntity<?> downloadVideo(Long id, String rangeHeader, String email) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("사용자를 찾을 수 없습니다."));
        
        Video video = videoRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("비디오를 찾을 수 없습니다."));
        
        if (!video.getUser().getId().equals(user.getId())) {
            return ResponseEntity.status(403).body("권한이 없습니다.");
        }
        
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.parseMediaType("video/mp4"));
            headers.set("Accept-Ranges", "bytes");
            headers.set("Cache-Control", "public, max-age=3600");
            
            // Range 요청 지원 (멀티파트 다운로드)
            if (rangeHeader != null && rangeHeader.startsWith("bytes=")) {
                String[] ranges = rangeHeader.substring(6).split("-");
                long start = Long.parseLong(ranges[0]);
                long end = ranges.length > 1 && !ranges[1].isEmpty() 
                        ? Long.parseLong(ranges[1]) 
                        : video.getFileSize() - 1;
                
                // Range 파라미터를 S3Service에 전달
                String range = String.format("bytes=%d-%d", start, end);
                ResponseInputStream<GetObjectResponse> inputStream = 
                        (ResponseInputStream<GetObjectResponse>) s3Service.downloadFileStream(video.getOriginalFileUrl(), range);
                
                GetObjectResponse s3Response = inputStream.response();
                
                headers.set("Content-Range", String.format("bytes %d-%d/%d", start, end, video.getFileSize()));
                headers.setContentLength(end - start + 1);
                
                return ResponseEntity.status(HttpStatus.PARTIAL_CONTENT)
                        .headers(headers)
                        .body(inputStream);
            }
            
            // 전체 파일 다운로드
            ResponseInputStream<GetObjectResponse> inputStream = 
                    (ResponseInputStream<GetObjectResponse>) s3Service.downloadFileStream(video.getOriginalFileUrl());
            GetObjectResponse s3Response = inputStream.response();
            
            headers.setContentLength(video.getFileSize());
            
            return ResponseEntity.ok()
                    .headers(headers)
                    .body(inputStream);
        } catch (IOException e) {
            log.error("Failed to download video: {}", e.getMessage(), e);
            return ResponseEntity.status(500).body("다운로드할 수 없습니다.");
        }
    }
}

