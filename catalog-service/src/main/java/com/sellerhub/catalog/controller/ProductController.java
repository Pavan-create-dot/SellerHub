package com.sellerhub.catalog.controller;

import com.sellerhub.catalog.dto.CreateProductRequest;
import com.sellerhub.catalog.dto.ProductResponse;
import com.sellerhub.catalog.dto.UpdateInventoryRequest;
import com.sellerhub.catalog.dto.UpdateProductRequest;
import com.sellerhub.catalog.entity.ProductStatus;
import com.sellerhub.catalog.service.ProductService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/products")
public class ProductController {

    private final ProductService productService;

    public ProductController(ProductService productService) {
        this.productService = productService;
    }

    @PostMapping
    public ResponseEntity<ProductResponse> createProduct(
            // TODO: Remove temporary X-User-Id header in Phase 2 when JWT authentication is added
            @RequestHeader(value = "X-User-Id", defaultValue = "demo-user-1") String userId,
            @RequestBody CreateProductRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(productService.createProduct(userId, request));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ProductResponse> updateProduct(
            // TODO: Remove temporary X-User-Id header in Phase 2 when JWT authentication is added
            @RequestHeader(value = "X-User-Id", defaultValue = "demo-user-1") String userId,
            @PathVariable String id,
            @RequestBody UpdateProductRequest request
    ) {
        return ResponseEntity.ok(productService.updateProduct(userId, id, request));
    }

    @PatchMapping("/{id}/inventory")
    public ResponseEntity<ProductResponse> updateInventory(
            // TODO: Remove temporary X-User-Id header in Phase 2 when JWT authentication is added
            @RequestHeader(value = "X-User-Id", defaultValue = "demo-user-1") String userId,
            @PathVariable String id,
            @RequestBody UpdateInventoryRequest request
    ) {
        return ResponseEntity.ok(productService.updateInventory(userId, id, request));
    }

    @GetMapping
    public ResponseEntity<Page<ProductResponse>> listMyProducts(
            // TODO: Remove temporary X-User-Id header in Phase 2 when JWT authentication is added
            @RequestHeader(value = "X-User-Id", defaultValue = "demo-user-1") String userId,
            @RequestParam(required = false) ProductStatus status,
            @RequestParam(required = false) String category,
            @RequestParam(name = "q", required = false) String searchQuery,
            @PageableDefault(size = 20) Pageable pageable
    ) {
        return ResponseEntity.ok(
                productService.listSellerProducts(userId, status, category, searchQuery, pageable));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ProductResponse> getProduct(@PathVariable String id) {
        return ResponseEntity.ok(productService.getProductById(id));
    }

    @PatchMapping("/{id}/submit")
    public ResponseEntity<ProductResponse> submitProduct(
            // TODO: Remove temporary X-User-Id header in Phase 2 when JWT authentication is added
            @RequestHeader(value = "X-User-Id", defaultValue = "demo-user-1") String userId,
            @PathVariable String id
    ) {
        return ResponseEntity.ok(productService.submitProduct(userId, id));
    }
}
