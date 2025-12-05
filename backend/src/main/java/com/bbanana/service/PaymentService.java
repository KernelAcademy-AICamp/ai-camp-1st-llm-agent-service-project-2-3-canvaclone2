package com.bbanana.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Slf4j
public class PaymentService {
    
    @Value("${toss.payments.secret-key:}")
    private String secretKey;
    
    @Value("${toss.payments.test-mode:true}")
    private boolean testMode;
    
    private static final String TOSS_API_URL = "https://api.tosspayments.com/v1";
    private static final String TOSS_TEST_API_URL = "https://api.tosspayments.com/v1";
    
    private WebClient getWebClient() {
        String baseUrl = testMode ? TOSS_TEST_API_URL : TOSS_API_URL;
        String auth = Base64.getEncoder().encodeToString((secretKey + ":").getBytes(StandardCharsets.UTF_8));
        
        return WebClient.builder()
                .baseUrl(baseUrl)
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Basic " + auth)
                .defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .build();
    }
    
    public Mono<Map<String, Object>> createPayment(
            String orderId,
            String orderName,
            Integer amount,
            String customerEmail,
            String successUrl,
            String failUrl
    ) {
        if (secretKey.isEmpty()) {
            log.warn("Toss Payments secret key is not configured");
            // 테스트 모드에서는 시뮬레이션 응답 반환
            Map<String, Object> mockResponse = new HashMap<>();
            mockResponse.put("clientKey", "test_ck_D4yKeq5bgrpKRd0wYb8xJ07jOoE1");
            mockResponse.put("amount", amount);
            mockResponse.put("orderId", orderId);
            mockResponse.put("orderName", orderName);
            mockResponse.put("customerEmail", customerEmail);
            mockResponse.put("successUrl", successUrl);
            mockResponse.put("failUrl", failUrl);
            return Mono.just(mockResponse);
        }
        
        // 실제 토스페이먼츠 API는 결제 위젯을 통한 클라이언트 사이드 결제이므로
        // 여기서는 결제 정보만 반환
        Map<String, Object> response = new HashMap<>();
        response.put("clientKey", secretKey.startsWith("test_") ? "test_ck_D4yKeq5bgrpKRd0wYb8xJ07jOoE1" : "live_ck_...");
        response.put("amount", amount);
        response.put("orderId", orderId);
        response.put("orderName", orderName);
        response.put("customerEmail", customerEmail);
        response.put("customerName", customerEmail.split("@")[0]);
        response.put("successUrl", successUrl);
        response.put("failUrl", failUrl);
        
        return Mono.just(response);
    }
    
    public Mono<Map<String, Object>> confirmPayment(String paymentKey, String orderId, Integer amount) {
        if (secretKey.isEmpty()) {
            log.warn("Toss Payments secret key is not configured, returning mock response");
            // 테스트 모드에서는 시뮬레이션 응답 반환
            Map<String, Object> mockResponse = new HashMap<>();
            mockResponse.put("paymentKey", paymentKey);
            mockResponse.put("orderId", orderId);
            mockResponse.put("amount", amount);
            mockResponse.put("status", "DONE");
            mockResponse.put("method", "카드");
            return Mono.just(mockResponse);
        }
        
        Map<String, Object> requestBody = new HashMap<>();
        requestBody.put("paymentKey", paymentKey);
        requestBody.put("orderId", orderId);
        requestBody.put("amount", amount);
        
        return getWebClient()
                .post()
                .uri("/payments/confirm")
                .bodyValue(requestBody)
                .retrieve()
                .bodyToMono(new org.springframework.core.ParameterizedTypeReference<Map<String, Object>>() {})
                .doOnError(error -> log.error("Payment confirmation failed: {}", error.getMessage()));
    }
    
    public Mono<Map<String, Object>> cancelPayment(String paymentKey, String cancelReason) {
        if (secretKey.isEmpty()) {
            return Mono.error(new RuntimeException("결제 서비스가 설정되지 않았습니다."));
        }
        
        Map<String, Object> requestBody = new HashMap<>();
        requestBody.put("cancelReason", cancelReason);
        
        return getWebClient()
                .post()
                .uri("/payments/" + paymentKey + "/cancel")
                .bodyValue(requestBody)
                .retrieve()
                .bodyToMono(new org.springframework.core.ParameterizedTypeReference<Map<String, Object>>() {});
    }
}

