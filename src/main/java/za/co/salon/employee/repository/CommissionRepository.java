package za.co.salon.employee.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import za.co.salon.employee.entity.Commission;

import java.util.List;
import java.util.Optional;

public interface CommissionRepository extends JpaRepository<Commission, Long> {

    List<Commission> findAllBySaleItemId(Long saleItemId);

    List<Commission> findAllBySaleItemIdIn(java.util.Collection<Long> saleItemIds);

    org.springframework.data.domain.Page<Commission> findAllByEmployeeIdAndBusinessId(Long employeeId, Long businessId, org.springframework.data.domain.Pageable pageable);

    Optional<Commission> findByIdAndBusinessId(Long id, Long businessId);

    // Commission-report aggregation (phase 8): totals per employee and status over
    // commissions accrued in the range. Rows: (employeeId, status, sumAmount).
    @Query("SELECT c.employeeId, c.status, SUM(c.commissionAmount) FROM Commission c"
            + " WHERE c.businessId = :businessId AND c.createdAt >= :fromTs AND c.createdAt < :toTs"
            + " GROUP BY c.employeeId, c.status")
    java.util.List<Object[]> sumByEmployeeAndStatus(@Param("businessId") Long businessId,
                                                    @Param("fromTs") Instant fromTs,
                                                    @Param("toTs") Instant toTs);
}