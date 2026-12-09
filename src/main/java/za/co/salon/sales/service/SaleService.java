package za.co.salon.sales.service;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import za.co.salon.catalogue.entity.Customer;
import za.co.salon.catalogue.entity.Employee;
import za.co.salon.catalogue.entity.Product;
import za.co.salon.business.entity.Business;
import za.co.salon.catalogue.entity.TaxCode;
import za.co.salon.catalogue.repository.CustomerRepository;
import za.co.salon.catalogue.repository.EmployeeRepository;
import za.co.salon.catalogue.repository.ProductRepository;
import za.co.salon.catalogue.repository.ServiceRepository;
import za.co.salon.catalogue.repository.TaxCodeRepository;
import org.springframework.dao.DataIntegrityViolationException;
import za.co.salon.sales.dto.DraftSaleRequest;
import za.co.salon.sales.dto.PaymentRequest;
import za.co.salon.sales.dto.PaymentResponse;
import za.co.salon.sales.dto.SaleItemRequest;
import za.co.salon.sales.dto.SaleItemResponse;
import za.co.salon.sales.dto.SaleResponse;
import za.co.salon.sales.entity.Payment;
import za.co.salon.sales.entity.Sale;
import za.co.salon.sales.entity.SaleItem;
import za.co.salon.sales.repository.PaymentRepository;
import za.co.salon.sales.repository.SaleItemRepository;
import za.co.salon.sales.repository.SaleRepository;
import za.co.salon.shared.security.BusinessAuthorizationService;
import za.co.salon.shared.security.BusinessContext;
import za.co.salon.business.repository.BusinessRepository;
import za.co.salon.finance.accounting.SequenceNumberService;
import za.co.salon.finance.entity.JournalEntry;
import za.co.salon.finance.entity.JournalEntryLine;
import za.co.salon.finance.repository.AccountRepository;
import za.co.salon.finance.repository.JournalEntryLineRepository;
import za.co.salon.finance.repository.JournalEntryRepository;
import za.co.salon.finance.posting.JournalPostingService;
import za.co.salon.finance.posting.LineSpec;
import za.co.salon.audit.AuditService;
import za.co.salon.inventory.entity.InventoryMovement;
import za.co.salon.inventory.repository.InventoryMovementRepository;
import za.co.salon.inventory.service.InventoryService;
import za.co.salon.employee.service.CommissionLifecycleService;
import za.co.salon.sales.spi.CommissionService;
import za.co.salon.sales.dto.RefundHistoryResponse;
import za.co.salon.sales.dto.RefundRequest;
import za.co.salon.sales.dto.RefundResponse;
import za.co.salon.sales.entity.Refund;
import za.co.salon.sales.repository.RefundRepository;
import za.co.salon.shared.security.SecurityUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * Sales lifecycle. Draft creation snapshots every catalogue value - description,
 * price, tax - so a receipt never changes when the catalogue does. Totals use
 * scale-4 HALF_UP at every aggregation boundary (blueprint rule 1: no doubles).
 *
 * Pricing decision (open §12 question, documented per phase doc): catalogue
 * prices are TAX-EXCLUSIVE; tax is added on top at the line level.
 */
@Service
public class SaleService {

    private static final int MONEY_SCALE = 4;

    private final SaleRepository saleRepository;
    private final SaleItemRepository saleItemRepository;
    private final PaymentRepository paymentRepository;
    private final SequenceNumberService sequenceNumberService;
    private final JournalPostingService postingService;
    private final InventoryService inventoryService;
    private final InventoryMovementRepository inventoryMovementRepository;
    private final AuditService auditService;
    private final CommissionService commissionService;
    private final CommissionLifecycleService commissionLifecycleService;
    private final RefundRepository refundRepository;
    private final JournalEntryRepository journalEntryRepository;
    private final JournalEntryLineRepository journalEntryLineRepository;
    private final AccountRepository accountRepository;
    private final BusinessRepository businessRepository;
    private final ServiceRepository serviceRepository;
    private final ProductRepository productRepository;
    private final CustomerRepository customerRepository;
    private final EmployeeRepository employeeRepository;
    private final TaxCodeRepository taxCodeRepository;
    private final BusinessAuthorizationService authz;
    private final BusinessContext businessContext;

    public SaleService(SaleRepository saleRepository,
                       SaleItemRepository saleItemRepository,
                       PaymentRepository paymentRepository,
                       SequenceNumberService sequenceNumberService,
                       JournalPostingService postingService,
                       InventoryService inventoryService,
                       InventoryMovementRepository inventoryMovementRepository,
                       AuditService auditService,
                       CommissionService commissionService,
                       CommissionLifecycleService commissionLifecycleService,
                       RefundRepository refundRepository,
                       JournalEntryRepository journalEntryRepository,
                       JournalEntryLineRepository journalEntryLineRepository,
                       AccountRepository accountRepository,
                       BusinessRepository businessRepository,
                       ServiceRepository serviceRepository,
                       ProductRepository productRepository,
                       CustomerRepository customerRepository,
                       EmployeeRepository employeeRepository,
                       TaxCodeRepository taxCodeRepository,
                       BusinessAuthorizationService authz,
                       BusinessContext businessContext) {
        this.saleRepository = saleRepository;
        this.saleItemRepository = saleItemRepository;
        this.paymentRepository = paymentRepository;
        this.sequenceNumberService = sequenceNumberService;
        this.postingService = postingService;
        this.inventoryService = inventoryService;
        this.inventoryMovementRepository = inventoryMovementRepository;
        this.auditService = auditService;
        this.commissionService = commissionService;
        this.commissionLifecycleService = commissionLifecycleService;
        this.refundRepository = refundRepository;
        this.journalEntryRepository = journalEntryRepository;
        this.journalEntryLineRepository = journalEntryLineRepository;
        this.accountRepository = accountRepository;
        this.businessRepository = businessRepository;
        this.serviceRepository = serviceRepository;
        this.productRepository = productRepository;
        this.customerRepository = customerRepository;
        this.employeeRepository = employeeRepository;
        this.taxCodeRepository = taxCodeRepository;
        this.authz = authz;
        this.businessContext = businessContext;
    }

