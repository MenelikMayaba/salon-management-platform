package za.co.salon.sales.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.salon.sales.entity.Refund;

import java.util.List;

public interface RefundRepository extends JpaRepository<Refund, Long> {

    List<Refund> findAllBySaleId(Long saleId);

    List<Refund> findAllBySaleIdOrderByRefundedAtAsc(Long saleId);

    // Batch list-read-model aggregation. Row: (saleId, sumRefundAmount).
    @Query("SELECT r.saleId, SUM(r.amount) FROM Refund r"
            + " WHERE r.businessId = :businessId AND r.saleId IN :saleIds"
            + " GROUP BY r.saleId")
    List<Object[]> sumBySaleIds(@Param("businessId") Long businessId,
                                @Param("saleIds") List<Long> saleIds);
}
