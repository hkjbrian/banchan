package com.banchan.server.auth;

import com.banchan.server.common.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/stores/{storeId}/invites")
@RequiredArgsConstructor
public class InviteController {

    private final InviteService inviteService;

    @PostMapping
    public ApiResponse<InviteService.InviteResponse> issue(@PathVariable Long storeId) {
        return ApiResponse.success(inviteService.issue(storeId));
    }
}
