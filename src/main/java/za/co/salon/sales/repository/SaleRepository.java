package za.co.salon.sales.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import za.co.salon.sales.entity.Sale;

import java.util.Optional;

public interface SaleRepository extends JpaRepository<Sale, Long> {

    Optional<Sale> findByIdAndBusinessId(Long id, Long businessId);

    Page<Sale> findAllByBusinessId(Long businessId, Pageable pageable);

    // Sales-report aggregation (phase 8): completed-sale heads in a completedAt range.
    // Row: (saleCount, sumTotal, sumDiscount, sumTax).
    @Query("SELECT COUNT(s), SUM(s.totalAmount), SUM(s.discountAmount), SUM(s.taxAmount)"
            + " FROM Sale s WHERE s.businessId = :businessId AND s.status = za.co.salon.sales.entity.Sale.Status.COMPLETED"
            + " AND s.completedAt >= :fromTs AND s.completedAt < :toTs")
    List<Object[]> aggregateCompletedSales(@Param("businessId") Long businessId,
                                           @Param("fromTs") Instant fromTs,
                                           @Param("toTs") Instant toTs);
}
