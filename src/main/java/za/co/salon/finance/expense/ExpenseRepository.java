package za.co.salon.finance.expense;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ExpenseRepository extends JpaRepository<Expense, Long> {

    Page<Expense> findAllByBusinessId(Long businessId, Pageable pageable);

    Optional<Expense> findByIdAndBusinessId(Long id, Long businessId);
}
