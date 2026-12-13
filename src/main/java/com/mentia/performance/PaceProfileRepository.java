package com.mentia.performance;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.mentia.performance.domain.PaceProfile;

interface PaceProfileRepository extends JpaRepository<PaceProfile, PaceProfile.Key> {

    List<PaceProfile> findByIdUserId(UUID userId);
}
