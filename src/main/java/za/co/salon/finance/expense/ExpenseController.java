package za.co.salon.finance.expense;

import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Expenses are financial back-office: write for OWNER/MANAGER/ACCOUNTANT,
 * void for OWNER/MANAGER per 7.4.
 */
@RestController
@RequestMapping("/api/v1/expenses")
public class ExpenseController {

    private final ExpenseService expenseService;

    public ExpenseController(ExpenseService expenseService) {
        this.expenseService = expenseService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@authz.hasRole('OWNER','MANAGER','ACCOUNTANT')")
    public ExpenseResponse create(@Valid @RequestBody ExpenseRequest request) {
        return expenseService.create(request);
    }

    @GetMapping
    @PreAuthorize("@authz.hasRole('OWNER','MANAGER','ACCOUNTANT')")
    public Page<ExpenseResponse> list(Pageable pageable) {
        return expenseService.list(pageable);
    }

    @PostMapping("/{id}/void")
    @PreAuthorize("@authz.hasRole('OWNER','MANAGER')")
    public ExpenseResponse voidExpense(@PathVariable Long id) {
        return expenseService.voidExpense(id);
    }
}