    @Transactional
    public SaleResponse createDraft(DraftSaleRequest request) {
        Long businessId = businessContext.getBusinessId();
        Sale sale = new Sale();
        sale.setBusinessId(businessId);
        validateCustomer(businessId, request.getCustomerId());
        sale.setCustomerId(request.getCustomerId());
        sale.setCreatedBy(SecurityUtils.currentUserId());

        BigDecimal subtotal = BigDecimal.ZERO;
        BigDecimal discountTotal = BigDecimal.ZERO;
        BigDecimal taxTotal = BigDecimal.ZERO;
        List<SaleItem> items = new ArrayList<>();
        for (SaleItemRequest itemRequest : request.getItems()) {
            SaleItem item = buildItem(businessId, itemRequest);
            items.add(item);
            BigDecimal gross = item.getQuantity().multiply(item.getUnitPrice());
            subtotal = subtotal.add(gross);
            discountTotal = discountTotal.add(item.getDiscountAmount());
            taxTotal = taxTotal.add(item.getTaxAmount());
        }

        sale.setSubtotal(scale(subtotal));
        sale.setDiscountAmount(scale(discountTotal));
        sale.setTaxAmount(scale(taxTotal));
        sale.setTotalAmount(scale(subtotal.subtract(discountTotal)));
        saleRepository.save(sale);

        for (SaleItem item : items) {
            item.setSaleId(sale.getId());
            saleItemRepository.save(item);
        }
        return toDetailResponse(sale, items, new ArrayList<>(), new ArrayList<>());
    }


