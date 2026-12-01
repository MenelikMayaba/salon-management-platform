package za.co.salon.employee.controller;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import za.co.salon.employee.dto.CommissionResponse;
import za.co.salon.employee.entity.Commission;
import za.co.salon.employee.service.CommissionLifecycleService;

import java.util.ArrayList;
import java.util.List;

/**
 * Commission lifecycle endpoints. Approval and payment are OWNER/MANAGER
 * decisions; listing is self-or-manager per 7.4 - a stylist sees only their own.
 */
@RestController
@RequestMapping("/api/v1")
public class CommissionController {

    private final CommissionLifecycleService lifecycleService;

    public CommissionController(CommissionLifecycleService lifecycleService) {
        this.lifecycleService = lifecycleService;
    }

    @GetMapping("/employees/{employeeId}/commissions")
    @PreAuthorize("@authz.isSelfOrManager(#employeeId)")
    public org.springframework.data.domain.Page<CommissionResponse> listForEmployee(
            @PathVariable Long employeeId, org.springframework.data.domain.Pageable pageable) {
        return lifecycleService.listForEmployee(employeeId, pageable).map(this::toResponse);
    }

    @PostMapping("/commissions/{id}/approve")
    @PreAuthorize("@authz.hasRole('OWNER','MANAGER')")
    public CommissionResponse approve(@PathVariable Long id) {
        return toResponse(lifecycleService.approve(id));
    }

    @PostMapping("/commissions/{id}/pay")
    @PreAuthorize("@authz.hasRole('OWNER','MANAGER')")
    public CommissionResponse pay(@PathVariable Long id) {
        return toResponse(lifecycleService.markPaid(id));
    }

    private CommissionResponse toResponse(Commission commission) {
        CommissionResponse response = new CommissionResponse();
        response.setId(commission.getId());
        response.setEmployeeId(commission.getEmployeeId());
        response.setSaleItemId(commission.getSaleItemId());
        response.setPercentageSnapshot(commission.getPercentageSnapshot());
        response.setCommissionableAmount(commission.getCommissionableAmount());
        response.setCommissionAmount(commission.getCommissionAmount());
        response.setStatus(commission.getStatus().name());
        return response;
    }
}
