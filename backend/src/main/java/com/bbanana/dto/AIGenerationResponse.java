package com.bbanana.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class AIGenerationResponse implements Serializable {
    @JsonProperty("requestId")
    private String requestId;
    
    @JsonProperty("userId")
    private String userId;
    
    @JsonProperty("status")
    private String status; // "processing", "completed", "failed"
    
    @JsonProperty("mode")
    private String mode;
    
    @JsonProperty("result")
    private Map<String, Object> result;
    
    @JsonProperty("errorMessage")
    private String errorMessage;
    
    @JsonProperty("timestamp")
    private Long timestamp;
}

