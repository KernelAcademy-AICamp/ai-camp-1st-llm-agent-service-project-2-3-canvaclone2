package com.bbanana.controller;

import com.bbanana.entity.Asset;
import com.bbanana.repository.AssetRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/works")
@RequiredArgsConstructor
public class WorksController {

    private final AssetRepository assetRepository;

    @GetMapping
    public ResponseEntity<List<WorkResponse>> getWorks(
            @RequestParam(value = "type", required = false) String type
    ) {
        List<Asset> assets;
        if (type != null && !type.isEmpty()) {
            assets = assetRepository.findByModeOrderByCreatedAtDesc(type);
        } else {
            assets = assetRepository.findAllByOrderByCreatedAtDesc();
        }

        List<WorkResponse> response = assets.stream().map(asset -> {
            WorkResponse w = new WorkResponse();
            w.setId(asset.getId());
            w.setType(asset.getMode());
            w.setThumbnail(asset.getS3ThumbnailUrl());
            w.setTitle(asset.getPrompt());
            w.setViews(0);
            w.setLikes(0);
            // 사용자명이 필요한 경우 User 엔티티에 노출 가능한 필드를 선택
            w.setCreatorName(asset.getUser() != null
                    ? (asset.getUser().getName() != null && !asset.getUser().getName().isEmpty()
                        ? asset.getUser().getName()
                        : asset.getUser().getEmail())
                    : "익명");
            return w;
        }).collect(Collectors.toList());

        return ResponseEntity.ok(response);
    }

    /**
     * 작품 목록 (페이지네이션) - 무한스크롤용
     * 예: /works/paged?page=0&size=20&type=image
     */
    @GetMapping("/paged")
    public ResponseEntity<Page<WorkResponse>> getWorksPaged(
            @RequestParam(value = "type", required = false) String type,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        Pageable pageable = PageRequest.of(page, size, Sort.by("createdAt").descending());

        Page<Asset> assetPage;
        if (type != null && !type.isEmpty()) {
            assetPage = assetRepository.findByModeOrderByCreatedAtDesc(type, pageable);
        } else {
            assetPage = assetRepository.findAllByOrderByCreatedAtDesc(pageable);
        }

        List<WorkResponse> content = assetPage.getContent().stream().map(asset -> {
            WorkResponse w = new WorkResponse();
            w.setId(asset.getId());
            w.setType(asset.getMode());
            w.setThumbnail(asset.getS3ThumbnailUrl());
            w.setTitle(asset.getPrompt());
            w.setViews(0);
            w.setLikes(0);
            w.setCreatorName(asset.getUser() != null
                    ? (asset.getUser().getName() != null && !asset.getUser().getName().isEmpty()
                        ? asset.getUser().getName()
                        : asset.getUser().getEmail())
                    : "익명");
            return w;
        }).collect(Collectors.toList());

        Page<WorkResponse> response = new PageImpl<>(content, pageable, assetPage.getTotalElements());
        return ResponseEntity.ok(response);
    }
    public static class WorkResponse {
        private Long id;
        private String title;
        private String thumbnail;
        private String type; // image | video | ...
        private Integer views;
        private Integer likes;
        private String creatorName;

        public Long getId() { return id; }
        public void setId(Long id) { this.id = id; }
        public String getTitle() { return title; }
        public void setTitle(String title) { this.title = title; }
        public String getThumbnail() { return thumbnail; }
        public void setThumbnail(String thumbnail) { this.thumbnail = thumbnail; }
        public String getType() { return type; }
        public void setType(String type) { this.type = type; }
        public Integer getViews() { return views; }
        public void setViews(Integer views) { this.views = views; }
        public Integer getLikes() { return likes; }
        public void setLikes(Integer likes) { this.likes = likes; }
        public String getCreatorName() { return creatorName; }
        public void setCreatorName(String creatorName) { this.creatorName = creatorName; }
    }
}


