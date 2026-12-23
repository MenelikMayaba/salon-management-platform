package za.co.salon.inventory.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import za.co.salon.inventory.entity.PurchasePayment;

import java.util.List;
import java.util.Optional;

public interface PurchasePaymentRepository extends JpaRepository<PurchasePayment, Long> {

    List<PurchasePayment> findAllByPurchaseIdOrderByReceivedAtAsc(Long purchaseId);

    List<PurchasePayment> findAllByPurchaseIdIn(List<Long> purchaseIds);

    Optional<PurchasePayment> findByBusinessIdAndIdempotencyKey(Long businessId, String idempotencyKey);
}
