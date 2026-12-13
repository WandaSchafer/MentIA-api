package com.mentia.gamification;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.Min;

/** {@code mentia.groups.*} (E2-18): tope de personas por grupo y de grupos por persona. */
@Validated
@ConfigurationProperties(prefix = "mentia.groups")
public record FriendGroupProperties(@Min(2) int maxMembers, @Min(1) int maxGroupsPerUser) {
}
