package com.bbanana.controller;

import com.bbanana.entity.User;
import com.bbanana.repository.UserRepository;
import com.bbanana.service.PaymentService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Mono;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/payments")
@RequiredArgsConstructor
@Slf4j
public class PaymentController {
    
    private final PaymentService paymentService;
    private final UserRepository userRepository;
    
    @PostMapping("/create")
    public Mono<ResponseEntity<Object>> createPayment(
            @RequestBody Map<String, Object> request,
            Authentication authentication
    ) {
        if (authentication == null || !authentication.isAuthenticated()) {
            log.warn("Payment creation requested without authentication");
            return Mono.just(ResponseEntity.status(HttpStatus.UNAUTHORIZED).body("로그인이 필요합니다."));
        }
        
        String email = authentication.getName();
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("사용자를 찾을 수 없습니다."));
        
        String packageId = (String) request.get("packageId");
        Integer amount = (Integer) request.get("amount");
        String orderName = (String) request.get("orderName");
        
        String orderId = UUID.randomUUID().toString();
        String successUrl = (String) request.getOrDefault("successUrl", "http://localhost:3000/payment/success");
        String failUrl = (String) request.getOrDefault("failUrl", "http://localhost:3000/payment/fail");
        
        return paymentService.createPayment(
                orderId,
                orderName != null ? orderName : "크레딧 구매",
                amount,
                user.getEmail(),
                successUrl,
                failUrl
        )
        .map(response -> {
            Map<String, Object> result = new HashMap<>();
            result.put("orderId", orderId);
            result.put("paymentData", response);
            return ResponseEntity.ok((Object) result);
        })
        .onErrorReturn(ResponseEntity.internalServerError().build());
    }
    
    @PostMapping("/confirm")
    public Mono<ResponseEntity<Object>> confirmPayment(
            @RequestBody Map<String, Object> request,
            Authentication authentication
    ) {
        if (authentication == null) {
            return Mono.just(ResponseEntity.status(401).body("로그인이 필요합니다."));
        }
        
        String paymentKey = (String) request.get("paymentKey");
        String orderId = (String) request.get("orderId");
        Integer amount = (Integer) request.get("amount");
        
        return paymentService.confirmPayment(paymentKey, orderId, amount)
                .map(response -> {
                    // 결제 성공 시 크레딧 추가 로직
                    String email = authentication.getName();
                    User user = userRepository.findByEmail(email)
                            .orElseThrow(() -> new RuntimeException("사용자를 찾을 수 없습니다."));
                    
                    // 크레딧 계산 (예: $10 = 200 크레딧)
                    Integer credits = calculateCredits(amount);
                    user.setCredits(user.getCredits() + credits);
                    userRepository.save(user);
                    
                    return ResponseEntity.ok((Object) response);
                })
                .onErrorReturn(ResponseEntity.internalServerError().build());
    }
    
    private Integer calculateCredits(Integer amount) {
        // 금액에 따른 크레딧 계산
        if (amount <= 10) return 200;
        if (amount <= 30) return 630;
        if (amount <= 50) return 1100;
        if (amount <= 100) return 2300;
        return 5000;
    }
}

