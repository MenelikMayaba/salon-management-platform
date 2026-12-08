package za.co.salon.catalogue.service;

import za.co.salon.audit.AuditService;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import za.co.salon.business.entity.BusinessMember;
import za.co.salon.business.repository.BusinessMemberRepository;
import za.co.salon.catalogue.dto.CommissionRuleRequest;
import za.co.salon.catalogue.dto.CommissionRuleResponse;
import za.co.salon.catalogue.dto.EmployeeRequest;
import za.co.salon.catalogue.dto.EmployeeResponse;
import za.co.salon.catalogue.entity.CommissionRule;
import za.co.salon.catalogue.entity.Employee;
import za.co.salon.catalogue.repository.CommissionRuleRepository;
import za.co.salon.catalogue.repository.EmployeeRepository;
import za.co.salon.shared.security.BusinessAuthorizationService;
import za.co.salon.shared.security.BusinessContext;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Employees and their commission rules. Two cross-entity rules from the blueprint:
 * a linked user must be an ACTIVE member of the same business, and overlapping
 * ACTIVE commission ranges for one employee are rejected.
 */
@Service
public class EmployeeService {

    private final EmployeeRepository employeeRepository;
    private final CommissionRuleRepository commissionRuleRepository;
    private final BusinessMemberRepository memberRepository;
    private final BusinessAuthorizationService authz;
    private final BusinessContext businessContext;
    private final AuditService auditService;

    public EmployeeService(EmployeeRepository employeeRepository,
                           CommissionRuleRepository commissionRuleRepository,
                           BusinessMemberRepository memberRepository,
                           BusinessAuthorizationService authz,
                           BusinessContext businessContext,
                           AuditService auditService) {
        this.employeeRepository = employeeRepository;
        this.commissionRuleRepository = commissionRuleRepository;
        this.memberRepository = memberRepository;
        this.authz = authz;
        this.businessContext = businessContext;
        this.auditService = auditService;
    }

