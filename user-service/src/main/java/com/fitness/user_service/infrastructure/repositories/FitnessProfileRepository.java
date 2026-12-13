package com.fitness.user_service.infrastructure.repositories;

import com.fitness.user_service.domain.models.FitnessProfile;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface FitnessProfileRepository extends JpaRepository<FitnessProfile, String> {

    Optional<FitnessProfile> findByUserId(String userId);
}
