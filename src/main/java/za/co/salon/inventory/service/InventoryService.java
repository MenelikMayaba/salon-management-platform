package za.co.salon.inventory.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import za.co.salon.catalogue.entity.Product;
import za.co.salon.catalogue.repository.ProductRepository;
import za.co.salon.finance.posting.JournalPostingService;
import za.co.salon.finance.posting.LineSpec;
import za.co.salon.inventory.entity.InventoryMovement;
import za.co.salon.inventory.entity.ProductStockBalance;
import za.co.salon.inventory.repository.InventoryMovementRepository;
import za.co.salon.inventory.repository.ProductStockBalanceRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Stock movements. Sale deduction runs inside the caller's transaction (the
 * sale completion): balances are locked FOR UPDATE in sorted product-id order
 * FIRST and validated in full BEFORE anything is written - a validation failure
 * must leave the transaction untouched, not merely rolled back after the fact.
 */
@Service
public class InventoryService {

    private final ProductStockBalanceRepository balanceRepository;
    private final za.co.salon.audit.AuditService auditService;
    private final InventoryMovementRepository movementRepository;
    private final ProductRepository productRepository;
    private final JournalPostingService postingService;

    public InventoryService(ProductStockBalanceRepository balanceRepository,
                            InventoryMovementRepository movementRepository,
                            za.co.salon.audit.AuditService auditService,
                            ProductRepository productRepository,
                            JournalPostingService postingService) {
        this.balanceRepository = balanceRepository;
        this.auditService = auditService;
        this.movementRepository = movementRepository;
        this.productRepository = productRepository;
        this.postingService = postingService;
    }

