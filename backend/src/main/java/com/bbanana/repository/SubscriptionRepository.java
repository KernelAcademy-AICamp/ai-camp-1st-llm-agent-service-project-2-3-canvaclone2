package com.bbanana.repository;

import com.bbanana.entity.Subscription;
import com.bbanana.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface SubscriptionRepository extends JpaRepository<Subscription, Long> {
    List<Subscription> findByUserOrderByCreatedAtDesc(User user);
    List<Subscription> findByUserAndStatusOrderByCreatedAtDesc(User user, String status);
}

