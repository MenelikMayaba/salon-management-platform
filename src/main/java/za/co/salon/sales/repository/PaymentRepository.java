package za.co.salon.sales.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.salon.sales.entity.Payment;

import java.util.List;
import java.util.Optional;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

    List<Payment> findAllBySaleId(Long saleId);

    List<Payment> findAllBySaleIdOrderByReceivedAtAsc(Long saleId);

    Optional<Payment> findByBusinessIdAndIdempotencyKey(Long businessId, String idempotencyKey);

    // Batch list-read-model aggregation. Row: (saleId, sumSuccessfulPaymentAmount).
    @Query("SELECT p.saleId, SUM(p.amount) FROM Payment p"
            + " WHERE p.businessId = :businessId AND p.saleId IN :saleIds"
            + " AND p.status = za.co.salon.sales.entity.Payment.Status.SUCCESS"
            + " GROUP BY p.saleId")
    List<Object[]> sumSuccessfulBySaleIds(@Param("businessId") Long businessId,
                                          @Param("saleIds") List<Long> saleIds);
}
