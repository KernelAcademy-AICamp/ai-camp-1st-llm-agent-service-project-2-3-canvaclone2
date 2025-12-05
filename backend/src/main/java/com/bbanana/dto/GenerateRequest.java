package com.bbanana.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import lombok.Data;
import java.util.List;

@Data
public class GenerateRequest {
    private String mode; // image, video, lipsync, transform
    private String prompt;
    private String model;
    private String image; // base64 encoded
    @JsonProperty("referenceImage")
    @JsonDeserialize(using = ReferenceImageDeserializer.class)
    private Object referenceImage; // base64 encoded (String 또는 List<String> 지원)
    @JsonProperty("endImage")
    private String endImage; // base64 encoded 끝 이미지 (비디오 생성용, Google Veo 3.1 Fast 등)
    private String aspectRatio;
    
    // Hailuo 모델 옵션
    private String quality; // 퀄리티 (예: "PRO", "STANDARD")
    private String resolution; // 해상도 (예: "720P", "1080P")
    private Integer duration; // 영상 길이 (초 단위, 예: 6, 10, 20)
    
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
            // 배열인 경우 첫 번째 값만 반환 (일반 모델용)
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