    /**
     * Records a payment against a sale. Payments on a DRAFT are stored but only
     * become ledger-visible inside complete() - posting stays atomic with the
     * sale (documented decision per phase doc).
     *
     * Idempotency: the unique (business, idempotency_key) constraint is the
     * backstop; the pre-check is the fast path. A retried request returns the
     * original payment - a customer is never double-charged by a network retry.
     * All methods settle as SUCCESS immediately in this phase - there is no
     * payment gateway integration yet.
     */
    @Transactional
    public PaymentResponse addPayment(Long saleId, PaymentRequest request) {
        Long businessId = businessContext.getBusinessId();
        java.util.Optional<Payment> existing =
                paymentRepository.findByBusinessIdAndIdempotencyKey(businessId, request.getIdempotencyKey());
        if (existing.isPresent()) {
            return toPaymentResponse(existing.get());
        }

        Sale sale = loadOwned(saleId);
        if (sale.getStatus() == Sale.Status.VOIDED || sale.getStatus() == Sale.Status.REFUNDED) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Cannot take payment on a " + sale.getStatus() + " sale");
        }
        BigDecimal paidSoFar = sumSuccessfulPayments(paymentRepository.findAllBySaleId(saleId));
        BigDecimal outstanding = sale.getTotalAmount().subtract(paidSoFar);
        if (request.getAmount().compareTo(outstanding) > 0) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Payment " + request.getAmount() + " exceeds outstanding balance " + outstanding);
        }

        Payment payment = new Payment();
        payment.setBusinessId(businessId);
        payment.setSaleId(sale.getId());
        Payment.Method paymentMethod = parsePaymentMethod(request.getPaymentMethod());
        payment.setPaymentMethod(paymentMethod);
        payment.setAmount(request.getAmount());
        applyTenderedAmount(payment, paymentMethod, request.getAmountTendered());
        payment.setReferenceNumber(request.getReferenceNumber());
        payment.setIdempotencyKey(request.getIdempotencyKey());
        payment.setStatus(Payment.Status.SUCCESS);
        payment.setReceivedAt(java.time.Instant.now());
        try {
            return toPaymentResponse(paymentRepository.saveAndFlush(payment));
        } catch (DataIntegrityViolationException duplicateKey) {
            // Lost the race against a concurrent request with the same key -
            // the winner's row is the correct response for both.
            return paymentRepository.findByBusinessIdAndIdempotencyKey(businessId, request.getIdempotencyKey())
                    .map(this::toPaymentResponse)
                    .orElseThrow(() -> duplicateKey);
        }
    }

    /**
     * Amount tendered is evidence about the cash exchange, while amount is the
     * amount applied to the sale. Change is always computed server-side; clients
     * never submit change directly. Exact-payment omission remains backward compatible.
     */
    private void applyTenderedAmount(Payment payment, Payment.Method paymentMethod, BigDecimal requestedTendered) {
        BigDecimal amount = payment.getAmount();
        BigDecimal tendered = requestedTendered == null ? amount : requestedTendered;
        if (paymentMethod == Payment.Method.CASH && tendered.compareTo(amount) < 0) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Cash tendered cannot be less than the payment amount");
        }
        if (paymentMethod != Payment.Method.CASH && tendered.compareTo(amount) != 0) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Non-cash tendered amount must equal the payment amount");
        }
        payment.setAmountTendered(scale(tendered));
        payment.setChangeAmount(scale(tendered.subtract(amount)));
    }

    private Payment.Method parsePaymentMethod(String value) {
        try {
            return Payment.Method.valueOf(value.toUpperCase());
        } catch (IllegalArgumentException | NullPointerException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Unknown payment method: " + value + " (valid: CASH, CARD, EFT, OTHER)");
        }
    }

    private PaymentResponse toPaymentResponse(Payment payment) {
        PaymentResponse response = new PaymentResponse();
        response.setId(payment.getId());
        response.setPaymentMethod(payment.getPaymentMethod().name());
        response.setAmount(payment.getAmount());
        response.setAmountTendered(payment.getAmountTendered());
        response.setChangeAmount(payment.getChangeAmount());
        response.setStatus(payment.getStatus().name());
        response.setReferenceNumber(payment.getReferenceNumber());
        response.setIdempotencyKey(payment.getIdempotencyKey());
        response.setReceivedAt(payment.getReceivedAt());
        return response;
    }

    /**
     * The blueprint 8.1 workflow - the single biggest transaction in the system.
     * Counter allocation, sale completion, stock deduction, movement audit,
     * commission accrual and three journal entries commit or roll back TOGETHER.
     *
     * Ordering contract: everything is validated before the first write, so a
     * validation failure leaves the transaction untouched. Stock balances lock
     * in sorted product-id order (deadlock mitigation). The sale number is
     * consumed inside this transaction - an abort returns it to the pool.
     */
    @Transactional
    public SaleResponse complete(Long saleId) {
        Long businessId = businessContext.getBusinessId();
        Sale sale = loadOwnedForUpdate(saleId);
        if (sale.getStatus() == Sale.Status.COMPLETED) {
            return toDetailResponse(sale,
                    saleItemRepository.findAllBySaleId(saleId),
                    paymentRepository.findAllBySaleIdOrderByReceivedAtAsc(saleId),
                    refundRepository.findAllBySaleIdOrderByRefundedAtAsc(saleId));
        }
        if (sale.getStatus() != Sale.Status.DRAFT) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Only a DRAFT sale can be completed; this sale is " + sale.getStatus());
        }
        List<SaleItem> items = saleItemRepository.findAllBySaleId(saleId);
        if (items.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Cannot complete a sale with no items");
        }

        // Product quantities grouped in sorted product-id order - deterministic
        // lock ordering for concurrent completions. Products with
        // track_inventory=false never deduct and never error for missing stock
        // (blueprint 3.3) - they are excluded here, before any locking happens.
        java.util.TreeMap<Long, BigDecimal> quantitiesByProduct = new java.util.TreeMap<>();
        java.util.Set<Long> productIds = new java.util.HashSet<>();
        for (SaleItem item : items) {
            if (item.getItemType() == SaleItem.ItemType.PRODUCT) {
                productIds.add(item.getProductId());
            }
        }
        java.util.Map<Long, Boolean> trackingByProduct = new java.util.HashMap<>();
        for (za.co.salon.catalogue.entity.Product product : productRepository.findAllById(productIds)) {
            trackingByProduct.put(product.getId(), product.isTrackInventory());
        }
        for (SaleItem item : items) {
            if (item.getItemType() == SaleItem.ItemType.PRODUCT
                    && Boolean.TRUE.equals(trackingByProduct.get(item.getProductId()))) {
                quantitiesByProduct.merge(item.getProductId(), item.getQuantity(), BigDecimal::add);
            }
        }

        // WRITE PHASE - nothing above this line mutates anything.
        long saleNumber = sequenceNumberService.next(businessId, "sale");
        sale.setSaleNumber(String.valueOf(saleNumber));
        sale.setStatus(Sale.Status.COMPLETED);
        java.time.Instant completionInstant = java.time.Instant.now();
        sale.setCompletedAt(completionInstant);
        saleRepository.save(sale);
        java.util.Map<String, Object> completionValues = new java.util.HashMap<>();
        completionValues.put("saleNumber", sale.getSaleNumber());
        completionValues.put("totalAmount", sale.getTotalAmount().toPlainString());
        completionValues.put("status", sale.getStatus().name());
        auditService.log(sale.getBusinessId(), "SALE_COMPLETED", "SALE", sale.getId(), null, completionValues);

        java.util.Map<Long, BigDecimal> costByProduct = inventoryService.recordSaleMovements(
                businessId, saleId, quantitiesByProduct, sale.getCreatedBy());
        commissionService.recordFromSale(sale, items);

        postRecognitionEntry(sale, items, completionInstant);
        postCollectionEntry(sale, completionInstant);
        postCogsEntry(sale, costByProduct, completionInstant);
        return toDetailResponse(sale, items,
                paymentRepository.findAllBySaleIdOrderByReceivedAtAsc(saleId),
                refundRepository.findAllBySaleIdOrderByRefundedAtAsc(saleId));
    }

    /**
     * Voids a draft sale - the only sale status allowed to be discarded.
     * A completed sale is immutable financial history; refund is its only
     * correction path.
     */
    @Transactional
    public SaleResponse voidSale(Long saleId) {
        Sale sale = loadOwnedForUpdate(saleId);
        if (sale.getStatus() != Sale.Status.DRAFT) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Only a DRAFT sale can be voided; this sale is " + sale.getStatus());
        }
        sale.setStatus(Sale.Status.VOIDED);
        saleRepository.save(sale);
        return toDetailResponse(sale, saleItemRepository.findAllBySaleId(saleId),
                paymentRepository.findAllBySaleIdOrderByReceivedAtAsc(saleId),
                refundRepository.findAllBySaleIdOrderByRefundedAtAsc(saleId));
    }

    /**
     * Refunds money against a completed sale and reverses the accounting -
     * never silent money movement. Full refund: the recognition entry is
     * reversed wholesale, which is why reversal is all-or-nothing by design.
     * Partial refund: a proportional contra-entry against each revenue stream
     * and the VAT line, because a partial reversal cannot exist.
     *
     * Documented phase 5 simplification: the cash/bank OUTFLOW side of the
     * refund is not yet posted (the blueprint does not specify refund method
     * capture); the revenue/AR reversal IS complete and exact.
     */
    @Transactional
    public RefundResponse refund(Long saleId, RefundRequest request) {
        Sale sale = loadOwned(saleId);
        if (sale.getStatus() != Sale.Status.COMPLETED && sale.getStatus() != Sale.Status.PARTIALLY_REFUNDED) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Only a completed sale can be refunded; this sale is " + sale.getStatus());
        }
        BigDecimal amount = request.getAmount();
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Refund amount must be positive");
        }
        BigDecimal alreadyRefunded = sumRefunds(refundRepository.findAllBySaleId(saleId));
        BigDecimal cumulative = alreadyRefunded.add(amount);
        if (cumulative.compareTo(sale.getTotalAmount()) > 0) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Refund exceeds the sale total: already refunded " + alreadyRefunded);
        }
        assertRefundWithinReceivedMoney(sale, cumulative, alreadyRefunded);

        Refund refund = new Refund();
        refund.setBusinessId(sale.getBusinessId());
        refund.setSaleId(saleId);
        refund.setAmount(amount.setScale(4, RoundingMode.HALF_UP));
        refund.setReason(request.getReason());
        refund.setPaymentMethod(request.getPaymentMethod());
        refund.setRefundedBy(SecurityUtils.currentUserId());
        refund.setRefundedAt(java.time.Instant.now());
        refundRepository.save(refund);

        JournalEntry recognition = journalEntryRepository
                .findByBusinessIdAndSourceTypeAndSourceId(sale.getBusinessId(), "SALE", saleId)
                .orElseThrow(() -> new IllegalStateException("Completed sale without recognition entry"));
        java.time.LocalDate refundDate = java.time.LocalDate.now(
                java.time.ZoneId.of(businessRepository.findById(sale.getBusinessId()).orElseThrow().getTimezone()));

        if (cumulative.compareTo(sale.getTotalAmount()) == 0) {
            // Commissions reverse on full refunds only - partial refunds are not
            // item-allocated, so proportional reversal would be invention (phase 7
            // documented policy). A PAID commission aborts the whole refund here,
            // before the reversal entries below are written.
            List<Long> saleItemIds = new ArrayList<>();
            for (SaleItem item : saleItemRepository.findAllBySaleId(saleId)) {
                saleItemIds.add(item.getId());
            }
            commissionLifecycleService.reverseForRefund(sale.getBusinessId(), saleItemIds);
            postingService.reverse(recognition.getId(), refundDate, "Full refund of sale " + sale.getSaleNumber());
            if (request.isRestock()) {
                restockProductItems(sale, refund, refundDate);
            }
            sale.setStatus(Sale.Status.REFUNDED);
        } else {
            postPartialRefundContraEntry(sale, recognition, amount, refund.getId(), refundDate);
            sale.setStatus(Sale.Status.PARTIALLY_REFUNDED);
        }
        postRefundOutflow(sale, refund, request.getPaymentMethod(), refundDate);
        auditService.log(sale.getBusinessId(), "REFUND_ISSUED", "REFUND", refund.getId(), null,
                java.util.Map.of("saleId", saleId, "amount", refund.getAmount().toPlainString(),
                        "paymentMethod", refund.getPaymentMethod() == null ? "" : refund.getPaymentMethod()));
        saleRepository.save(sale);
        return new RefundResponse(refund.getId(), saleId, refund.getAmount(), refund.getReason(),
                refund.getStatus().name(), sale.getStatus().name());
    }

    /**
     * A refund payment is real money leaving the business. It is safe only when
     * the sale is fully settled and cumulative refunds stay within money received.
     * Unpaid-sale credit adjustment requires a separate allocation/credit-memo design.
     */
    private void assertRefundWithinReceivedMoney(Sale sale, BigDecimal cumulativeRefund,
                                                 BigDecimal alreadyRefunded) {
        BigDecimal successfulPayments = sumSuccessfulPayments(paymentRepository.findAllBySaleId(sale.getId()));
        BigDecimal outstandingBeforeRefund = sale.getTotalAmount().subtract(successfulPayments);
        if (outstandingBeforeRefund.compareTo(BigDecimal.ZERO) > 0) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Cannot issue a refund while the sale has outstanding balance "
                            + outstandingBeforeRefund + "; unpaid-sale credit adjustment is not implemented");
        }
        if (cumulativeRefund.compareTo(successfulPayments) > 0) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Refund exceeds successful payments received: received " + successfulPayments
                            + ", already refunded " + alreadyRefunded);
        }
    }

    /**
     * Refund money outflow (phase 9, section-12 decision): the half the ledger missed
     * since phase 5. After the recognition reversal AR sits negative - we owe the
     * customer - and this entry settles that debt in cash or from bank.
     */
    private void postRefundOutflow(Sale sale, Refund refund, String paymentMethod, java.time.LocalDate refundDate) {
        Payment.Method method;
        try {
            method = Payment.Method.valueOf(paymentMethod);
        } catch (IllegalArgumentException | NullPointerException exception) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Unknown refund payment method: " + paymentMethod);
        }
        String creditAccount = method == Payment.Method.CASH ? "1000" : "1010";
        List<LineSpec> lines = new ArrayList<>();
        lines.add(new LineSpec("1100", refund.getAmount(), BigDecimal.ZERO, "Refund settles receivable"));
        lines.add(new LineSpec(creditAccount, BigDecimal.ZERO, refund.getAmount(), "Refund paid out"));
        postingService.post(sale.getBusinessId(), "REFUND_PAYMENT", refund.getId(),
                java.time.Instant.now(), "Refund " + refund.getId() + " of sale " + sale.getSaleNumber(),
                lines, refund.getRefundedBy());
    }

    /**
     * Restock on full refund (section-12 decision): each product item returns at the
     * cost it originally left at - read from the SALE movement - with a COGS reversal
     * for the total. Partial refunds never reach this method: they are not
     * item-allocated, so picking which units come back would be invention.
     */
    private void restockProductItems(Sale sale, Refund refund, java.time.LocalDate refundDate) {
        BigDecimal totalCost = BigDecimal.ZERO;
        List<InventoryMovement> saleMovements = inventoryMovementRepository
                .findAllByReferenceTypeAndReferenceId("SALE", sale.getId());
        for (SaleItem item : saleItemRepository.findAllBySaleId(sale.getId())) {
            if (item.getItemType() != SaleItem.ItemType.PRODUCT) {
                continue;
            }
            BigDecimal unitCost = BigDecimal.ZERO;
            for (InventoryMovement movement : saleMovements) {
                if (movement.getProductId().equals(item.getProductId())) {
                    unitCost = movement.getUnitCost();
                }
            }
            inventoryService.recordCustomerReturn(sale.getBusinessId(), sale.getId(), item.getProductId(),
                    item.getQuantity(), unitCost, refund.getRefundedBy());
            totalCost = totalCost.add(item.getQuantity().multiply(unitCost));
        }
        if (totalCost.compareTo(BigDecimal.ZERO) <= 0) {
            return;
        }
        List<LineSpec> lines = new ArrayList<>();
        lines.add(new LineSpec("1200", scale(totalCost), BigDecimal.ZERO, "Inventory restored"));
        lines.add(new LineSpec("5000", BigDecimal.ZERO, scale(totalCost), "COGS reversed on return"));
        postingService.post(sale.getBusinessId(), "REFUND_COGS_REVERSAL", refund.getId(),
                java.time.Instant.now(), "COGS reversal for refund " + refund.getId(),
                lines, refund.getRefundedBy());
    }

    /**
     * Partial refund contra-entry: each credit line of the original recognition
     * (revenue streams, VAT) is debited proportionally to the refund amount,
     * credit AR for the refund total. Largest line absorbs the rounding remainder
     * so the entry always balances exactly.
     */
    private void postPartialRefundContraEntry(Sale sale, JournalEntry recognition, BigDecimal amount,
                                              Long refundId, java.time.LocalDate refundDate) {
        List<JournalEntryLine> originalLines = journalEntryLineRepository.findAllByJournalEntryId(recognition.getId());
        List<JournalEntryLine> creditLines = new ArrayList<>();
        for (JournalEntryLine line : originalLines) {
            if (line.getCredit().compareTo(BigDecimal.ZERO) > 0) {
                creditLines.add(line);
            }
        }
        List<LineSpec> lines = new ArrayList<>();
        lines.add(new LineSpec("1100", BigDecimal.ZERO, amount, "Refund reduces receivable"));
        BigDecimal allocated = BigDecimal.ZERO;
        for (int i = 0; i < creditLines.size(); i++) {
            JournalEntryLine original = creditLines.get(i);
            BigDecimal share;
            if (i == creditLines.size() - 1) {
                share = amount.subtract(allocated);
            } else {
                share = original.getCredit().multiply(amount)
                        .divide(sale.getTotalAmount(), 4, RoundingMode.HALF_UP);
                allocated = allocated.add(share);
            }
            if (share.compareTo(BigDecimal.ZERO) > 0) {
                za.co.salon.finance.entity.Account account = accountRepository.findById(original.getAccountId()).orElseThrow();
                lines.add(new LineSpec(account.getAccountCode(), share, BigDecimal.ZERO, "Partial refund"));
            }
        }
        postingService.post(sale.getBusinessId(), "REFUND", refundId, java.time.Instant.now(),
                "Partial refund of sale " + sale.getSaleNumber(), lines, sale.getCreatedBy());
    }

    /**
     * Sale recognition: DR 1100 Accounts Receivable for the total;
     * CR revenue accounts net of tax per stream; CR 2300 VAT Payable when taxed.
     * Zero-amount lines are omitted - the ledger never carries empty lines.
     */
    private void postRecognitionEntry(Sale sale, List<SaleItem> items, java.time.Instant when) {
        BigDecimal serviceNet = BigDecimal.ZERO;
        BigDecimal productNet = BigDecimal.ZERO;
        for (SaleItem item : items) {
            BigDecimal net = item.getLineTotal().subtract(item.getTaxAmount());
            if (item.getItemType() == SaleItem.ItemType.SERVICE) {
                serviceNet = serviceNet.add(net);
            } else {
                productNet = productNet.add(net);
            }
        }
        List<LineSpec> lines = new ArrayList<>();
        lines.add(new LineSpec("1100", sale.getTotalAmount(), BigDecimal.ZERO, "Accounts receivable"));
        if (serviceNet.compareTo(BigDecimal.ZERO) > 0) {
            lines.add(new LineSpec("4000", BigDecimal.ZERO, serviceNet, "Service revenue"));
        }
        if (productNet.compareTo(BigDecimal.ZERO) > 0) {
            lines.add(new LineSpec("4100", BigDecimal.ZERO, productNet, "Product sales revenue"));
        }
        if (sale.getTaxAmount().compareTo(BigDecimal.ZERO) > 0) {
            lines.add(new LineSpec("2300", BigDecimal.ZERO, sale.getTaxAmount(), "VAT payable"));
        }
        postingService.post(sale.getBusinessId(), "SALE", sale.getId(), when,
                "Sale " + sale.getSaleNumber() + " recognition", lines, sale.getCreatedBy());
    }

    /**
     * Payment collection: one DR per payment (CASH to 1000, everything else to
     * bank 1010), single CR to Accounts Receivable for the collected sum.
     * Skipped entirely when nothing was paid - the AR balance stays open.
     */
    private void postCollectionEntry(Sale sale, java.time.Instant when) {
        List<Payment> payments = paymentRepository.findAllBySaleId(sale.getId());
        List<LineSpec> lines = new ArrayList<>();
        BigDecimal collected = BigDecimal.ZERO;
        for (Payment payment : payments) {
            if (payment.getStatus() != Payment.Status.SUCCESS) {
                continue;
            }
            String debitAccount = payment.getPaymentMethod() == Payment.Method.CASH ? "1000" : "1010";
            lines.add(new LineSpec(debitAccount, payment.getAmount(), BigDecimal.ZERO,
                    payment.getPaymentMethod().name() + " payment"));
            collected = collected.add(payment.getAmount());
        }
        if (collected.compareTo(BigDecimal.ZERO) <= 0) {
            return;
        }
        lines.add(new LineSpec("1100", BigDecimal.ZERO, collected, "Receivable settled"));
        postingService.post(sale.getBusinessId(), "SALE_PAYMENTS", sale.getId(), when,
                "Sale " + sale.getSaleNumber() + " payment collection", lines, sale.getCreatedBy());
    }

    /**
     * Product cost recognition: DR 5000 COGS / CR 1200 Inventory at qty times
     * weighted average cost, read from the locked balances inside this transaction.
     * Skipped when cost is zero - nothing stocked, nothing to recognize.
     */
    private void postCogsEntry(Sale sale, java.util.Map<Long, BigDecimal> costByProduct, java.time.Instant when) {
        BigDecimal totalCost = BigDecimal.ZERO;
        for (BigDecimal cost : costByProduct.values()) {
            totalCost = totalCost.add(cost);
        }
        if (totalCost.compareTo(BigDecimal.ZERO) <= 0) {
            return;
        }
        List<LineSpec> lines = new ArrayList<>();
        lines.add(new LineSpec("5000", totalCost, BigDecimal.ZERO, "Cost of goods sold"));
        lines.add(new LineSpec("1200", BigDecimal.ZERO, totalCost, "Inventory"));
        postingService.post(sale.getBusinessId(), "SALE_COGS", sale.getId(), when,
                "Sale " + sale.getSaleNumber() + " cost of goods", lines, sale.getCreatedBy());
    }

    @Transactional(readOnly = true)
    public SaleResponse getById(Long id) {
        Sale sale = loadOwned(id);
        return toDetailResponse(sale,
                saleItemRepository.findAllBySaleId(sale.getId()),
                paymentRepository.findAllBySaleIdOrderByReceivedAtAsc(sale.getId()),
                refundRepository.findAllBySaleIdOrderByRefundedAtAsc(sale.getId()));
    }

    @Transactional(readOnly = true)
    public Page<SaleResponse> list(Pageable pageable) {
        Long businessId = businessContext.getBusinessId();
        Page<Sale> sales = saleRepository.findAllByBusinessId(businessId, pageable);
        List<Long> saleIds = new ArrayList<>();
        for (Sale sale : sales.getContent()) {
            saleIds.add(sale.getId());
        }
        java.util.Map<Long, BigDecimal> paidBySaleId = paymentTotalsBySaleId(businessId, saleIds);
        java.util.Map<Long, BigDecimal> refundedBySaleId = refundTotalsBySaleId(businessId, saleIds);
        // List view stays flat (no items/payment/refund history), while money summaries
        // are loaded through two grouped queries for the whole page rather than per row.
        List<SaleResponse> responses = new ArrayList<>();
        for (Sale sale : sales.getContent()) {
            BigDecimal paidAmount = paidBySaleId.getOrDefault(sale.getId(), BigDecimal.ZERO);
            BigDecimal refundedAmount = refundedBySaleId.getOrDefault(sale.getId(), BigDecimal.ZERO);
            responses.add(toSummaryResponse(sale, paidAmount, refundedAmount));
        }
        return new PageImpl<>(responses, pageable, sales.getTotalElements());
    }

    private java.util.Map<Long, BigDecimal> paymentTotalsBySaleId(Long businessId, List<Long> saleIds) {
        java.util.Map<Long, BigDecimal> totals = new java.util.HashMap<>();
        if (saleIds.isEmpty()) {
            return totals;
        }
        for (Object[] row : paymentRepository.sumSuccessfulBySaleIds(businessId, saleIds)) {
            totals.put((Long) row[0], row[1] == null ? BigDecimal.ZERO : (BigDecimal) row[1]);
        }
        return totals;
    }

    private java.util.Map<Long, BigDecimal> refundTotalsBySaleId(Long businessId, List<Long> saleIds) {
        java.util.Map<Long, BigDecimal> totals = new java.util.HashMap<>();
        if (saleIds.isEmpty()) {
            return totals;
        }
        for (Object[] row : refundRepository.sumBySaleIds(businessId, saleIds)) {
            totals.put((Long) row[0], row[1] == null ? BigDecimal.ZERO : (BigDecimal) row[1]);
        }
        return totals;
    }

    /**
     * Item shape: exactly one of service/product, matching itemType (the
     * service-layer replacement for the CHECK constraint auto-DDL cannot emit).
     * The catalogue row must resolve inside this business - a foreign-tenant
     * id is a validation failure, never a silent attach.
     */
    private SaleItem buildItem(Long businessId, SaleItemRequest request) {
        SaleItem.ItemType itemType = parseItemType(request.getItemType());
        validateItemShape(itemType, request);

        SaleItem item = new SaleItem();
        item.setBusinessId(businessId);
        item.setItemType(itemType);
        validateEmployee(businessId, request.getEmployeeId());
        item.setEmployeeId(request.getEmployeeId());
        item.setQuantity(request.getQuantity());
        item.setDiscountAmount(request.getDiscountAmount() == null
                ? BigDecimal.ZERO : request.getDiscountAmount());

        Long taxCodeId;
        if (itemType == SaleItem.ItemType.SERVICE) {
            za.co.salon.catalogue.entity.Service service =
                    serviceRepository.findByIdAndBusinessId(request.getServiceId(), businessId)
                            .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                                    "Service does not exist in this business"));
            if (!service.isActive()) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "Inactive services cannot be added to a sale");
            }
            item.setServiceId(service.getId());
            item.setDescriptionSnapshot(service.getName());
            item.setUnitPrice(service.getPrice());
            taxCodeId = service.getTaxCodeId();
        } else {
            Product product = productRepository.findByIdAndBusinessId(request.getProductId(), businessId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                            "Product does not exist in this business"));
            if (!product.isActive()) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "Inactive products cannot be added to a sale");
            }
            item.setProductId(product.getId());
            item.setDescriptionSnapshot(product.getName());
            item.setUnitPrice(product.getSellingPrice());
            taxCodeId = product.getTaxCodeId();
        }

        validateDiscount(item);
        BigDecimal base = item.getQuantity().multiply(item.getUnitPrice()).subtract(item.getDiscountAmount());
        BigDecimal taxAmount = extractIncludedVat(businessId, taxCodeId, base);
        item.setTaxAmount(taxAmount);
        item.setLineTotal(scale(base));
        return item;
    }


    private void validateCustomer(Long businessId, Long customerId) {
        if (customerId == null) {
            return;
        }
        java.util.Optional<Customer> customer = customerRepository.findByIdAndBusinessId(customerId, businessId);
        if (customer.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Customer does not exist in this business");
        }
        if (!customer.get().isActive()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Only active customers can be assigned to sale drafts");
        }
    }

    private void validateEmployee(Long businessId, Long employeeId) {
        if (employeeId == null) {
            return;
        }
        java.util.Optional<Employee> employee = employeeRepository.findByIdAndBusinessId(employeeId, businessId);
        if (employee.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Employee does not exist in this business");
        }
        if (employee.get().getEmploymentStatus() != Employee.EmploymentStatus.ACTIVE) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Only active employees can be assigned to sale items");
        }
    }

    private void validateDiscount(SaleItem item) {
        if (item.getDiscountAmount().compareTo(BigDecimal.ZERO) < 0) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Discount amount cannot be negative");
        }
        BigDecimal gross = item.getQuantity().multiply(item.getUnitPrice());
        if (item.getDiscountAmount().compareTo(gross) > 0) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Discount amount cannot exceed the line gross amount");
        }
    }

    private void validateItemShape(SaleItem.ItemType itemType, SaleItemRequest request) {
        boolean hasService = request.getServiceId() != null;
        boolean hasProduct = request.getProductId() != null;
        if (hasService == hasProduct) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Exactly one of serviceId or productId must be set");
        }
        if (itemType == SaleItem.ItemType.SERVICE && !hasService) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "A SERVICE item must reference serviceId");
        }
        if (itemType == SaleItem.ItemType.PRODUCT && !hasProduct) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "A PRODUCT item must reference productId");
        }
    }

    /**
     * Tax-exclusive interpretation: tax = base x rate/100, snapshotted at draft.
     * Items without a tax code carry zero tax - not every salon is VAT-registered.
     */
    /**
     * Section-12 decision (phase 9): catalogue prices are TAX-INCLUSIVE. The tax
     * portion is EXTRACTED, never added: net = base / (1 + rate), tax = base - net.
     * Extraction happens only for VAT-registered businesses - a non-registered salon
     * cannot charge VAT, so coded items are simply untaxed revenue for them.
     * NONE/EXEMPT-type codes never extract regardless of registration.
     */
    private BigDecimal extractIncludedVat(Long businessId, Long taxCodeId, BigDecimal base) {
        if (taxCodeId == null) {
            return BigDecimal.ZERO.setScale(MONEY_SCALE, RoundingMode.HALF_UP);
        }
        Business business = businessRepository.findById(businessId).orElseThrow();
        if (!business.isVatRegistered()) {
            return BigDecimal.ZERO.setScale(MONEY_SCALE, RoundingMode.HALF_UP);
        }
        TaxCode taxCode = taxCodeRepository.findByIdAndBusinessId(taxCodeId, businessId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "Tax code does not exist in this business"));
        if (taxCode.getTaxType() != TaxCode.TaxType.VAT) {
            return BigDecimal.ZERO.setScale(MONEY_SCALE, RoundingMode.HALF_UP);
        }
        BigDecimal divisor = BigDecimal.ONE.add(
                taxCode.getRate().divide(new BigDecimal("100"), 8, RoundingMode.HALF_UP));
        BigDecimal net = base.divide(divisor, MONEY_SCALE, RoundingMode.HALF_UP);
        return scale(base.subtract(net));
    }

    private SaleItem.ItemType parseItemType(String value) {
        try {
            return SaleItem.ItemType.valueOf(value.toUpperCase());
        } catch (IllegalArgumentException | NullPointerException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Unknown item type: " + value + " (valid: SERVICE, PRODUCT)");
        }
    }

    private Sale loadOwned(Long id) {
        Sale sale = saleRepository.findByIdAndBusinessId(id, businessContext.getBusinessId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Sale not found"));
        authz.assertBusinessOwnership(sale);
        return sale;
    }

    private Sale loadOwnedForUpdate(Long id) {
        Sale sale = saleRepository.findLockedByIdAndBusinessId(id, businessContext.getBusinessId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Sale not found"));
        authz.assertBusinessOwnership(sale);
        return sale;
    }

    private BigDecimal scale(BigDecimal value) {
        return value.setScale(MONEY_SCALE, RoundingMode.HALF_UP);
    }

    private SaleResponse toDetailResponse(Sale sale, List<SaleItem> items,
                                          List<Payment> payments, List<Refund> refunds) {
        SaleResponse response = toSummaryResponse(sale,
                sumSuccessfulPayments(payments),
                sumRefunds(refunds));
        if (items != null) {
            List<SaleItemResponse> itemResponses = new ArrayList<>();
            for (SaleItem item : items) {
                itemResponses.add(toItemResponse(item));
            }
            response.setItems(itemResponses);
        }

        List<PaymentResponse> paymentResponses = new ArrayList<>();
        for (Payment payment : payments) {
            paymentResponses.add(toPaymentResponse(payment));
        }
        response.setPayments(paymentResponses);

        List<RefundHistoryResponse> refundResponses = new ArrayList<>();
        for (Refund refund : refunds) {
            refundResponses.add(toRefundHistoryResponse(refund));
        }
        response.setRefunds(refundResponses);
        return response;
    }

    private SaleResponse toSummaryResponse(Sale sale, BigDecimal paidAmount, BigDecimal refundedAmount) {
        SaleResponse response = new SaleResponse();
        response.setId(sale.getId());
        response.setCustomerId(sale.getCustomerId());
        response.setSaleNumber(sale.getSaleNumber());
        response.setStatus(sale.getStatus().name());
        response.setSubtotal(sale.getSubtotal());
        response.setDiscountAmount(sale.getDiscountAmount());
        response.setTaxAmount(sale.getTaxAmount());
        response.setTotalAmount(sale.getTotalAmount());
        response.setCreatedAt(sale.getCreatedAt());
        response.setCompletedAt(sale.getCompletedAt());
        response.setPaidAmount(scale(paidAmount));
        response.setRefundedAmount(scale(refundedAmount));
        response.setOutstandingAmount(scale(outstandingAmount(sale, paidAmount)));
        return response;
    }

    private BigDecimal sumSuccessfulPayments(List<Payment> payments) {
        BigDecimal total = BigDecimal.ZERO;
        for (Payment payment : payments) {
            if (payment.getStatus() == Payment.Status.SUCCESS) {
                total = total.add(payment.getAmount());
            }
        }
        return total;
    }

    private BigDecimal sumRefunds(List<Refund> refunds) {
        BigDecimal total = BigDecimal.ZERO;
        for (Refund refund : refunds) {
            total = total.add(refund.getAmount());
        }
        return total;
    }

    private BigDecimal outstandingAmount(Sale sale, BigDecimal paidAmount) {
        if (sale.getStatus() == Sale.Status.VOIDED || sale.getStatus() == Sale.Status.REFUNDED) {
            return BigDecimal.ZERO;
        }
        BigDecimal outstanding = sale.getTotalAmount().subtract(paidAmount);
        if (outstanding.compareTo(BigDecimal.ZERO) < 0) {
            return BigDecimal.ZERO;
        }
        return outstanding;
    }

    private RefundHistoryResponse toRefundHistoryResponse(Refund refund) {
        RefundHistoryResponse response = new RefundHistoryResponse();
        response.setId(refund.getId());
        response.setAmount(refund.getAmount());
        response.setReason(refund.getReason());
        response.setPaymentMethod(refund.getPaymentMethod());
        response.setStatus(refund.getStatus().name());
        response.setRefundedAt(refund.getRefundedAt());
        return response;
    }

    private SaleItemResponse toItemResponse(SaleItem item) {
        SaleItemResponse response = new SaleItemResponse();
        response.setId(item.getId());
        response.setItemType(item.getItemType().name());
        response.setServiceId(item.getServiceId());
        response.setProductId(item.getProductId());
        response.setEmployeeId(item.getEmployeeId());
        response.setDescriptionSnapshot(item.getDescriptionSnapshot());
        response.setQuantity(item.getQuantity());
        response.setUnitPrice(item.getUnitPrice());
        response.setDiscountAmount(item.getDiscountAmount());
        response.setTaxAmount(item.getTaxAmount());
        response.setLineTotal(item.getLineTotal());
        return response;
    }
}
