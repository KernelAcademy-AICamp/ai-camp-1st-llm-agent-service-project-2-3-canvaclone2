package com.bbanana.repository;

import com.bbanana.entity.RenderJob;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface RenderJobRepository extends JpaRepository<RenderJob, Long> {
    Optional<RenderJob> findByJobId(String jobId);
}
