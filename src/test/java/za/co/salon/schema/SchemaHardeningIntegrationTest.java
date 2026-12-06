package za.co.salon.schema;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Phase 9 tests #4 and #6: the production-critical indexes exist in the schema, and
 * the manually-added CHECK constraints reject row shapes the service layer already
 * forbids - defense in depth, verified at the database itself.
 * Written before the drill evidence (RGR where meaningful).
 */
@SpringBootTest
@Transactional
class SchemaHardeningIntegrationTest {

    @Autowired
    private EntityManager entityManager;

    @Test
    void productionCriticalIndexesExist() {
        assertIndexExists("journal_entries", "idx_journal_entries_biz_posting_date");
        assertIndexExists("journal_entries", "idx_journal_entries_biz_status");
    }

    private void assertIndexExists(String table, String indexName) {
        List<?> rows = entityManager.createNativeQuery(
                        "SELECT DISTINCT index_name FROM information_schema.statistics"
                                + " WHERE table_schema = DATABASE() AND table_name = :table AND index_name = :name")
                .setParameter("table", table)
                .setParameter("name", indexName)
                .getResultList();
        assertThat(rows).as("index " + indexName + " on " + table).hasSize(1);
    }

    @Test
    void saleItemsXorConstraintRejectsBothReferences() {
        // Both service_id AND product_id populated: the combined-checkout invariant
        // forbids it no matter how the row arrives.
        Exception exception = assertThrows(Exception.class, () ->
                entityManager.createNativeQuery(
                                "INSERT INTO sale_items (business_id, sale_id, item_type, service_id, product_id, description_snapshot,"
                                        + " quantity, unit_price, discount_amount, tax_amount, line_total, created_at)"
                                        + " VALUES (1, 1, 'SERVICE', 1, 1, 'x', 1, 100, 0, 0, 100, NOW(6))")
                        .executeUpdate());
        assertThat(causeChain(exception)).contains("chk_sale_items_xor");
    }

    @Test
    void saleItemsXorConstraintRejectsMismatchedType() {
        // service_id populated on a PRODUCT row: populated but mismatched is still a violation.
        Exception exception = assertThrows(Exception.class, () ->
                entityManager.createNativeQuery(
                                "INSERT INTO sale_items (business_id, sale_id, item_type, service_id, product_id, description_snapshot,"
                                        + " quantity, unit_price, discount_amount, tax_amount, line_total, created_at)"
                                        + " VALUES (1, 1, 'PRODUCT', 1, NULL, 'x', 1, 100, 0, 0, 100, NOW(6))")
                        .executeUpdate());
        assertThat(causeChain(exception)).contains("chk_sale_items_xor");
    }

    @Test
    void journalLinesXorRejectsDoubleEntry() {
        Exception exception = assertThrows(Exception.class, () ->
                entityManager.createNativeQuery(
                                "INSERT INTO journal_entry_lines (business_id, journal_entry_id, account_id, debit, credit)"
                                        + " VALUES (1, 1, 1, 100, 100)")
                        .executeUpdate());
        assertThat(causeChain(exception)).contains("chk_journal_lines_xor");
    }

    @Test
    void journalLinesXorRejectsNeitherEntry() {
        Exception exception = assertThrows(Exception.class, () ->
                entityManager.createNativeQuery(
                                "INSERT INTO journal_entry_lines (business_id, journal_entry_id, account_id, debit, credit)"
                                        + " VALUES (1, 1, 1, 0, 0)")
                        .executeUpdate());
        assertThat(causeChain(exception)).contains("chk_journal_lines_xor");
    }

    private String causeChain(Throwable throwable) {
        StringBuilder chain = new StringBuilder();
        Throwable current = throwable;
        while (current != null) {
            chain.append(current.getMessage()).append(" ");
            current = current.getCause();
        }
        return chain.toString();
    }
}
