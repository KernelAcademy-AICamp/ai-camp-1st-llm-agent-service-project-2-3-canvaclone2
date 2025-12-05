package com.bbanana.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AIGenerationRequest implements Serializable {
    private String requestId;
    private String userId;
    private String mode; // "image" or "video"
    private String prompt;
    private String model;
    private String aspectRatio;
    private String image; // base64 encoded image for style consistency
    @JsonProperty("referenceImage")
    @JsonDeserialize(using = ReferenceImageDeserializer.class)
    private Object referenceImage; // base64 encoded reference image (String 또는 List<String> 지원, Nano-Banana 모델용)
    @JsonProperty("endImage")
    private String endImage; // base64 encoded 끝 이미지 (비디오 생성용, Google Veo 3.1 Fast 등)
    
    // Hailuo 모델 옵션
    private String quality; // 퀄리티 (예: "PRO", "STANDARD")
    private String resolution; // 해상도 (예: "720P", "1080P")
    private Integer duration; // 영상 길이 (초 단위, 예: 6, 10, 20)
    
    private Long timestamp;
    
    /**
     * referenceImage를 String으로 변환 (단일 이미지인 경우)
     */
    public String getReferenceImageAsString() {
        if (referenceImage == null) {
            return null;
        }
        if (referenceImage instanceof String) {
            return (String) referenceImage;
        }
        if (referenceImage instanceof List) {
            @SuppressWarnings("unchecked")
            List<String> list = (List<String>) referenceImage;
            return list.isEmpty() ? null : list.get(0);
        }
        return referenceImage.toString();
    }
    
    /**
     * referenceImage를 List로 변환 (Nano-Banana 모델용)
     */
    @SuppressWarnings("unchecked")
    public List<String> getReferenceImageAsList() {
        if (referenceImage == null) {
            return null;
        }
        if (referenceImage instanceof List) {
            return (List<String>) referenceImage;
        }
        if (referenceImage instanceof String) {
            return List.of((String) referenceImage);
        }
        return null;
    }
}

