package za.co.salon.employee.service;

import org.springframework.stereotype.Service;
import za.co.salon.business.entity.Business;
import za.co.salon.business.repository.BusinessRepository;
import za.co.salon.catalogue.entity.CommissionRule;
import za.co.salon.catalogue.repository.CommissionRuleRepository;
import za.co.salon.employee.entity.Commission;
import za.co.salon.employee.repository.CommissionRepository;
import za.co.salon.sales.entity.Sale;
import za.co.salon.sales.entity.SaleItem;
import za.co.salon.sales.spi.CommissionService;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

/**
 * Phase 7 implementation of the phase-5 seam. Runs INSIDE the sale-completion
 * transaction, so commission accrual commits or rolls back with the sale itself.
 *
 * Rates are fractions (0.2000 = 20%) matching blueprint 8.4's direct math.
 * Commission base = line_total - tax_amount: post-discount net revenue excluding
 * VAT - never gross, never VAT-inclusive (blueprint 3.4). Snapshots are written
 * at accrual time; editing the rule afterwards cannot rewrite history.
 */
@Service
public class CommissionServiceImpl implements CommissionService {

    private final CommissionRepository commissionRepository;
    private final CommissionRuleRepository ruleRepository;
    private final BusinessRepository businessRepository;

    public CommissionServiceImpl(CommissionRepository commissionRepository,
                                 CommissionRuleRepository ruleRepository,
                                 BusinessRepository businessRepository) {
        this.commissionRepository = commissionRepository;
        this.ruleRepository = ruleRepository;
        this.businessRepository = businessRepository;
    }

    /**
     * Accrues a PENDING commission for every SERVICE item with an employee whose
     * ACTIVE rule's [effective_from, effective_to) range contains the sale's
     * completion date in the business timezone. No matching rule means no
     * commission - a stylist without a rule earns nothing, and the sale is
     * never errored for it. PRODUCT lines never earn.
     */
    @Override
    public void recordFromSale(Sale sale, List<SaleItem> items) {
        Business business = businessRepository.findById(sale.getBusinessId()).orElseThrow();
        LocalDate saleDate = sale.getCompletedAt().atZone(ZoneId.of(business.getTimezone())).toLocalDate();

        for (SaleItem item : items) {
            if (item.getItemType() != SaleItem.ItemType.SERVICE || item.getEmployeeId() == null) {
                continue;
            }
            CommissionRule rule = resolveRule(item.getEmployeeId(), saleDate);
            if (rule == null) {
                continue;
            }
            BigDecimal commissionable = item.getLineTotal().subtract(item.getTaxAmount())
                    .setScale(4, RoundingMode.HALF_UP);
            BigDecimal amount = commissionable.multiply(rule.getPercentageRate())
                    .setScale(4, RoundingMode.HALF_UP);

            Commission commission = new Commission();
            commission.setBusinessId(sale.getBusinessId());
            commission.setEmployeeId(item.getEmployeeId());
            commission.setSaleItemId(item.getId());
            commission.setCommissionRuleId(rule.getId());
            commission.setPercentageSnapshot(rule.getPercentageRate());
            commission.setCommissionableAmount(commissionable);
            commission.setCommissionAmount(amount);
            commissionRepository.save(commission);
        }
    }

    private CommissionRule resolveRule(Long employeeId, LocalDate saleDate) {
        for (CommissionRule rule : ruleRepository.findAllByEmployeeIdAndActiveTrue(employeeId)) {
            boolean startsInTime = !rule.getEffectiveFrom().isAfter(saleDate);
            boolean notExpired = rule.getEffectiveTo() == null || saleDate.isBefore(rule.getEffectiveTo());
            if (startsInTime && notExpired) {
                return rule;
            }
        }
        return null;
    }
}
