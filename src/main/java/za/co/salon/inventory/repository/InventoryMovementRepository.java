package za.co.salon.inventory.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.salon.inventory.entity.InventoryMovement;

import java.util.List;

public interface InventoryMovementRepository extends JpaRepository<InventoryMovement, Long> {

    List<InventoryMovement> findAllByReferenceTypeAndReferenceId(String referenceType, Long referenceId);

    List<InventoryMovement> findAllByBusinessIdAndProductIdOrderByIdDesc(Long businessId, Long productId);

    Page<InventoryMovement> findAllByBusinessIdAndProductId(Long businessId, Long productId, Pageable pageable);

    boolean existsByBusinessIdAndProductId(Long businessId, Long productId);

    @Query("SELECT DISTINCT m.productId FROM InventoryMovement m"
            + " WHERE m.businessId = :businessId AND m.productId IN :productIds")
    List<Long> findProductIdsWithMovements(@Param("businessId") Long businessId,
                                           @Param("productIds") List<Long> productIds);
}
