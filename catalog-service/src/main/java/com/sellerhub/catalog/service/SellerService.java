package com.sellerhub.catalog.service;

import com.sellerhub.catalog.dto.CreateSellerRequest;
import com.sellerhub.catalog.dto.SellerResponse;
import com.sellerhub.catalog.entity.Seller;
import com.sellerhub.catalog.entity.SellerStatus;
import com.sellerhub.catalog.event.OutboxService;
import com.sellerhub.catalog.event.SellerApprovedEvent;
import com.sellerhub.catalog.exception.BusinessRuleException;
import com.sellerhub.catalog.exception.DuplicateResourceException;
import com.sellerhub.catalog.exception.ResourceNotFoundException;
import com.sellerhub.catalog.repository.SellerRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

@Service
public class SellerService {

    private static final String SELLER_EVENTS_TOPIC = "seller.events";

    private final SellerRepository sellerRepository;
    private final OutboxService outboxService;

    public SellerService(SellerRepository sellerRepository, OutboxService outboxService) {
        this.sellerRepository = sellerRepository;
        this.outboxService = outboxService;
    }

    public SellerResponse createSeller(String userId, CreateSellerRequest request) {
        if (sellerRepository.existsByUserId(userId)) {
            throw new DuplicateResourceException("Seller profile already exists for user: " + userId);
        }

        Seller seller = new Seller();
        seller.setUserId(userId);
        seller.setBusinessName(request.businessName());
        seller.setDescription(request.description());
        seller.setContactEmail(request.contactEmail());
        seller.setStatus(SellerStatus.PENDING);

        return SellerResponse.from(sellerRepository.save(seller));
    }

    public SellerResponse getMySellerProfile(String userId) {
        return SellerResponse.from(getSellerEntityByUserId(userId));
    }

    public Seller getSellerEntityByUserId(String userId) {
        return sellerRepository.findByUserId(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Seller profile not found for user: " + userId));
    }

    public Page<SellerResponse> listSellers(SellerStatus status, Pageable pageable) {
        Page<Seller> page = (status != null)
                ? sellerRepository.findByStatus(status, pageable)
                : sellerRepository.findAll(pageable);
        return page.map(SellerResponse::from);
    }

    public SellerResponse getSellerById(String id) {
        Seller seller = findSellerOrThrow(id);
        return SellerResponse.from(seller);
    }

    @Transactional
    public SellerResponse approveSeller(String id, String adminUserId) {
        Seller seller = findSellerOrThrow(id);
        if (seller.getStatus() != SellerStatus.PENDING) {
            throw new BusinessRuleException("Only PENDING sellers can be approved. Current status: " + seller.getStatus());
        }
        Instant now = Instant.now();
        seller.setStatus(SellerStatus.APPROVED);
        seller.setRejectionReason(null);
        seller.setReviewedBy(adminUserId);
        seller.setReviewedAt(now);
        Seller saved = sellerRepository.save(seller);

        String eventId = UUID.randomUUID().toString();
        SellerApprovedEvent payload = new SellerApprovedEvent(
                eventId,
                "SELLER_APPROVED",
                "1.0",
                now,
                saved.getId(),
                saved.getUserId(),
                saved.getBusinessName(),
                saved.getContactEmail(),
                adminUserId
        );
        outboxService.saveEvent(eventId, SELLER_EVENTS_TOPIC, saved.getId(), "SELLER_APPROVED", payload);

        return SellerResponse.from(saved);
    }

    public SellerResponse rejectSeller(String id, String adminUserId, String reason) {
        Seller seller = findSellerOrThrow(id);
        if (seller.getStatus() != SellerStatus.PENDING) {
            throw new BusinessRuleException("Only PENDING sellers can be rejected. Current status: " + seller.getStatus());
        }
        seller.setStatus(SellerStatus.REJECTED);
        seller.setRejectionReason(reason);
        seller.setReviewedBy(adminUserId);
        seller.setReviewedAt(Instant.now());
        return SellerResponse.from(sellerRepository.save(seller));
    }

    private Seller findSellerOrThrow(String id) {
        return sellerRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Seller not found: " + id));
    }
}
