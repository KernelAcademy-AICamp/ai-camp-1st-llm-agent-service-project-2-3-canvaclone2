// AI 생성 요청 처리 컨트롤러
// docs/ARCHITECTURE.md의 데이터 흐름 "1. 클라이언트 요청" 구현
// Frontend의 /api/generate 요청을 받아 Kafka로 비동기 처리하는 REST API 컨트롤러

package com.bbanana.controller;

import com.bbanana.dto.GenerateRequest;
import com.bbanana.dto.GenerateStartResponse;
import com.bbanana.entity.AIGenerationJob;
import com.bbanana.service.GenerateService;
import com.bbanana.service.S3Service;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestTemplate;
import reactor.core.publisher.Mono;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashMap;
import java.util.Map;

/**
 * AI 생성 요청을 처리하는 REST 컨트롤러
 *
 * docs/ARCHITECTURE.md의 데이터 흐름에서 핵심 역할을 담당:
 * 1. 클라이언트의 생성 요청을 받아서 Kafka로 전달
 * 2. 생성 작업 상태를 조회할 수 있는 API 제공
 * 3. CORS 문제를 해결하기 위한 이미지 프록시 기능 제공
 *
 * @RestController: @Controller + @ResponseBody 조합, JSON 응답 자동 처리
 * @RequestMapping("/generate"): /api/generate 경로로 매핑
 * @RequiredArgsConstructor: final 필드 자동 생성자 주입 (Lombok)
 * @Slf4j: 로깅 기능 자동 추가 (Lombok)
 */
@RestController
@RequestMapping("/generate")
@RequiredArgsConstructor
@Slf4j
public class GenerateController {

    // AI 생성 비즈니스 로직을 처리하는 서비스
    private final GenerateService generateService;
    
    // S3 파일 다운로드를 위한 서비스
    private final S3Service s3Service;

    // 외부 이미지 URL을 프록시하기 위한 HTTP 클라이언트
    private final RestTemplate restTemplate = new RestTemplate();
    
    /**
     * AI 생성 요청을 받아서 비동기 처리하는 메인 엔드포인트
     *
     * docs/ARCHITECTURE.md의 데이터 흐름 "1. 클라이언트 요청" 구현:
     * - Frontend → POST /api/generate 요청 수신
     * - GenerateService를 통해 크레딧 차감 및 Kafka 발행
     * - RequestId를 반환하여 추적 가능하도록 함
     *
     * @param request 클라이언트로부터의 생성 요청 (프롬프트, 모델 등)
     * @param authentication Spring Security 인증 객체 (로그인한 사용자 정보)
     * @return Mono<ResponseEntity<GenerateStartResponse>>: Reactor 비동기 응답
     *         - 성공: requestId와 초기 상태 정보
     *         - 실패: 500 에러
     */
    @PostMapping
    public Mono<ResponseEntity<?>> generate(
            @RequestBody GenerateRequest request,
            Authentication authentication
    ) {
        // 사용자 인증 정보 추출 (선택적 - 로그인하지 않은 사용자도 생성 가능)
        final String email;
        // authentication 객체는 Spring Security가 HTTP 요청을 인증할 때 생성해서 넣어주는 객체.
        // 사용자가 로그인을 하면 JWT 토큰이 발급되고, 이후 요청에서는 JwtAuthenticationFilter(우리 프로젝트의 security 패키지에 있음)가
        // 토큰을 검증해서 SecurityContext에 인증 정보를 저장하고, 그 정보가 Controller의 파라미터로 주입돼.
        // 즉, authentication에 email 같은 사용자의 정보가 들어있는 거고, 로그인하지 않은 경우엔 null이거나 isAuthenticated가 false.
        if (authentication != null && authentication.isAuthenticated()) {
            email = authentication.getName();  // Spring Security에서 사용자 이메일 추출
            log.info("Generate request from authenticated user: {}", email);
        } else {
            email = null;
            log.info("Generate request from anonymous user: {}", "로그인하지 않았음");
        }

        // 요청 정보 상세 로깅
        final String promptPreview = request.getPrompt() != null ? 
                request.getPrompt().substring(0, Math.min(50, request.getPrompt().length())) : "null";
        log.info("=== Generate Request 받음 ===");
        log.info("Mode: {}", request.getMode());
        log.info("Model: {}", request.getModel());
        log.info("Prompt: {}", promptPreview);
        log.info("AspectRatio: {}", request.getAspectRatio());
        log.info("Image: {}", request.getImage() != null ? ("있음 (길이: " + request.getImage().length() + ")") : "없음");
        log.info("ReferenceImage: {}", request.getReferenceImage() != null ? 
                ("있음 (타입: " + request.getReferenceImage().getClass().getName() + ")") : "없음");
        log.info("EndImage: {}", request.getEndImage() != null ? ("있음 (길이: " + request.getEndImage().length() + ")") : "없음");
        if (request.getReferenceImage() instanceof java.util.List) {
            @SuppressWarnings("unchecked")
            java.util.List<String> refList = (java.util.List<String>) request.getReferenceImage();
            log.info("ReferenceImage 배열 크기: {}", refList.size());
        }
        log.info("=== Generate Request 로깅 끝 ===");

        // GenerateService에 생성 요청 위임 (비동기 처리)
        // docs/ARCHITECTURE.md의 데이터 흐름 "2. Spring Boot 처리"
        return generateService.generate(request, email)
                .<ResponseEntity<?>>map(resp -> {
                    log.info("Generation request successful. RequestId: {}", resp.getRequestId());
                    return ResponseEntity.ok(resp);  // 성공 응답 래핑
                })
                .onErrorResume(error -> {
                    // 에러 발생 시 상세 로깅
                    log.error("=== GENERATION ERROR START ===");
                    log.error("Error type: {}", error.getClass().getName());
                    log.error("Error message: {}", error.getMessage());
                    log.error("Request details - Email: {}, Mode: {}, Model: {}, Prompt: {}", 
                            email, request.getMode(), request.getModel(), promptPreview);
                    if (error.getCause() != null) {
                        log.error("Caused by: {}", error.getCause().getMessage());
                        log.error("Caused by type: {}", error.getCause().getClass().getName());
                    }
                    log.error("Stack trace:", error);
                    log.error("=== GENERATION ERROR END ===");
                    
                    // 에러 메시지를 포함한 응답 반환
                    Map<String, Object> errorResponse = new HashMap<>();
                    errorResponse.put("error", true);
                    errorResponse.put("message", error.getMessage() != null ? error.getMessage() : "생성 요청 처리 중 오류가 발생했습니다.");
                    if (error.getCause() != null) {
                        errorResponse.put("cause", error.getCause().getMessage());
                    }
                    errorResponse.put("errorType", error.getClass().getSimpleName());
                    
                    // 크레딧 부족 에러는 400 Bad Request로 반환
                    HttpStatus status = HttpStatus.INTERNAL_SERVER_ERROR;
                    if (error.getMessage() != null && error.getMessage().contains("크레딧이 부족합니다")) {
                        status = HttpStatus.BAD_REQUEST;
                    }
                    
                    return Mono.just(ResponseEntity.status(status)
                            .contentType(MediaType.APPLICATION_JSON)
                            .body((Object) errorResponse));
                });
    }
    
