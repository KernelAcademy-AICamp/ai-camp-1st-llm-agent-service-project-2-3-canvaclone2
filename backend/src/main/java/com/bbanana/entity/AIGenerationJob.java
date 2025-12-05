package com.bbanana.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity
@Table(name = "ai_generation_jobs")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AIGenerationJob {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "request_id", unique = true, nullable = false)
    private String requestId;

    @ManyToOne
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(nullable = false)
    private String mode; // image | video

    @Column(nullable = false, columnDefinition = "TEXT")
    private String prompt;

    @Column(name = "model_id")
    private String modelId;

    @Column(nullable = false)
    private String status; // queued | running | completed | failed

    @Column(name = "result_url")
    private String resultUrl;

    @Column(name = "asset_id")
    private Long assetId;

    @Column(name = "error_message", length = 2000)
    private String errorMessage;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
        updatedAt = LocalDateTime.now();
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }
}


