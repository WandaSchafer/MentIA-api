package com.mentia.common.error;

/**
 * Códigos de error estables del contrato (openapi.yaml). El front depende de estos valores.
 */
public enum ErrorCode {
    VALIDATION_ERROR,
    USERNAME_TAKEN,
    INVALID_CREDENTIALS,
    INVALID_RECOVERY,
    UNAUTHORIZED,
    FORBIDDEN,
    ASSESSMENT_REQUIRED,
    SESSION_NOT_FOUND,
    SESSION_STATE_INVALID,
    ITEM_NOT_IN_SESSION,
    ATTEMPT_CONFLICT,
    PUSH_DISABLED,
    USER_NOT_FOUND,
    PROFILE_NOT_AVAILABLE,
    INVALID_INVITE,
    SUPERVISION_LIMIT,
    LINK_EXISTS,
    LINK_NOT_FOUND,
    GAME_NOT_FOUND,
    GAME_ALREADY_UNLOCKED,
    TRIAL_USED,
    INTERNAL_ERROR
}
