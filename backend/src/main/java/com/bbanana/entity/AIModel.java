package com.bbanana.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "ai_models")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AIModel {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    
    @Column(nullable = false)
    private String name;
    
    @Column(name = "service_name")
    private String serviceName;
    
    @Column(nullable = false)
    private String mode; // image, video, lipsync, transform
    
    @Column(name = "is_active", columnDefinition = "BOOLEAN DEFAULT TRUE")
    private Boolean isActive = true;
    
    @Column(name = "display_order")
    private Integer displayOrder;
    
    @Column(name = "favicon_url")
    private String faviconUrl;
    
    @Column(name = "credit_cost", columnDefinition = "INT DEFAULT 1")
    private Integer creditCost = 1;
    
    private String description;
}

