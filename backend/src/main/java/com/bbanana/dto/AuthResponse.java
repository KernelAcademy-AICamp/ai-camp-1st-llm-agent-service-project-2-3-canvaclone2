package com.bbanana.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AuthResponse {
    private String token;
    private UserDto user;
    
    @Data
    @Builder
    public static class UserDto {
        private Long id;
        private String email;
        private String name;
        private Integer credits;
        private String role;
    }
}