    /**
     * AI 생성 작업의 현재 상태를 조회하는 엔드포인트
     *
     * docs/ARCHITECTURE.md의 데이터 흐름에서 상태 모니터링 기능:
     * - Frontend가 생성 요청 후 주기적으로 상태 확인
     * - Kafka Consumer가 결과를 DB에 저장한 후 조회 가능
     *
     * @param requestId 조회할 생성 작업의 고유 ID
     * @param authentication Spring Security 인증 객체
     * @return ResponseEntity: 작업 상태 정보
     *         - requestId, status, mode, prompt: 기본 정보
     *         - resultUrl: 완료 시 생성된 콘텐츠 URL
     *         - errorMessage: 실패 시 에러 메시지
     */
    @GetMapping("/status/{requestId}")
    public ResponseEntity<?> getGenerationStatus(
            @PathVariable String requestId,
            Authentication authentication
    ) {
        // 인증 정보 로깅 (선택적)
        if (authentication != null && authentication.isAuthenticated()) {
            log.info("Status check request from authenticated user: {}", authentication.getName());
        } else {
            log.info("Status check request from anonymous user");
        }

        try {
            // 데이터베이스에서 작업 정보 조회
            AIGenerationJob job = generateService.getJobByRequestId(requestId);

            // 응답 데이터 구성
            Map<String, Object> response = new HashMap<>();
            response.put("requestId", job.getRequestId());
            response.put("status", job.getStatus());  // processing, completed, failed
            response.put("mode", job.getMode());      // image, video
            response.put("prompt", job.getPrompt());  // 원본 프롬프트

            // 완료 상태인 경우 결과 URL 포함
            if ("completed".equals(job.getStatus()) && job.getResultUrl() != null) {
                response.put("resultUrl", job.getResultUrl());
            }

            // 실패 상태인 경우 에러 메시지 포함
            if ("failed".equals(job.getStatus()) && job.getErrorMessage() != null) {
                response.put("errorMessage", job.getErrorMessage());
            }

            return ResponseEntity.ok(response);

        } catch (RuntimeException e) {
            // 작업을 찾을 수 없는 경우 404 에러 반환
            log.error("Failed to get generation status: {}", e.getMessage());
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * 외부 이미지/동영상 URL을 프록시하여 CORS 문제를 해결하고 스트리밍을 지원하는 엔드포인트
     *
     * 브라우저의 CORS (Cross-Origin Resource Sharing) 정책으로 인해
     * 외부 도메인의 이미지를 직접 로드할 수 없는 문제를 해결
     * 또한 비디오 스트리밍(Range Request)을 지원하여 대용량 파일 재생 문제 해결
     */
    @GetMapping("/image-proxy")
    public void proxyImage(@RequestParam String url, 
                           @RequestHeader(value = "Range", required = false) String range,
                           HttpServletRequest request, 
                           HttpServletResponse response) {
        try {
            // URL 유효성 검사
            if (url == null || url.trim().isEmpty()) {
                log.warn("Empty URL provided to image-proxy");
                response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                return;
            }

            // S3 URL인 경우 S3Service를 통해 스트리밍 (Range 지원)
            if (url.contains("amazonaws.com") || url.contains("s3.") || url.contains("cloudfront.net")) {
                log.info("S3/CloudFront URL detected, streaming via S3Service: {} (Range: {})", url, range);
                try (ResponseInputStream<GetObjectResponse> s3Stream = s3Service.downloadFileStream(url, range)) {
                    GetObjectResponse s3Response = s3Stream.response();
                    
                    response.setContentType(s3Response.contentType());
                    response.setContentLengthLong(s3Response.contentLength());
                    
                    // 캐시 설정 (1시간)
                    response.setHeader("Cache-Control", "public, max-age=3600");
                    
                    // Accept-Ranges 헤더 추가 (스트리밍 지원 알림)
                    response.setHeader("Accept-Ranges", "bytes");
                    
                    // Content-Range 및 Status 설정
                    if (s3Response.contentRange() != null) {
                        response.setHeader("Content-Range", s3Response.contentRange());
                        response.setStatus(HttpServletResponse.SC_PARTIAL_CONTENT);
                    } else {
                        response.setStatus(HttpServletResponse.SC_OK);
                    }
                    
                    s3Stream.transferTo(response.getOutputStream());
                } catch (Exception e) {
                    log.error("Failed to stream file from S3/CloudFront URL: {}. Error: {}", url, e.getMessage(), e);
                    if (!response.isCommitted()) {
                        // 파일이 존재하지 않는 경우 404, 그 외는 500
                        if (e.getMessage() != null && (e.getMessage().contains("NoSuchKey") || 
                            e.getMessage().contains("404") || e.getMessage().contains("not found"))) {
                            response.sendError(HttpServletResponse.SC_NOT_FOUND, 
                                "File not found: " + url);
                        } else {
                            response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                                "Failed to stream file: " + e.getMessage());
                        }
                    }
                }
                return;
            }

            // 외부 URL인 경우 HttpURLConnection을 통해 스트리밍
            log.info("Proxying file from external URL: {} (Range: {})", url, range);
            URL targetUrl = new URL(url);
            HttpURLConnection connection = (HttpURLConnection) targetUrl.openConnection();
            
            // 요청 헤더 전달 (Range 등)
            if (range != null) {
                connection.setRequestProperty("Range", range);
            }
            // User-Agent 설정 (일부 서버 차단 방지)
            connection.setRequestProperty("User-Agent", "Banana-Proxy/1.0");
            
            connection.connect();
            
            // 응답 상태 및 헤더 설정
            int responseCode = connection.getResponseCode();
            response.setStatus(responseCode);
            
            String contentType = connection.getContentType();
            if (contentType != null) response.setContentType(contentType);
            
            long contentLength = connection.getContentLengthLong();
            if (contentLength != -1) response.setContentLengthLong(contentLength);
            
            String contentRange = connection.getHeaderField("Content-Range");
            if (contentRange != null) response.setHeader("Content-Range", contentRange);
            
            response.setHeader("Accept-Ranges", "bytes");
            response.setHeader("Cache-Control", "public, max-age=3600");
            
            // 스트림 복사
            try (InputStream is = connection.getInputStream();
                 OutputStream os = response.getOutputStream()) {
                byte[] buffer = new byte[8192];
                int bytesRead;
                while ((bytesRead = is.read(buffer)) != -1) {
                    os.write(buffer, 0, bytesRead);
                }
            }
            
        } catch (Exception e) {
            log.error("Failed to proxy image from URL: {}. Error: {}", url, e.getMessage(), e);
            try {
                if (!response.isCommitted()) {
                    response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
                }
            } catch (IOException ex) {
                // 무시
            }
        }
    }
}
