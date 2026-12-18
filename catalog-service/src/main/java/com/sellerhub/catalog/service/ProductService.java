package com.sellerhub.catalog.service;

import com.sellerhub.catalog.dto.CreateProductRequest;
import com.sellerhub.catalog.dto.ProductResponse;
import com.sellerhub.catalog.dto.UpdateInventoryRequest;
import com.sellerhub.catalog.dto.UpdateProductRequest;
import com.sellerhub.catalog.entity.Product;
import com.sellerhub.catalog.entity.ProductStatus;
import com.sellerhub.catalog.entity.Seller;
import com.sellerhub.catalog.entity.SellerStatus;
import com.sellerhub.catalog.event.OutboxService;
import com.sellerhub.catalog.event.ProductInventoryUpdatedEvent;
import com.sellerhub.catalog.event.ProductStatusChangedEvent;
import com.sellerhub.catalog.exception.BusinessRuleException;
import com.sellerhub.catalog.exception.DuplicateResourceException;
import com.sellerhub.catalog.exception.ResourceNotFoundException;
import com.sellerhub.catalog.repository.ProductRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.support.PageableExecutionUtils;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class ProductService {

    private static final String PRODUCT_EVENTS_TOPIC = "product.events";

    private final ProductRepository productRepository;
    private final SellerService sellerService;
    private final MongoTemplate mongoTemplate;
    private final OutboxService outboxService;

    public ProductService(
            ProductRepository productRepository,
            SellerService sellerService,
            MongoTemplate mongoTemplate,
            OutboxService outboxService
    ) {
        this.productRepository = productRepository;
        this.sellerService = sellerService;
        this.mongoTemplate = mongoTemplate;
        this.outboxService = outboxService;
    }

    public ProductResponse createProduct(String userId, CreateProductRequest request) {
        Seller seller = requireApprovedSeller(userId);
        if (productRepository.existsBySellerIdAndSku(seller.getId(), request.sku())) {
            throw new DuplicateResourceException("Product with SKU '" + request.sku() + "' already exists for this seller");
        }

        Product product = new Product();
        product.setSellerId(seller.getId());
        product.setName(request.name());
        product.setDescription(request.description());
        product.setCategory(request.category());
        product.setPrice(request.price());
        product.setSku(request.sku());
        product.setStockQuantity(request.stockQuantity());
        product.setStatus(ProductStatus.DRAFT);

        return ProductResponse.from(productRepository.save(product));
    }

    public ProductResponse updateProduct(String userId, String productId, UpdateProductRequest request) {
        Seller seller = requireApprovedSeller(userId);
        Product product = findOwnedProductOrThrow(productId, seller.getId());

        if (product.getStatus() != ProductStatus.DRAFT && product.getStatus() != ProductStatus.REJECTED) {
            throw new BusinessRuleException(
                    "Only DRAFT or REJECTED products can be edited. Current status: " + product.getStatus());
        }

        product.setName(request.name());
        product.setDescription(request.description());
        product.setCategory(request.category());
        product.setPrice(request.price());
        product.setStockQuantity(request.stockQuantity());
        if (product.getStatus() == ProductStatus.REJECTED) {
            product.setStatus(ProductStatus.DRAFT);
            product.setRejectionReason(null);
        }

        return ProductResponse.from(productRepository.save(product));
    }

    @Transactional
    public ProductResponse updateInventory(String userId, String productId, UpdateInventoryRequest request) {
        Seller seller = requireApprovedSeller(userId);
        Product product = findOwnedProductOrThrow(productId, seller.getId());

        if (product.getStatus() != ProductStatus.APPROVED) {
            throw new BusinessRuleException(
                    "Inventory endpoint is only for APPROVED products. Current status: " + product.getStatus());
        }

        if (request.price() != null) {
            product.setPrice(request.price());
        }
        if (request.stockQuantity() != null) {
            product.setStockQuantity(request.stockQuantity());
        }

        Product saved = productRepository.save(product);
        String eventId = UUID.randomUUID().toString();
        ProductInventoryUpdatedEvent payload = new ProductInventoryUpdatedEvent(
                eventId,
                "PRODUCT_INVENTORY_UPDATED",
                "1.0",
                Instant.now(),
                saved.getId(),
                saved.getSellerId(),
                saved.getPrice(),
                saved.getStockQuantity(),
                userId
        );
        outboxService.saveEvent(eventId, PRODUCT_EVENTS_TOPIC, saved.getId(), "PRODUCT_INVENTORY_UPDATED", payload);

        return ProductResponse.from(saved);
    }

    @Transactional
    public ProductResponse submitProduct(String userId, String productId) {
        Seller seller = requireApprovedSeller(userId);
        Product product = findOwnedProductOrThrow(productId, seller.getId());

        if (product.getStatus() != ProductStatus.DRAFT && product.getStatus() != ProductStatus.REJECTED) {
            throw new BusinessRuleException(
                    "Only DRAFT or REJECTED products can be submitted. Current status: " + product.getStatus());
        }

        ProductStatus previousStatus = product.getStatus();
        product.setStatus(ProductStatus.SUBMITTED);
        product.setRejectionReason(null);

        Product saved = productRepository.save(product);
        saveProductStatusEvent(saved, previousStatus, userId, null);
        return ProductResponse.from(saved);
    }

    public Page<ProductResponse> listSellerProducts(
            String userId,
            ProductStatus status,
            String category,
            String searchQuery,
            Pageable pageable
    ) {
        Seller seller = requireApprovedSeller(userId);
        return queryProducts(seller.getId(), status, category, searchQuery, pageable);
    }

    public ProductResponse getProductById(String productId, String requesterUserId, boolean isAdmin) {
        Product product = findProductOrThrow(productId);
        if (!isAdmin) {
            Seller seller = sellerService.getSellerEntityByUserId(requesterUserId);
            if (!product.getSellerId().equals(seller.getId())) {
                throw new AccessDeniedException("You do not have permission to view this product");
            }
        }
        return ProductResponse.from(product);
    }

    public Page<ProductResponse> listAdminProducts(
            ProductStatus status,
            String sellerId,
            String category,
            Pageable pageable
    ) {
        return queryProducts(sellerId, status, category, null, pageable);
    }

    @Transactional
    public ProductResponse approveProduct(String productId, String adminUserId) {
        Product product = findProductOrThrow(productId);
        if (product.getStatus() != ProductStatus.SUBMITTED) {
            throw new BusinessRuleException(
                    "Only SUBMITTED products can be approved. Current status: " + product.getStatus());
        }

        ProductStatus previousStatus = product.getStatus();
        product.setStatus(ProductStatus.APPROVED);
        product.setRejectionReason(null);
        product.setReviewedBy(adminUserId);
        product.setReviewedAt(Instant.now());

        Product saved = productRepository.save(product);
        saveProductStatusEvent(saved, previousStatus, adminUserId, null);
        return ProductResponse.from(saved);
    }

    @Transactional
    public ProductResponse rejectProduct(String productId, String adminUserId, String reason) {
        Product product = findProductOrThrow(productId);
        if (product.getStatus() != ProductStatus.SUBMITTED) {
            throw new BusinessRuleException(
                    "Only SUBMITTED products can be rejected. Current status: " + product.getStatus());
        }

        ProductStatus previousStatus = product.getStatus();
        product.setStatus(ProductStatus.REJECTED);
        product.setRejectionReason(reason);
        product.setReviewedBy(adminUserId);
        product.setReviewedAt(Instant.now());

        Product saved = productRepository.save(product);
        saveProductStatusEvent(saved, previousStatus, adminUserId, reason);
        return ProductResponse.from(saved);
    }

    private void saveProductStatusEvent(
            Product saved,
            ProductStatus previousStatus,
            String changedBy,
            String reason
    ) {
        String eventId = UUID.randomUUID().toString();
        ProductStatusChangedEvent payload = new ProductStatusChangedEvent(
                eventId,
                "PRODUCT_STATUS_CHANGED",
                "1.0",
                Instant.now(),
                saved.getId(),
                saved.getSellerId(),
                saved.getName(),
                previousStatus.name(),
                saved.getStatus().name(),
                changedBy,
                reason
        );
        outboxService.saveEvent(eventId, PRODUCT_EVENTS_TOPIC, saved.getId(), "PRODUCT_STATUS_CHANGED", payload);
    }

    private Page<ProductResponse> queryProducts(
            String sellerId,
            ProductStatus status,
            String category,
            String searchQuery,
            Pageable pageable
    ) {
        List<Criteria> criteriaList = new ArrayList<>();
        if (sellerId != null && !sellerId.isBlank()) {
            criteriaList.add(Criteria.where("sellerId").is(sellerId));
        }
        if (status != null) {
            criteriaList.add(Criteria.where("status").is(status));
        }
        if (category != null && !category.isBlank()) {
            criteriaList.add(Criteria.where("category").is(category));
        }
        if (searchQuery != null && !searchQuery.isBlank()) {
            String safePattern = Pattern.quote(searchQuery.trim());
            criteriaList.add(new Criteria().orOperator(
                    Criteria.where("name").regex(safePattern, "i"),
                    Criteria.where("description").regex(safePattern, "i")
            ));
        }

        Query query = new Query();
        if (!criteriaList.isEmpty()) {
            query.addCriteria(new Criteria().andOperator(criteriaList.toArray(new Criteria[0])));
        }

        long total = mongoTemplate.count(query, Product.class);
        query.with(pageable);
        List<Product> products = mongoTemplate.find(query, Product.class);

        return PageableExecutionUtils.getPage(products, pageable, () -> total)
                .map(ProductResponse::from);
    }

    private Seller requireApprovedSeller(String userId) {
        Seller seller = sellerService.getSellerEntityByUserId(userId);
        if (seller.getStatus() != SellerStatus.APPROVED) {
            throw new BusinessRuleException("Seller must be APPROVED to manage products. Current status: " + seller.getStatus());
        }
        return seller;
    }

    private Product findOwnedProductOrThrow(String productId, String sellerId) {
        Product product = findProductOrThrow(productId);
        if (!product.getSellerId().equals(sellerId)) {
            throw new AccessDeniedException("You do not have permission to modify this product");
        }
        return product;
    }

    private Product findProductOrThrow(String productId) {
        return productRepository.findById(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found: " + productId));
    }
}
