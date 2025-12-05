package com.bbanana.repository;

import com.bbanana.entity.AIGenerationJob;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface AIGenerationJobRepository extends JpaRepository<AIGenerationJob, Long> {
    Optional<AIGenerationJob> findByRequestId(String requestId);
}


