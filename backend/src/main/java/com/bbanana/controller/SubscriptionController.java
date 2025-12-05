package com.bbanana.controller;

import com.bbanana.entity.Subscription;
import com.bbanana.entity.User;
import com.bbanana.repository.SubscriptionRepository;
import com.bbanana.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/subscriptions")
@RequiredArgsConstructor
public class SubscriptionController {
    
    private final SubscriptionRepository subscriptionRepository;
    private final UserRepository userRepository;
    
    @GetMapping
    public ResponseEntity<?> getSubscriptions(Authentication authentication) {
        if (authentication == null) {
            return ResponseEntity.status(401).body("로그인이 필요합니다.");
        }
        
        String email = authentication.getName();
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("사용자를 찾을 수 없습니다."));
        
        List<Subscription> subscriptions = subscriptionRepository.findByUserOrderByCreatedAtDesc(user);
        
        // 월간/연간 총액 계산
        double monthlyTotal = subscriptions.stream()
                .filter(s -> "active".equals(s.getStatus()))
                .mapToDouble(s -> s.getMonthlyPrice() != null ? s.getMonthlyPrice() : 0.0)
                .sum();
        
        double yearlyTotal = monthlyTotal * 12;
        
        Map<String, Object> response = new HashMap<>();
        response.put("subscriptions", subscriptions);
        response.put("monthlyTotal", monthlyTotal);
        response.put("yearlyTotal", yearlyTotal);
        response.put("monthlyTotalKRW", monthlyTotal * 1300); // 환율은 실제로는 API에서 가져와야 함
        response.put("yearlyTotalKRW", yearlyTotal * 1300);
        
        return ResponseEntity.ok(response);
    }
    
    @PostMapping
    public ResponseEntity<?> addSubscription(
            @RequestBody Map<String, Object> request,
            Authentication authentication
    ) {
        if (authentication == null) {
            return ResponseEntity.status(401).body("로그인이 필요합니다.");
        }
        
        String email = authentication.getName();
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("사용자를 찾을 수 없습니다."));
        
        Subscription subscription = Subscription.builder()
                .user(user)
                .serviceName((String) request.get("serviceName"))
                .serviceType((String) request.get("serviceType"))
                .monthlyPrice(((Number) request.get("monthlyPrice")).doubleValue())
                .status("active")
                .build();
        
        subscription = subscriptionRepository.save(subscription);
        return ResponseEntity.ok(subscription);
    }
    
    @PutMapping("/{id}")
    public ResponseEntity<?> updateSubscription(
            @PathVariable Long id,
            @RequestBody Map<String, Object> request,
            Authentication authentication
    ) {
        if (authentication == null) {
            return ResponseEntity.status(401).body("로그인이 필요합니다.");
        }
        
        String email = authentication.getName();
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("사용자를 찾을 수 없습니다."));
        
        Subscription subscription = subscriptionRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("구독을 찾을 수 없습니다."));
        
        if (!subscription.getUser().getId().equals(user.getId())) {
            return ResponseEntity.status(403).body("권한이 없습니다.");
        }
        
        if (request.containsKey("status")) {
            subscription.setStatus((String) request.get("status"));
        }
        if (request.containsKey("monthlyPrice")) {
            subscription.setMonthlyPrice(((Number) request.get("monthlyPrice")).doubleValue());
        }
        
        subscription = subscriptionRepository.save(subscription);
        return ResponseEntity.ok(subscription);
    }
    
    @DeleteMapping("/{id}")
    public ResponseEntity<?> deleteSubscription(
            @PathVariable Long id,
            Authentication authentication
    ) {
        if (authentication == null) {
            return ResponseEntity.status(401).body("로그인이 필요합니다.");
        }
        
        String email = authentication.getName();
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("사용자를 찾을 수 없습니다."));
        
        Subscription subscription = subscriptionRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("구독을 찾을 수 없습니다."));
        
        if (!subscription.getUser().getId().equals(user.getId())) {
            return ResponseEntity.status(403).body("권한이 없습니다.");
        }
        
        subscriptionRepository.delete(subscription);
        return ResponseEntity.noContent().build();
    }
}

