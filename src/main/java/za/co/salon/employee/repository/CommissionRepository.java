package za.co.salon.employee.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import za.co.salon.employee.entity.Commission;

import java.util.List;
import java.util.Optional;

public interface CommissionRepository extends JpaRepository<Commission, Long> {

    List<Commission> findAllBySaleItemId(Long saleItemId);

    List<Commission> findAllBySaleItemIdIn(java.util.Collection<Long> saleItemIds);

    org.springframework.data.domain.Page<Commission> findAllByEmployeeIdAndBusinessId(Long employeeId, Long businessId, org.springframework.data.domain.Pageable pageable);

    Optional<Commission> findByIdAndBusinessId(Long id, Long businessId);
}
