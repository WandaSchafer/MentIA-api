package com.mentia.gamification;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.mentia.gamification.domain.UserUnlock;

public interface UserUnlockRepository extends JpaRepository<UserUnlock, UserUnlock.Key> {

    List<UserUnlock> findByIdUserId(UUID userId);
}
