package com.bbanana.dto;

import lombok.Data;
import java.util.Map;

@Data
public class RenderRequest {
    private Map<String, Object> design;
    private RenderOptions options;

    @Data
    public static class RenderOptions {
        private Integer fps = 30;
        private Size size;
        private String format = "mp4";
    }

    @Data
    public static class Size {
        private Integer width;
        private Integer height;
    }
}
