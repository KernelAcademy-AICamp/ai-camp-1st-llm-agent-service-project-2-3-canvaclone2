package com.bbanana.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class RenderResponse {
    private RenderInfo render;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RenderInfo {
        private String id;
        private String status;
        private Integer progress;
        private String presignedUrl;
        private String message;
    }
}
