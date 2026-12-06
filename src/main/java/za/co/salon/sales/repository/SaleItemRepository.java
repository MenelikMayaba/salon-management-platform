package za.co.salon.sales.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import za.co.salon.sales.entity.SaleItem;

import java.util.List;

public interface SaleItemRepository extends JpaRepository<SaleItem, Long> {

    List<SaleItem> findAllBySaleId(Long saleId);

    List<SaleItem> findAllBySaleIdIn(List<Long> saleIds);

    // Sales-report split (phase 8): net revenue (line total minus tax) per item type
    // over completed sales in range. Rows: (itemType, sumNet).
    @Query("SELECT i.itemType, SUM(i.lineTotal - i.taxAmount) FROM SaleItem i"
            + " JOIN Sale s ON i.saleId = s.id"
            + " WHERE s.businessId = :businessId AND s.status = za.co.salon.sales.entity.Sale.Status.COMPLETED"
            + " AND s.completedAt >= :fromTs AND s.completedAt < :toTs"
            + " GROUP BY i.itemType")
    java.util.List<Object[]> netByItemType(@Param("businessId") Long businessId,
                                           @Param("fromTs") Instant fromTs,
                                           @Param("toTs") Instant toTs);
}