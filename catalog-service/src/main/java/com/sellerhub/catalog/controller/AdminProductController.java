package com.sellerhub.catalog.controller;

import com.sellerhub.catalog.dto.ProductResponse;
import com.sellerhub.catalog.dto.RejectRequest;
import com.sellerhub.catalog.entity.ProductStatus;
import com.sellerhub.catalog.security.UserPrincipal;
import com.sellerhub.catalog.service.ProductService;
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
@RequestMapping("/api/v1/admin/products")
public class AdminProductController {

    private final ProductService productService;

    public AdminProductController(ProductService productService) {
        this.productService = productService;
    }

    @GetMapping
    public ResponseEntity<Page<ProductResponse>> listProducts(
            @RequestParam(required = false) ProductStatus status,
            @RequestParam(required = false) String sellerId,
            @RequestParam(required = false) String category,
            @PageableDefault(size = 20) Pageable pageable
    ) {
        return ResponseEntity.ok(productService.listAdminProducts(status, sellerId, category, pageable));
    }

    @PatchMapping("/{id}/approve")
    public ResponseEntity<ProductResponse> approveProduct(
            @PathVariable String id,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        return ResponseEntity.ok(productService.approveProduct(id, principal.getUserId()));
    }

    @PatchMapping("/{id}/reject")
    public ResponseEntity<ProductResponse> rejectProduct(
            @PathVariable String id,
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestBody(required = false) RejectRequest request
    ) {
        String reason = request != null ? request.reason() : null;
        return ResponseEntity.ok(productService.rejectProduct(id, principal.getUserId(), reason));
    }
}