    /**
     * Records the one-time opening stock position for a tracked product. The
     * balance row is locked before the eligibility checks so concurrent opening
     * attempts serialize. Eligibility is deliberately strict: zero current stock
     * and no prior movements. Later corrections must use a differently designed
     * adjustment workflow, never a second opening balance.
     */
    @Transactional(propagation = Propagation.REQUIRED)
    public void recordOpeningBalance(Long businessId, Long productId, BigDecimal quantity,
                                     BigDecimal unitCost, Long createdByUserId) {
        Optional<Product> foundProduct = productRepository.findByIdAndBusinessId(productId, businessId);
        if (foundProduct.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Product not found");
        }
        Product product = foundProduct.get();
        if (!product.isTrackInventory()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Opening stock can only be recorded for inventory-tracked products");
        }
        if (quantity == null || quantity.compareTo(BigDecimal.ZERO) <= 0) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Opening quantity must be greater than zero");
        }
        if (unitCost == null || unitCost.compareTo(BigDecimal.ZERO) <= 0) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Opening unit cost must be greater than zero");
        }

        ProductStockBalance balance = balanceRepository.findForUpdate(businessId, productId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "No stock balance row for product " + productId));
        if (balance.getQuantityOnHand().compareTo(BigDecimal.ZERO) != 0) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Opening stock can only be recorded while quantity on hand is zero");
        }
        if (movementRepository.existsByBusinessIdAndProductId(businessId, productId)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Opening stock cannot be recorded after inventory movements exist");
        }

        BigDecimal normalizedQuantity = quantity.setScale(4, RoundingMode.HALF_UP);
        BigDecimal normalizedUnitCost = unitCost.setScale(4, RoundingMode.HALF_UP);
        balance.setQuantityOnHand(normalizedQuantity);
        balance.setAverageUnitCost(normalizedUnitCost);
        balanceRepository.save(balance);

        InventoryMovement movement = new InventoryMovement();
        movement.setBusinessId(businessId);
        movement.setProductId(productId);
        movement.setMovementType(InventoryMovement.MovementType.OPENING_BALANCE);
        movement.setQuantityChange(normalizedQuantity);
        movement.setUnitCost(normalizedUnitCost);
        movement.setReferenceType("PRODUCT");
        movement.setReferenceId(productId);
        movement.setNote("Opening stock");
        movement.setCreatedBy(createdByUserId);
        movementRepository.save(movement);

        BigDecimal openingValue = normalizedQuantity.multiply(normalizedUnitCost).setScale(4, RoundingMode.HALF_UP);
        List<LineSpec> lines = new ArrayList<>();
        lines.add(new LineSpec("1200", openingValue, BigDecimal.ZERO, "Opening inventory"));
        lines.add(new LineSpec("3000", BigDecimal.ZERO, openingValue, "Opening inventory contribution"));
        postingService.post(businessId, "PRODUCT_OPENING_BALANCE", productId, Instant.now(),
                "Opening stock for product " + productId, lines, createdByUserId);
    }

    /**
     * Manual adjustment: found stock, damage, opening corrections. The average
     * cost never changes - stock moves at the current average. Negative results
     * are rejected: the REJECT negative-stock policy is the default (section 12).
     */
    @Transactional(propagation = Propagation.REQUIRED)
    public void recordAdjustment(Long businessId, Long productId, BigDecimal quantityChange,
                                 InventoryMovement.MovementType movementType, String reason, Long createdByUserId) {
        if (movementType != InventoryMovement.MovementType.STOCK_ADJUSTMENT
                && movementType != InventoryMovement.MovementType.DAMAGE) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Adjustments must be STOCK_ADJUSTMENT or DAMAGE, not " + movementType);
        }
        ProductStockBalance balance = balanceRepository.findForUpdate(businessId, productId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "No stock balance row for product " + productId));
        BigDecimal newQuantity = balance.getQuantityOnHand().add(quantityChange);
        if (newQuantity.compareTo(BigDecimal.ZERO) < 0) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Adjustment would drive stock negative: on hand " + balance.getQuantityOnHand()
                            + ", change " + quantityChange);
        }
        balance.setQuantityOnHand(newQuantity);
        balanceRepository.save(balance);

        InventoryMovement movement = new InventoryMovement();
        movement.setBusinessId(businessId);
        movement.setProductId(productId);
        movement.setMovementType(movementType);
        movement.setQuantityChange(quantityChange);
        movement.setUnitCost(balance.getAverageUnitCost());
        movement.setReferenceType("ADJUSTMENT");
        movement.setNote(reason);
        movement.setCreatedBy(createdByUserId);
        movementRepository.save(movement);
        auditService.log(businessId, "STOCK_ADJUSTED", "PRODUCT", productId, null,
                java.util.Map.of("quantityChange", quantityChange.toPlainString(), "type", movementType.name()));
    }

    /**
     * Blueprint 3.6/8.2 weighted-average-cost receipt: lock the balance row
     * FOR UPDATE, then newAvg = (qty x avg + received x unitCost) / newQty.
     * The lock is the feature - without it two concurrent receipts calculate
     * from the same old balance and one update is silently lost. Division is
     * explicit scale-4 HALF_UP because non-terminating decimals throw.
     *
     * The balance row must exist (created at product creation); a missing row
     * means data predating that invariant, and we reject loudly instead of
     * locking a gap.
     */
    @Transactional(propagation = Propagation.REQUIRED)
    public void recordReceipt(Long businessId, za.co.salon.inventory.entity.PurchaseItem item, Long createdByUserId) {
        ProductStockBalance balance = balanceRepository.findForUpdate(businessId, item.getProductId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "No stock balance row for product " + item.getProductId()
                                + " - product predates the create-at-creation invariant"));

        BigDecimal oldQuantity = balance.getQuantityOnHand();
        BigDecimal received = item.getQuantity();
        BigDecimal newQuantity = oldQuantity.add(received);
        BigDecimal newAverage;
        if (newQuantity.compareTo(BigDecimal.ZERO) == 0) {
            newAverage = BigDecimal.ZERO;
        } else {
            BigDecimal oldValue = oldQuantity.multiply(balance.getAverageUnitCost());
            BigDecimal receivedValue = received.multiply(item.getUnitCost());
            newAverage = oldValue.add(receivedValue).divide(newQuantity, 4, RoundingMode.HALF_UP);
        }
        balance.setQuantityOnHand(newQuantity);
        balance.setAverageUnitCost(newAverage);
        balanceRepository.save(balance);

        InventoryMovement movement = new InventoryMovement();
        movement.setBusinessId(businessId);
        movement.setProductId(item.getProductId());
        movement.setMovementType(InventoryMovement.MovementType.PURCHASE_RECEIPT);
        movement.setQuantityChange(received);
        movement.setUnitCost(item.getUnitCost());
        movement.setReferenceType("PURCHASE");
        movement.setReferenceId(item.getPurchaseId());
        movement.setCreatedBy(createdByUserId);
        movementRepository.save(movement);
    }

    /**
     * Deducts sold quantities and writes movement audit rows. quantitiesByProductId
     * must already be sorted by product id - deterministic lock order is the
     * deadlock mitigation for concurrent completions.
     *
     * @return cost per product (qty x average unit cost) for the COGS posting
     */
    @Transactional(propagation = Propagation.REQUIRED)
    /**
     * Customer return on refund (phase 9, section-12 restock decision): stock comes
     * back at the cost it left at, folded into the weighted average exactly like a
     * receipt - because mathematically that is what it is. Writes the CUSTOMER_RETURN
     * movement and returns the unit cost used so the caller can reverse COGS exactly.
     */
    public BigDecimal recordCustomerReturn(Long businessId, Long saleId, Long productId,
                                           BigDecimal quantity, BigDecimal unitCost, Long createdByUserId) {
        ProductStockBalance balance = balanceRepository.findForUpdate(businessId, productId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "No stock balance for product " + productId));
        BigDecimal oldQty = balance.getQuantityOnHand();
        BigDecimal oldAvg = balance.getAverageUnitCost();
        BigDecimal newQty = oldQty.add(quantity);
        BigDecimal newAvg = oldQty.multiply(oldAvg)
                .add(quantity.multiply(unitCost))
                .divide(newQty, 4, java.math.RoundingMode.HALF_UP);
        balance.setQuantityOnHand(newQty);
        balance.setAverageUnitCost(newAvg);
        balanceRepository.save(balance);

        InventoryMovement movement = new InventoryMovement();
        movement.setBusinessId(businessId);
        movement.setProductId(productId);
        movement.setMovementType(InventoryMovement.MovementType.CUSTOMER_RETURN);
        movement.setQuantityChange(quantity);
        movement.setUnitCost(unitCost);
        movement.setReferenceType("CUSTOMER_RETURN");
        movement.setReferenceId(saleId);
        movement.setCreatedBy(createdByUserId);
        movementRepository.save(movement);
        return unitCost;
    }

    public Map<Long, BigDecimal> recordSaleMovements(Long businessId, Long saleId,
                                                     Map<Long, BigDecimal> quantitiesByProductId,
                                                     Long createdByUserId) {
        // Pass 1: lock every affected balance in sorted order and validate in full.
        Map<Long, ProductStockBalance> balances = new HashMap<>();
        for (Map.Entry<Long, BigDecimal> entry : quantitiesByProductId.entrySet()) {
            Long productId = entry.getKey();
            BigDecimal required = entry.getValue();
            Optional<ProductStockBalance> locked = balanceRepository.findForUpdate(businessId, productId);
            BigDecimal onHand = locked.map(ProductStockBalance::getQuantityOnHand).orElse(BigDecimal.ZERO);
            if (onHand.compareTo(required) < 0) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "Insufficient stock for product " + productId
                                + ": required " + required + ", on hand " + onHand);
            }
            if (locked.isPresent()) {
                balances.put(productId, locked.get());
            }
        }

        // Pass 2: apply deductions and write the audit trail.
        Map<Long, BigDecimal> costByProduct = new HashMap<>();
        for (Map.Entry<Long, BigDecimal> entry : quantitiesByProductId.entrySet()) {
            Long productId = entry.getKey();
            BigDecimal quantity = entry.getValue();
            ProductStockBalance balance = balances.get(productId);
            BigDecimal unitCost = balance == null ? BigDecimal.ZERO : balance.getAverageUnitCost();

            if (balance != null) {
                balance.setQuantityOnHand(balance.getQuantityOnHand().subtract(quantity));
                balanceRepository.save(balance);
            }

            InventoryMovement movement = new InventoryMovement();
            movement.setBusinessId(businessId);
            movement.setProductId(productId);
            movement.setMovementType(InventoryMovement.MovementType.SALE);
            movement.setQuantityChange(quantity.negate());
            movement.setUnitCost(unitCost);
            movement.setReferenceType("SALE");
            movement.setReferenceId(saleId);
            movement.setCreatedBy(createdByUserId);
            movementRepository.save(movement);

            costByProduct.put(productId, quantity.multiply(unitCost).setScale(4, RoundingMode.HALF_UP));
        }
        return costByProduct;
    }
}
