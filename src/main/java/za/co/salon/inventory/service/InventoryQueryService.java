package za.co.salon.inventory.service;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import za.co.salon.catalogue.entity.Product;
import za.co.salon.catalogue.repository.ProductRepository;
import za.co.salon.inventory.dto.InventoryBalanceResponse;
import za.co.salon.inventory.dto.MovementResponse;
import za.co.salon.inventory.entity.InventoryMovement;
import za.co.salon.inventory.entity.ProductStockBalance;
import za.co.salon.inventory.repository.InventoryMovementRepository;
import za.co.salon.inventory.repository.ProductStockBalanceRepository;
import za.co.salon.shared.security.BusinessContext;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Inventory read paths. Product pages are loaded once and their balance rows are
 * batch-fetched in one query (blueprint rule 15) - never a repository call per row.
 */
@Service
public class InventoryQueryService {

    private final ProductStockBalanceRepository balanceRepository;
    private final InventoryMovementRepository movementRepository;
    private final ProductRepository productRepository;
    private final BusinessContext businessContext;

    public InventoryQueryService(ProductStockBalanceRepository balanceRepository,
                                 InventoryMovementRepository movementRepository,
                                 ProductRepository productRepository,
                                 BusinessContext businessContext) {
        this.balanceRepository = balanceRepository;
        this.movementRepository = movementRepository;
        this.productRepository = productRepository;
        this.businessContext = businessContext;
    }

    /**
     * Stock visibility is limited to tracked products. Every product owns a
     * balance row for locking reasons, but non-tracked rows are not operational
     * inventory and would only add misleading zero rows to this page.
     */
    @Transactional(readOnly = true)
    public Page<InventoryBalanceResponse> listBalances(Pageable pageable) {
        Long businessId = businessContext.getBusinessId();
        Page<Product> productPage = productRepository
                .findAllByBusinessIdAndTrackInventoryTrue(businessId, pageable);

        List<Long> productIds = new ArrayList<>();
        for (Product product : productPage.getContent()) {
            productIds.add(product.getId());
        }

        Map<Long, ProductStockBalance> balancesByProductId = new HashMap<>();
        Set<Long> productIdsWithMovements = new HashSet<>();
        if (!productIds.isEmpty()) {
            List<ProductStockBalance> balances = balanceRepository
                    .findAllByBusinessIdAndProductIdIn(businessId, productIds);
            for (ProductStockBalance balance : balances) {
                balancesByProductId.put(balance.getProductId(), balance);
            }
            for (Long productId : movementRepository.findProductIdsWithMovements(businessId, productIds)) {
                productIdsWithMovements.add(productId);
            }
        }

        List<InventoryBalanceResponse> responses = new ArrayList<>();
        for (Product product : productPage.getContent()) {
            ProductStockBalance balance = balancesByProductId.get(product.getId());
            BigDecimal quantityOnHand = balance == null ? BigDecimal.ZERO : balance.getQuantityOnHand();
            BigDecimal averageUnitCost = balance == null ? BigDecimal.ZERO : balance.getAverageUnitCost();

            InventoryBalanceResponse response = new InventoryBalanceResponse();
            response.setProductId(product.getId());
            response.setProductName(product.getName());
            response.setQuantityOnHand(quantityOnHand);
            response.setAverageUnitCost(averageUnitCost);
            response.setStockValue(quantityOnHand.multiply(averageUnitCost).setScale(4, RoundingMode.HALF_UP));
            response.setReorderLevel(product.getReorderLevel());
            response.setActive(product.isActive());
            response.setLowStock(product.getReorderLevel().compareTo(BigDecimal.ZERO) > 0
                    && quantityOnHand.compareTo(product.getReorderLevel()) <= 0);
            response.setOpeningBalanceEligible(quantityOnHand.compareTo(BigDecimal.ZERO) == 0
                    && !productIdsWithMovements.contains(product.getId()));
            responses.add(response);
        }
        return new PageImpl<>(responses, pageable, productPage.getTotalElements());
    }

    @Transactional(readOnly = true)
    public Page<MovementResponse> movementsForProduct(Long productId, Pageable pageable) {
        Long businessId = businessContext.getBusinessId();
        productRepository.findByIdAndBusinessId(productId, businessId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Product not found"));
        Page<InventoryMovement> movementPage = movementRepository
                .findAllByBusinessIdAndProductId(businessId, productId, pageable);
        List<MovementResponse> responses = new ArrayList<>();
        for (InventoryMovement movement : movementPage.getContent()) {
            responses.add(toMovementResponse(movement));
        }
        return new PageImpl<>(responses, pageable, movementPage.getTotalElements());
    }

    private MovementResponse toMovementResponse(InventoryMovement movement) {
        MovementResponse response = new MovementResponse();
        response.setId(movement.getId());
        response.setProductId(movement.getProductId());
        response.setMovementType(movement.getMovementType().name());
        response.setQuantityChange(movement.getQuantityChange());
        response.setUnitCost(movement.getUnitCost());
        response.setReferenceType(movement.getReferenceType());
        response.setReferenceId(movement.getReferenceId());
        response.setNote(movement.getNote());
        response.setCreatedAt(movement.getCreatedAt());
        return response;
    }
}
