package com.mentia.gamification;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.mentia.gamification.dto.FriendGroupDtos.CreateGroupRequest;
import com.mentia.gamification.dto.FriendGroupDtos.GroupDetail;
import com.mentia.gamification.dto.FriendGroupDtos.GroupInvite;
import com.mentia.gamification.dto.FriendGroupDtos.GroupSummary;
import com.mentia.gamification.dto.FriendGroupDtos.JoinGroupRequest;
import com.mentia.security.AuthenticatedUser;

import jakarta.validation.Valid;

/** Grupos de amigos con meta común (E2-18). */
@RestController
@RequestMapping("/api/v1/groups")
public class FriendGroupController {

    private final FriendGroupService service;

    public FriendGroupController(FriendGroupService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public GroupInvite create(@AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody CreateGroupRequest request) {
        return service.create(user, request);
    }

    @PostMapping("/join")
    public GroupDetail join(@AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody JoinGroupRequest request) {
        return service.join(user, request.code());
    }

    @GetMapping
    public List<GroupSummary> mine(@AuthenticationPrincipal AuthenticatedUser user) {
        return service.mine(user);
    }

    @GetMapping("/{groupId}")
    public GroupDetail detail(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID groupId) {
        return service.detail(user, groupId);
    }

    @PostMapping("/{groupId}/invite-code")
    public GroupInvite newCode(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID groupId) {
        return service.newCode(user, groupId);
    }

    @DeleteMapping("/{groupId}/members/me")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void leave(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID groupId) {
        service.leave(user, groupId);
    }
}