    @Transactional
    public EmployeeResponse create(EmployeeRequest request) {
        Employee employee = new Employee();
        employee.setBusinessId(businessContext.getBusinessId());
        applyRequest(employee, request);
        Employee saved = employeeRepository.save(employee);
        auditService.log(businessContext.getBusinessId(), "EMPLOYEE_CREATED", "Employee", saved.getId(),
                null, auditValuesOf(saved));
        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    public Page<EmployeeResponse> list(Pageable pageable) {
        return employeeRepository.findAllByBusinessId(businessContext.getBusinessId(), pageable)
                .map(this::toResponse);
    }

    @Transactional(readOnly = true)
    public EmployeeResponse getEmployee(Long id) {
        return toResponse(loadOwnedEmployee(id));
    }

    @Transactional
    public EmployeeResponse update(Long id, EmployeeRequest request) {
        Employee employee = loadOwnedEmployee(id);
        java.util.Map<String, Object> before = auditValuesOf(employee);
        applyRequest(employee, request);
        Employee saved = employeeRepository.save(employee);
        auditService.log(businessContext.getBusinessId(), "EMPLOYEE_UPDATED", "Employee", saved.getId(),
                before, auditValuesOf(saved));
        return toResponse(saved);
    }

    @Transactional
    public CommissionRuleResponse createCommissionRule(Long employeeId, CommissionRuleRequest request) {
        Employee employee = loadOwnedEmployee(employeeId);
        validateEffectiveRange(request);
        rejectOverlappingActiveRule(employee.getId(), request, null);
        CommissionRule rule = new CommissionRule();
        rule.setBusinessId(businessContext.getBusinessId());
        rule.setEmployeeId(employee.getId());
        applyCommissionRuleRequest(rule, request);
        CommissionRule saved = commissionRuleRepository.save(rule);
        auditService.log(businessContext.getBusinessId(), "COMMISSION_RULE_CREATED", "CommissionRule",
                saved.getId(), null, commissionAuditValuesOf(saved));
        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    public List<CommissionRuleResponse> listCommissionRules(Long employeeId) {
        Employee employee = loadOwnedEmployee(employeeId);
        List<CommissionRule> rules = commissionRuleRepository
                .findAllByEmployeeIdAndBusinessIdOrderByEffectiveFromDesc(
                        employee.getId(), businessContext.getBusinessId());
        List<CommissionRuleResponse> responses = new ArrayList<>();
        for (CommissionRule rule : rules) {
            responses.add(toResponse(rule));
        }
        return responses;
    }

    @Transactional
    public CommissionRuleResponse updateCommissionRule(Long employeeId, Long ruleId, CommissionRuleRequest request) {
        Employee employee = loadOwnedEmployee(employeeId);
        CommissionRule rule = commissionRuleRepository
                .findByIdAndEmployeeIdAndBusinessId(ruleId, employee.getId(), businessContext.getBusinessId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Commission rule not found"));
        authz.assertBusinessOwnership(rule);
        validateEffectiveRange(request);
        rejectOverlappingActiveRule(employee.getId(), request, rule.getId());

        java.util.Map<String, Object> before = commissionAuditValuesOf(rule);
        applyCommissionRuleRequest(rule, request);
        CommissionRule saved = commissionRuleRepository.save(rule);
        auditService.log(businessContext.getBusinessId(), "COMMISSION_RULE_UPDATED", "CommissionRule",
                saved.getId(), before, commissionAuditValuesOf(saved));
        return toResponse(saved);
    }

    private java.util.Map<String, Object> auditValuesOf(Employee employee) {
        java.util.Map<String, Object> values = new java.util.HashMap<>();
        values.put("firstName", employee.getFirstName());
        values.put("lastName", employee.getLastName());
        values.put("employmentStatus", String.valueOf(employee.getEmploymentStatus()));
        if (employee.getUserId() != null) {
            values.put("userId", employee.getUserId());
        }
        return values;
    }

    private void applyRequest(Employee employee, EmployeeRequest request) {
        validateLinkedUserIsMember(request.getUserId());
        employee.setUserId(request.getUserId());
        employee.setFirstName(request.getFirstName());
        employee.setLastName(request.getLastName());
        employee.setEmail(request.getEmail());
        employee.setPhoneNumber(request.getPhoneNumber());
        employee.setEmploymentStatus(parseEmploymentStatus(request.getEmploymentStatus()));
        employee.setEmploymentStartDate(request.getEmploymentStartDate());
    }

    /**
     * A linked login account must belong to an ACTIVE member of this business.
     * Employees without accounts are fine - null userId skips validation.
     */
    private void validateLinkedUserIsMember(Long userId) {
        if (userId == null) {
            return;
        }
        Optional<BusinessMember> membership =
                memberRepository.findByUserIdAndBusinessId(userId, businessContext.getBusinessId());
        if (membership.isEmpty() || membership.get().getStatus() != BusinessMember.Status.ACTIVE) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Linked user is not an active member of this business");
        }
    }

    private java.util.Map<String, Object> commissionAuditValuesOf(CommissionRule rule) {
        java.util.Map<String, Object> values = new java.util.HashMap<>();
        values.put("employeeId", rule.getEmployeeId());
        values.put("percentageRate", String.valueOf(rule.getPercentageRate()));
        values.put("effectiveFrom", String.valueOf(rule.getEffectiveFrom()));
        if (rule.getEffectiveTo() != null) {
            values.put("effectiveTo", String.valueOf(rule.getEffectiveTo()));
        }
        values.put("active", rule.isActive());
        return values;
    }

    private void applyCommissionRuleRequest(CommissionRule rule, CommissionRuleRequest request) {
        rule.setPercentageRate(request.getPercentageRate());
        rule.setEffectiveFrom(request.getEffectiveFrom());
        rule.setEffectiveTo(request.getEffectiveTo());
        rule.setActive(request.isActive());
    }

    private void validateEffectiveRange(CommissionRuleRequest request) {
        if (request.getEffectiveTo() != null && request.getEffectiveTo().isBefore(request.getEffectiveFrom())) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Commission rule effectiveTo cannot be before effectiveFrom");
        }
    }

    /**
     * Overlap rule: two ranges overlap when each starts before the other ends.
     * A null effectiveTo is open-ended, treated as "never ends". Only ACTIVE
     * rules participate - a deactivated rule imposes no constraint.
     */
    private void rejectOverlappingActiveRule(Long employeeId, CommissionRuleRequest request, Long excludedRuleId) {
        if (!request.isActive()) {
            return;
        }
        List<CommissionRule> existingRules = commissionRuleRepository.findAllByEmployeeIdAndActiveTrue(employeeId);
        for (CommissionRule existing : existingRules) {
            if (excludedRuleId != null && excludedRuleId.equals(existing.getId())) {
                continue;
            }
            if (rangesOverlap(existing.getEffectiveFrom(), existing.getEffectiveTo(),
                    request.getEffectiveFrom(), request.getEffectiveTo())) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "Commission rule overlaps an existing active rule for this employee");
            }
        }
    }

    private boolean rangesOverlap(java.time.LocalDate firstFrom, java.time.LocalDate firstTo,
                                  java.time.LocalDate secondFrom, java.time.LocalDate secondTo) {
        boolean firstStartsBeforeSecondEnds = secondTo == null || !firstFrom.isAfter(secondTo);
        boolean secondStartsBeforeFirstEnds = firstTo == null || !secondFrom.isAfter(firstTo);
        return firstStartsBeforeSecondEnds && secondStartsBeforeFirstEnds;
    }

    private Employee loadOwnedEmployee(Long id) {
        Employee employee = employeeRepository.findByIdAndBusinessId(id, businessContext.getBusinessId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Employee not found"));
        authz.assertBusinessOwnership(employee);
        return employee;
    }

    private Employee.EmploymentStatus parseEmploymentStatus(String value) {
        try {
            return Employee.EmploymentStatus.valueOf(value.toUpperCase());
        } catch (IllegalArgumentException | NullPointerException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Unknown employment status: " + value + " (valid: ACTIVE, INACTIVE, TERMINATED)");
        }
    }

    private EmployeeResponse toResponse(Employee employee) {
        EmployeeResponse response = new EmployeeResponse();
        response.setId(employee.getId());
        response.setUserId(employee.getUserId());
        response.setFirstName(employee.getFirstName());
        response.setLastName(employee.getLastName());
        response.setEmail(employee.getEmail());
        response.setPhoneNumber(employee.getPhoneNumber());
        response.setEmploymentStatus(employee.getEmploymentStatus().name());
        response.setEmploymentStartDate(employee.getEmploymentStartDate());
        return response;
    }

    private CommissionRuleResponse toResponse(CommissionRule rule) {
        CommissionRuleResponse response = new CommissionRuleResponse();
        response.setId(rule.getId());
        response.setEmployeeId(rule.getEmployeeId());
        response.setPercentageRate(rule.getPercentageRate());
        response.setActive(rule.isActive());
        response.setEffectiveFrom(rule.getEffectiveFrom());
        response.setEffectiveTo(rule.getEffectiveTo());
        return response;
    }
}
