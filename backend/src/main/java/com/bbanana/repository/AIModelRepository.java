package com.bbanana.repository;

import com.bbanana.entity.AIModel;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface AIModelRepository extends JpaRepository<AIModel, Long> {
    List<AIModel> findByModeAndIsActiveTrueOrderByDisplayOrderAsc(String mode);
    List<AIModel> findByIsActiveTrueOrderByDisplayOrderAsc();
}

