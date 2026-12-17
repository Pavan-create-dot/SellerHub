package com.sellerhub.catalog.controller;

import com.sellerhub.catalog.dto.RejectRequest;
import com.sellerhub.catalog.dto.SellerResponse;
import com.sellerhub.catalog.entity.SellerStatus;
import com.sellerhub.catalog.security.UserPrincipal;
import com.sellerhub.catalog.service.SellerService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/sellers")
public class AdminSellerController {

    private final SellerService sellerService;

    public AdminSellerController(SellerService sellerService) {
        this.sellerService = sellerService;
    }

    @GetMapping
    public ResponseEntity<Page<SellerResponse>> listSellers(
            @RequestParam(required = false) SellerStatus status,
            @PageableDefault(size = 20) Pageable pageable
    ) {
        return ResponseEntity.ok(sellerService.listSellers(status, pageable));
    }

    @GetMapping("/{id}")
    public ResponseEntity<SellerResponse> getSeller(@PathVariable String id) {
        return ResponseEntity.ok(sellerService.getSellerById(id));
    }

    @PatchMapping("/{id}/approve")
    public ResponseEntity<SellerResponse> approveSeller(
            @PathVariable String id,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        return ResponseEntity.ok(sellerService.approveSeller(id, principal.getUserId()));
    }

    @PatchMapping("/{id}/reject")
    public ResponseEntity<SellerResponse> rejectSeller(
            @PathVariable String id,
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestBody(required = false) RejectRequest request
    ) {
        String reason = request != null ? request.reason() : null;
        return ResponseEntity.ok(sellerService.rejectSeller(id, principal.getUserId(), reason));
    }
}
