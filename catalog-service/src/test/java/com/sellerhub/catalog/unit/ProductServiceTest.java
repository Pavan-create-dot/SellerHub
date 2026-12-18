package com.sellerhub.catalog.unit;

import com.sellerhub.catalog.dto.CreateProductRequest;
import com.sellerhub.catalog.dto.ProductResponse;
import com.sellerhub.catalog.entity.Product;
import com.sellerhub.catalog.entity.ProductStatus;
import com.sellerhub.catalog.entity.Seller;
import com.sellerhub.catalog.entity.SellerStatus;
import com.sellerhub.catalog.event.OutboxService;
import com.sellerhub.catalog.event.ProductStatusChangedEvent;
import com.sellerhub.catalog.exception.BusinessRuleException;
import com.sellerhub.catalog.exception.DuplicateResourceException;
import com.sellerhub.catalog.repository.ProductRepository;
import com.sellerhub.catalog.service.ProductService;
import com.sellerhub.catalog.service.SellerService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProductServiceTest {

    @Mock
    private ProductRepository productRepository;

    @Mock
    private SellerService sellerService;

    @Mock
    private MongoTemplate mongoTemplate;

    @Mock
    private OutboxService outboxService;

    @InjectMocks
    private ProductService productService;

    @Test
    void createProduct_whenSellerNotApproved_throwsBusinessRuleException() {
        Seller pendingSeller = new Seller();
        pendingSeller.setId("seller-1");
        pendingSeller.setUserId("user-1");
        pendingSeller.setStatus(SellerStatus.PENDING);

        CreateProductRequest request = new CreateProductRequest(
                "Wireless Mouse",
                "Ergonomic mouse",
                "ELECTRONICS",
                new BigDecimal("29.99"),
                "SKU-001",
                10
        );

        when(sellerService.getSellerEntityByUserId("user-1")).thenReturn(pendingSeller);

        BusinessRuleException ex = assertThrows(
                BusinessRuleException.class,
                () -> productService.createProduct("user-1", request)
        );

        assertTrue(ex.getMessage().contains("APPROVED"));
        verify(productRepository, never()).save(any());
    }

    @Test
    void approveProduct_whenProductIsDraft_throwsBusinessRuleException() {
        Product draftProduct = new Product();
        draftProduct.setId("prod-1");
        draftProduct.setStatus(ProductStatus.DRAFT);

        when(productRepository.findById("prod-1")).thenReturn(Optional.of(draftProduct));

        BusinessRuleException ex = assertThrows(
                BusinessRuleException.class,
                () -> productService.approveProduct("prod-1", "admin-1")
        );

        assertTrue(ex.getMessage().contains("SUBMITTED"));
        verify(productRepository, never()).save(any());
        verify(outboxService, never()).saveEvent(any(), any(), any(), any(), any());
    }

    @Test
    void createProduct_whenDuplicateSku_throwsDuplicateResourceException() {
        Seller approvedSeller = new Seller();
        approvedSeller.setId("seller-1");
        approvedSeller.setUserId("user-1");
        approvedSeller.setStatus(SellerStatus.APPROVED);

        CreateProductRequest request = new CreateProductRequest(
                "Wireless Mouse",
                "Ergonomic mouse",
                "ELECTRONICS",
                new BigDecimal("29.99"),
                "SKU-DUP",
                10
        );

        when(sellerService.getSellerEntityByUserId("user-1")).thenReturn(approvedSeller);
        when(productRepository.existsBySellerIdAndSku("seller-1", "SKU-DUP")).thenReturn(true);

        DuplicateResourceException ex = assertThrows(
                DuplicateResourceException.class,
                () -> productService.createProduct("user-1", request)
        );

        assertTrue(ex.getMessage().contains("SKU-DUP"));
        verify(productRepository, never()).save(any());
    }

    @Test
    void approveProduct_isTransactionalAndWritesOutboxEvent() throws NoSuchMethodException {
        Method method = ProductService.class.getMethod("approveProduct", String.class, String.class);
        assertNotNull(method.getAnnotation(Transactional.class));

        Product submitted = new Product();
        submitted.setId("prod-1");
        submitted.setSellerId("seller-1");
        submitted.setName("Mechanical Keyboard");
        submitted.setStatus(ProductStatus.SUBMITTED);

        when(productRepository.findById("prod-1")).thenReturn(Optional.of(submitted));
        when(productRepository.save(any(Product.class))).thenAnswer(inv -> inv.getArgument(0));

        ProductResponse response = productService.approveProduct("prod-1", "admin-1");

        assertEquals(ProductStatus.APPROVED, response.status());
        verify(productRepository).save(submitted);
        verify(outboxService).saveEvent(
                any(String.class),
                eq("product.events"),
                eq("prod-1"),
                eq("PRODUCT_STATUS_CHANGED"),
                any(ProductStatusChangedEvent.class)
        );
    }

    @Test
    void approveProduct_whenOutboxSaveFails_propagatesExceptionForRollback() {
        Product submitted = new Product();
        submitted.setId("prod-1");
        submitted.setSellerId("seller-1");
        submitted.setName("Mechanical Keyboard");
        submitted.setStatus(ProductStatus.SUBMITTED);

        when(productRepository.findById("prod-1")).thenReturn(Optional.of(submitted));
        when(productRepository.save(any(Product.class))).thenAnswer(inv -> inv.getArgument(0));
        doThrow(new RuntimeException("Outbox write failed"))
                .when(outboxService).saveEvent(any(), any(), any(), any(), any());

        assertThrows(RuntimeException.class, () -> productService.approveProduct("prod-1", "admin-1"));
    }
}
