package com.bbanana.repository;

import com.bbanana.entity.PaymentHistory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface PaymentHistoryRepository extends JpaRepository<PaymentHistory, Long> {

    List<PaymentHistory> findByUserIdOrderByCreatedAtDesc(Long userId);

    Optional<PaymentHistory> findByOrderId(String orderId);

    List<PaymentHistory> findByStatusOrderByCreatedAtDesc(PaymentHistory.PaymentStatus status);

    @Query("SELECT SUM(p.amount) FROM PaymentHistory p WHERE p.status = 'DONE'")
    BigDecimal getTotalRevenue();

    @Query("SELECT COUNT(p) FROM PaymentHistory p WHERE p.status = 'DONE' AND p.createdAt >= :since")
    Long countSuccessfulPaymentsSince(LocalDateTime since);

    @Query("SELECT SUM(p.amount) FROM PaymentHistory p WHERE p.status = 'DONE' AND p.createdAt >= :since")
    BigDecimal getTotalRevenueSince(LocalDateTime since);
}
