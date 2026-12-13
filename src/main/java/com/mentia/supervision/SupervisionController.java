package com.mentia.supervision;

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

import com.mentia.security.AuthenticatedUser;
import com.mentia.supervision.dto.AcceptInviteRequest;
import com.mentia.supervision.dto.InviteResponse;
import com.mentia.supervision.dto.LinkResponse;
import com.mentia.supervision.dto.SupervisedSummaryResponse;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1/supervision")
public class SupervisionController {

    private final SupervisionService service;

    public SupervisionController(SupervisionService service) {
        this.service = service;
    }

    @PostMapping("/invites")
    @ResponseStatus(HttpStatus.CREATED)
    public InviteResponse createInvite(@AuthenticationPrincipal AuthenticatedUser user) {
        return service.createInvite(user);
    }

    @PostMapping("/links")
    @ResponseStatus(HttpStatus.CREATED)
    public LinkResponse acceptInvite(@AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody AcceptInviteRequest request) {
        return service.acceptInvite(user, request.code());
    }

    @GetMapping("/supervised")
    public List<LinkResponse> supervised(@AuthenticationPrincipal AuthenticatedUser user) {
        return service.supervised(user);
    }

    @GetMapping("/supervised/{linkId}/summary")
    public SupervisedSummaryResponse supervisedSummary(@AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable UUID linkId) {
        return service.supervisedSummary(user, linkId);
    }

    @GetMapping("/supervisors")
    public List<LinkResponse> supervisors(@AuthenticationPrincipal AuthenticatedUser user) {
        return service.supervisors(user);
    }

    @DeleteMapping("/links/{linkId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revoke(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID linkId) {
        service.revoke(user, linkId);
    }
}
