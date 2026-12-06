package za.co.salon.finance.expense;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import za.co.salon.business.repository.BusinessRepository;
import za.co.salon.finance.entity.Account;
import za.co.salon.finance.entity.JournalEntry;
import za.co.salon.finance.posting.JournalPostingService;
import za.co.salon.finance.posting.LineSpec;
import za.co.salon.finance.repository.AccountRepository;
import za.co.salon.finance.repository.JournalEntryRepository;
import za.co.salon.shared.security.BusinessAuthorizationService;
import za.co.salon.shared.security.BusinessContext;
import za.co.salon.shared.security.SecurityUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/**
 * Expenses post atomically with their journal entry (blueprint 8.3): one
 * transaction, record and entry commit or roll back together. Input VAT follows
 * the same treatment as purchase receipts: tax debits 2300, net debits the
 * expense account, cash/bank credits the gross. Voiding is reversal - the only
 * correction path the ledger allows.
 */
@Service
public class ExpenseService {

    private final ExpenseRepository expenseRepository;
    private final za.co.salon.audit.AuditService auditService;
    private final AccountRepository accountRepository;
    private final JournalEntryRepository journalEntryRepository;
    private final JournalPostingService postingService;
    private final BusinessRepository businessRepository;
    private final BusinessAuthorizationService authz;
    private final BusinessContext businessContext;

    public ExpenseService(ExpenseRepository expenseRepository,
                          AccountRepository accountRepository,
                          JournalEntryRepository journalEntryRepository,
                          JournalPostingService postingService,
                          BusinessRepository businessRepository,
                          BusinessAuthorizationService authz,
                          BusinessContext businessContext,
                       za.co.salon.audit.AuditService auditService) {
        this.expenseRepository = expenseRepository;
        this.auditService = auditService;
        this.accountRepository = accountRepository;
        this.journalEntryRepository = journalEntryRepository;
        this.postingService = postingService;
        this.businessRepository = businessRepository;
        this.authz = authz;
        this.businessContext = businessContext;
    }

    @Transactional
    public ExpenseResponse create(ExpenseRequest request) {
        Long businessId = businessContext.getBusinessId();
        Account expenseAccount = accountRepository.findById(request.getExpenseAccountId())
                .filter(account -> account.getBusinessId().equals(businessId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "Expense account not found in this business"));
        authz.assertBusinessOwnership(expenseAccount);

        Expense expense = new Expense();
        expense.setBusinessId(businessId);
        expense.setExpenseAccountId(expenseAccount.getId());
        expense.setDescription(request.getDescription());
        expense.setAmount(request.getAmount().setScale(4, RoundingMode.HALF_UP));
        BigDecimal tax = request.getTaxAmount() == null ? BigDecimal.ZERO
                : request.getTaxAmount().setScale(4, RoundingMode.HALF_UP);
        expense.setTaxAmount(tax);
        expense.setPaymentMethod(request.getPaymentMethod());
        expense.setExpenseDate(request.getExpenseDate());
        expense.setReferenceNumber(request.getReferenceNumber());
        expense.setCreatedBy(SecurityUtils.currentUserId());
        expenseRepository.save(expense);

        // DR expense account for the net, DR 2300 for input VAT when present,
        // CR cash/bank for the gross. amount is the NET; gross = amount + tax.
        String creditAccount = "CASH".equalsIgnoreCase(request.getPaymentMethod()) ? "1000" : "1010";
        List<LineSpec> lines = new ArrayList<>();
        lines.add(new LineSpec(expenseAccount.getAccountCode(), expense.getAmount(), BigDecimal.ZERO,
                expense.getDescription()));
        if (tax.compareTo(BigDecimal.ZERO) > 0) {
            lines.add(new LineSpec("2300", tax, BigDecimal.ZERO, "Input VAT"));
        }
        lines.add(new LineSpec(creditAccount, BigDecimal.ZERO, expense.getAmount().add(tax), "Payment"));
        postingService.post(businessId, "EXPENSE", expense.getId(), Instant.now(),
                "Expense: " + expense.getDescription(), lines, expense.getCreatedBy());
        auditService.log(expense.getBusinessId(), "EXPENSE_CREATED", "EXPENSE", expense.getId(), null,
                java.util.Map.of("amount", expense.getAmount().toPlainString(), "description", expense.getDescription()));

        return toResponse(expense);
    }

    @Transactional(readOnly = true)
    public Page<ExpenseResponse> list(Pageable pageable) {
        return expenseRepository.findAllByBusinessId(businessContext.getBusinessId(), pageable)
                .map(this::toResponse);
    }

    /**
     * Voiding reverses the original posting wholesale - the reversal machinery
     * is all-or-nothing by design, which is exactly right for an expense.
     */
    @Transactional
    public ExpenseResponse voidExpense(Long id) {
        Expense expense = expenseRepository.findByIdAndBusinessId(id, businessContext.getBusinessId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Expense not found"));
        authz.assertBusinessOwnership(expense);
        if (expense.getStatus() != Expense.Status.POSTED) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Only a POSTED expense can be voided; this one is " + expense.getStatus());
        }
        JournalEntry original = journalEntryRepository
                .findByBusinessIdAndSourceTypeAndSourceId(expense.getBusinessId(), "EXPENSE", expense.getId())
                .orElseThrow(() -> new IllegalStateException("POSTED expense without journal entry"));
        LocalDate today = LocalDate.now(ZoneId.of(
                businessRepository.findById(expense.getBusinessId()).orElseThrow().getTimezone()));
        postingService.reverse(original.getId(), today, "Void expense " + expense.getId());
        auditService.log(expense.getBusinessId(), "EXPENSE_VOIDED", "EXPENSE", expense.getId(), null,
                java.util.Map.of("amount", expense.getAmount().toPlainString()));

        expense.setStatus(Expense.Status.VOIDED);
        expenseRepository.save(expense);
        return toResponse(expense);
    }

    private ExpenseResponse toResponse(Expense expense) {
        ExpenseResponse response = new ExpenseResponse();
        response.setId(expense.getId());
        response.setExpenseAccountId(expense.getExpenseAccountId());
        response.setDescription(expense.getDescription());
        response.setAmount(expense.getAmount());
        response.setTaxAmount(expense.getTaxAmount());
        response.setPaymentMethod(expense.getPaymentMethod());
        response.setExpenseDate(expense.getExpenseDate());
        response.setReferenceNumber(expense.getReferenceNumber());
        response.setStatus(expense.getStatus().name());
        return response;
    }
}
