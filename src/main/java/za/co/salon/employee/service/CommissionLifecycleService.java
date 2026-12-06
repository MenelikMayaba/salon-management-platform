package za.co.salon.employee.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import za.co.salon.employee.entity.Commission;
import za.co.salon.employee.repository.CommissionRepository;
import za.co.salon.finance.entity.JournalEntry;
import za.co.salon.finance.repository.JournalEntryRepository;
import za.co.salon.finance.posting.JournalPostingService;
import za.co.salon.finance.posting.LineSpec;
import za.co.salon.shared.security.BusinessAuthorizationService;
import za.co.salon.shared.security.BusinessContext;
import za.co.salon.shared.security.SecurityUtils;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Commission lifecycle: PENDING to APPROVED to PAID, or REVERSED. The payable
 * is recognized at APPROVAL (the documented phase-7 default): a PENDING
 * commission is not yet an obligation and stays invisible to the ledger.
 * Reversal of a sale's commissions happens from the refund path - PENDING rows
 * simply flip, APPROVED rows also reverse their approval entry, PAID rows block
 * the refund entirely (clawback is a manual resolution, per the phase-7 policy).
 */
@Service
public class CommissionLifecycleService {

    private final CommissionRepository commissionRepository;
    private final za.co.salon.audit.AuditService auditService;
    private final JournalPostingService postingService;
    private final JournalEntryRepository journalEntryRepository;
    private final BusinessAuthorizationService authz;
    private final BusinessContext businessContext;

    public CommissionLifecycleService(CommissionRepository commissionRepository,
                                      JournalPostingService postingService,
                                      JournalEntryRepository journalEntryRepository,
                                      BusinessAuthorizationService authz,
                                      BusinessContext businessContext,
                                     za.co.salon.audit.AuditService auditService) {
        this.commissionRepository = commissionRepository;
        this.auditService = auditService;
        this.postingService = postingService;
        this.journalEntryRepository = journalEntryRepository;
        this.authz = authz;
        this.businessContext = businessContext;
    }

    @Transactional
    public Commission approve(Long commissionId) {
        Commission commission = loadOwned(commissionId);
        if (commission.getStatus() != Commission.Status.PENDING) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Only a PENDING commission can be approved; this one is " + commission.getStatus());
        }
        List<LineSpec> lines = new ArrayList<>();
        lines.add(new LineSpec("5300", commission.getCommissionAmount(), BigDecimal.ZERO, "Commission expense"));
        lines.add(new LineSpec("2200", BigDecimal.ZERO, commission.getCommissionAmount(), "Commission payable"));
        postingService.post(commission.getBusinessId(), "COMMISSION_APPROVAL", commission.getId(), Instant.now(),
                "Commission " + commission.getId() + " approved", lines, SecurityUtils.currentUserId());

        commission.setStatus(Commission.Status.APPROVED);
        Commission saved = commissionRepository.save(commission);
        auditService.log(commission.getBusinessId(), "COMMISSION_APPROVED", "COMMISSION", commission.getId(), null,
                java.util.Map.of("amount", commission.getCommissionAmount().toPlainString(),
                        "employeeId", String.valueOf(commission.getEmployeeId())));
        return saved;
    }

    @Transactional
    public Commission markPaid(Long commissionId) {
        Commission commission = loadOwned(commissionId);
        if (commission.getStatus() != Commission.Status.APPROVED) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Only an APPROVED commission can be paid; this one is " + commission.getStatus());
        }
        List<LineSpec> lines = new ArrayList<>();
        lines.add(new LineSpec("2200", commission.getCommissionAmount(), BigDecimal.ZERO, "Commission payable settled"));
        lines.add(new LineSpec("1010", BigDecimal.ZERO, commission.getCommissionAmount(), "Bank"));
        postingService.post(commission.getBusinessId(), "COMMISSION_PAYMENT", commission.getId(), Instant.now(),
                "Commission " + commission.getId() + " paid", lines, SecurityUtils.currentUserId());

        commission.setStatus(Commission.Status.PAID);
        Commission saved = commissionRepository.save(commission);
        auditService.log(commission.getBusinessId(), "COMMISSION_PAID", "COMMISSION", commission.getId(), null,
                java.util.Map.of("amount", commission.getCommissionAmount().toPlainString(),
                        "employeeId", String.valueOf(commission.getEmployeeId())));
        return saved;
    }

    /**
     * Reverses every commission accrued on the given sale items when their sale
     * is fully refunded. Returns nothing; throws when a PAID commission makes
     * the refund impossible - the caller (refund) then aborts before any write.
     */
    @Transactional
    public void reverseForRefund(Long businessId, List<Long> saleItemIds) {
        List<Commission> commissions = commissionRepository.findAllBySaleItemIdIn(saleItemIds);
        for (Commission commission : commissions) {
            if (commission.getStatus() == Commission.Status.PAID) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "Cannot refund: commission " + commission.getId()
                                + " is already PAID - resolve the clawback manually first");
            }
        }
        java.time.LocalDate today = java.time.LocalDate.now();
        for (Commission commission : commissions) {
            if (commission.getStatus() == Commission.Status.APPROVED) {
                // The approval entry is real ledger history: reverse it properly
                // rather than pretending the expense never existed.
                JournalEntry approvalEntry = journalEntryRepository
                        .findByBusinessIdAndSourceTypeAndSourceId(businessId, "COMMISSION_APPROVAL", commission.getId())
                        .orElseThrow(() -> new IllegalStateException("APPROVED commission without approval entry"));
                postingService.reverse(approvalEntry.getId(), today,
                        "Refund reverses commission " + commission.getId() + " approval");
            }
            commission.setStatus(Commission.Status.REVERSED);
            commissionRepository.save(commission);
        }
    }

    @Transactional(readOnly = true)
    public org.springframework.data.domain.Page<Commission> listForEmployee(Long employeeId,
                                                                            org.springframework.data.domain.Pageable pageable) {
        return commissionRepository.findAllByEmployeeIdAndBusinessId(
                employeeId, businessContext.getBusinessId(), pageable);
    }

    private Commission loadOwned(Long id) {
        Commission commission = commissionRepository.findByIdAndBusinessId(id, businessContext.getBusinessId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Commission not found"));
        authz.assertBusinessOwnership(commission);
        return commission;
    }
}
