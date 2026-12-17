package com.sellerhub.catalog.controller;

import com.sellerhub.catalog.dto.CreateSellerRequest;
import com.sellerhub.catalog.dto.SellerResponse;
import com.sellerhub.catalog.service.SellerService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/sellers")
public class SellerController {

    private final SellerService sellerService;

    public SellerController(SellerService sellerService) {
        this.sellerService = sellerService;
    }

    @PostMapping
    public ResponseEntity<SellerResponse> createSeller(
            @RequestHeader(value = "X-User-Id", defaultValue = "demo-user-1") String userId,
            @RequestBody CreateSellerRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(sellerService.createSeller(userId, request));
    }

    @GetMapping("/me")
    public ResponseEntity<SellerResponse> getMyProfile(
            @RequestHeader(value = "X-User-Id", defaultValue = "demo-user-1") String userId
    ) {
        return ResponseEntity.ok(sellerService.getMySellerProfile(userId));
    }
}
