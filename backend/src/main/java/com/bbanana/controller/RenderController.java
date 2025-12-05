package com.bbanana.controller;

import com.bbanana.dto.RenderRequest;
import com.bbanana.dto.RenderResponse;
import com.bbanana.entity.RenderJob;
import com.bbanana.service.RenderService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.Optional;

@Slf4j
@RestController
@RequestMapping("/render")
@RequiredArgsConstructor
public class RenderController {

    private final RenderService renderService;

    @PostMapping
    public ResponseEntity<RenderResponse> startRender(@RequestBody RenderRequest request) {
        try {
            log.info("Received render request");

            Map<String, Object> design = request.getDesign();
            RenderRequest.RenderOptions options = request.getOptions();

            if (design == null || options == null || options.getSize() == null) {
                return ResponseEntity.badRequest().body(
                        new RenderResponse(new RenderResponse.RenderInfo(
                                null, "FAILED", 0, null, "Invalid request: design and options.size are required")));
            }

            Integer width = options.getSize().getWidth();
            Integer height = options.getSize().getHeight();
            Integer fps = options.getFps() != null ? options.getFps() : 30;

            if (width == null || height == null) {
                return ResponseEntity.badRequest().body(
                        new RenderResponse(new RenderResponse.RenderInfo(
                                null, "FAILED", 0, null, "Invalid request: width and height are required")));
            }

            // 렌더 작업 생성
            RenderJob job = renderService.createRenderJob(design, width, height, fps);

            // 비동기로 렌더링 시작
            renderService.processRenderJob(job.getJobId());

            log.info("Render job created: {}", job.getJobId());

            return ResponseEntity.ok(new RenderResponse(
                    new RenderResponse.RenderInfo(
                            job.getJobId(),
                            job.getStatus(),
                            job.getProgress(),
                            null,
                            "Render job started")));

        } catch (Exception e) {
            log.error("Failed to start render", e);
            return ResponseEntity.internalServerError().body(
                    new RenderResponse(new RenderResponse.RenderInfo(
                            null, "FAILED", 0, null, "Failed to start render: " + e.getMessage())));
        }
    }

    @GetMapping("/{jobId}")
    public ResponseEntity<RenderResponse> getRenderStatus(@PathVariable String jobId) {
        try {
            Optional<RenderJob> optionalJob = renderService.getRenderJob(jobId);

            if (optionalJob.isEmpty()) {
                return ResponseEntity.notFound().build();
            }

            RenderJob job = optionalJob.get();

            return ResponseEntity.ok(new RenderResponse(
                    new RenderResponse.RenderInfo(
                            job.getJobId(),
                            job.getStatus(),
                            job.getProgress(),
                            job.getOutputUrl(),
                            job.getErrorMessage())));

        } catch (Exception e) {
            log.error("Failed to get render status", e);
            return ResponseEntity.internalServerError().body(
                    new RenderResponse(new RenderResponse.RenderInfo(
                            jobId, "FAILED", 0, null, "Failed to get status: " + e.getMessage())));
        }
    }
}
