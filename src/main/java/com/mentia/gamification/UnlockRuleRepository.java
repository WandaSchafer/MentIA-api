package com.mentia.gamification;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.mentia.gamification.domain.UnlockRule;

public interface UnlockRuleRepository extends JpaRepository<UnlockRule, UUID> {
}
