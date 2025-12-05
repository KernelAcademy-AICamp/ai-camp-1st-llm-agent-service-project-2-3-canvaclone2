// AI 생성 작업(Job) 상태 조회 컨트롤러
// docs/ARCHITECTURE.md의 데이터 흐름에서 작업 모니터링 기능 구현
// Kafka Consumer가 처리한 결과를 데이터베이스에서 조회하는 API 제공

package com.bbanana.controller;

import com.bbanana.entity.AIGenerationJob;
import com.bbanana.entity.User;
import com.bbanana.repository.AIGenerationJobRepository;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.Optional;

/**
 * AI 생성 작업의 상태를 조회하는 REST 컨트롤러
 *
 * docs/ARCHITECTURE.md의 데이터 흐름에서 상태 조회 기능:
 * - Kafka Consumer가 DB에 저장한 작업 결과를 조회
 * - Frontend의 폴링 요청에 대한 응답 제공
 * - 사용자별 작업 접근 권한 제어
 *
 * @RestController: JSON 응답 자동 처리
 * @RequestMapping("/jobs"): /api/jobs 경로 매핑
 * @RequiredArgsConstructor: final 필드 자동 주입 (Lombok)
 * @Slf4j: 로깅 기능 추가 (Lombok)
 */
@RestController
@RequestMapping("/jobs")
@RequiredArgsConstructor
@Slf4j
public class JobsController {

    // AI 생성 작업 데이터를 관리하는 JPA 리포지토리
    private final AIGenerationJobRepository jobRepository;

    /**
     * 특정 AI 생성 작업의 상세 상태를 조회하는 엔드포인트
     *
     * docs/ARCHITECTURE.md의 데이터 흐름에서 상태 모니터링:
     * - Kafka Consumer가 ai-generation-results 토픽에서 받은 결과를 DB에서 조회
     * - Frontend가 작업 완료 여부를 확인하기 위해 호출
     *
     * @param requestId 조회할 작업의 고유 ID
     * @param authentication Spring Security 인증 객체 (권한 검증용)
     * @return ResponseEntity<JobStatusResponse>: 작업 상태 정보
     *         - 200: 작업 정보 반환
     *         - 404: 작업을 찾을 수 없음
     *         - 403: 접근 권한 없음 (본인 작업이 아님)
     */
    @GetMapping("/{requestId}")
    public ResponseEntity<JobStatusResponse> getStatus(
            @PathVariable String requestId,
            Authentication authentication
    ) {
        // 보안 정책: permitAll() 설정으로 인증 없이도 조회 가능
        // 하지만 인증된 사용자는 본인의 작업만 조회 가능하도록 권한 제어

        // 데이터베이스에서 작업 조회
        Optional<AIGenerationJob> jobOpt = jobRepository.findByRequestId(requestId);
        if (jobOpt.isEmpty()) {
            return ResponseEntity.notFound().build();  // 작업 없음
        }
        AIGenerationJob job = jobOpt.get();

        // 권한 검증: 인증된 사용자는 본인 작업만 조회 가능
        if (authentication != null && authentication.isAuthenticated()) {
            User jobUser = job.getUser();
            if (jobUser == null) {
                log.warn("Job has no user associated. RequestId: {}", requestId);
                return ResponseEntity.status(500).build();  // 내부 서버 오류
            }
            String email = authentication.getName();
            if (!email.equals(jobUser.getEmail())) {
                return ResponseEntity.status(403).build();  // 권한 없음
            }
        }

        // 응답 객체 생성 및 반환
        JobStatusResponse resp = new JobStatusResponse(
                job.getRequestId(),
                job.getStatus(),
                job.getAssetId(),
                job.getResultUrl(),
                job.getErrorMessage()
        );
        return ResponseEntity.ok(resp);
    }

    /**
     * 실패한 AI 생성 작업 삭제 엔드포인트
     * 
     * 생성 실패한 작업을 삭제하여 재생성 시 문제가 없도록 함
     * 
     * @param requestId 삭제할 작업의 고유 ID
     * @param authentication Spring Security 인증 객체 (권한 검증용)
     * @return ResponseEntity<Void>
     *         - 200: 작업 삭제 성공
     *         - 404: 작업을 찾을 수 없음
     *         - 403: 접근 권한 없음 (본인 작업이 아님)
     *         - 400: 완료된 작업은 삭제할 수 없음
     */
    @DeleteMapping("/{requestId}")
    public ResponseEntity<Void> deleteJob(
            @PathVariable String requestId,
            Authentication authentication
    ) {
        // 데이터베이스에서 작업 조회
        Optional<AIGenerationJob> jobOpt = jobRepository.findByRequestId(requestId);
        if (jobOpt.isEmpty()) {
            return ResponseEntity.notFound().build();  // 작업 없음
        }
        AIGenerationJob job = jobOpt.get();

        // 권한 검증: 인증된 사용자는 본인 작업만 삭제 가능
        if (authentication != null && authentication.isAuthenticated()) {
            User jobUser = job.getUser();
            if (jobUser == null) {
                log.warn("Job has no user associated. RequestId: {}", requestId);
                return ResponseEntity.status(500).build();  // 내부 서버 오류
            }
            String email = authentication.getName();
            if (!email.equals(jobUser.getEmail())) {
                return ResponseEntity.status(403).build();  // 권한 없음
            }
        }

        // 완료된 작업은 삭제하지 않음 (데이터 보호)
        if ("completed".equals(job.getStatus()) && job.getAssetId() != null) {
            log.warn("Attempted to delete completed job with asset. RequestId: {}, AssetId: {}", 
                    requestId, job.getAssetId());
            return ResponseEntity.badRequest().build();  // 완료된 작업은 삭제 불가
        }

        // Job 삭제
        try {
            jobRepository.delete(job);
            log.info("Job deleted successfully. RequestId: {}, Status: {}", requestId, job.getStatus());
            return ResponseEntity.ok().build();
        } catch (Exception e) {
            log.error("Failed to delete job. RequestId: {}", requestId, e);
            return ResponseEntity.internalServerError().build();
        }
    }

    /**
     * AI 생성 작업 상태 응답 DTO (Data Transfer Object)
     *
     * API 응답으로 사용할 데이터 구조를 정의
     * 클라이언트에게 필요한 작업 정보만 선택적으로 제공
     *
     * @Data: getter, setter, toString, equals, hashCode 자동 생성 (Lombok)
     * @AllArgsConstructor: 모든 필드를 파라미터로 받는 생성자 자동 생성
     */
    @Data
    @AllArgsConstructor
    public static class JobStatusResponse {
        private String requestId;        // 작업 고유 ID
        private String status;          // 작업 상태 (queued | running | completed | failed)
        private Long assetId;          // 생성된 에셋 ID (완료 시)
        private String resultUrl;      // 결과 콘텐츠 URL (완료 시)
        private String errorMessage;   // 에러 메시지 (실패 시)
    }
}


