package za.co.salon.schema;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Phase 9 index pass: every index the phase-09 doc mandates must exist in the real
 * database, verified through information_schema rather than assumed from entity
 * declarations (auto-DDL does not reliably emit indexes on pre-existing tables -
 * the phase-6/8 lesson this project keeps relearning). Written before applying
 * the missing indexes (RGR).
 */
@SpringBootTest
class IndexPassIntegrationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void journalEntriesIndexesExist() {
        assertIndexOnColumns("journal_entries", "business_id", "status");
        assertIndexOnColumns("journal_entries", "business_id", "posting_date");
        assertIndexOnColumns("journal_entries", "business_id", "source_type", "source_id");
    }

    @Test
    void journalEntryLinesIndexesExist() {
        assertIndexOnColumns("journal_entry_lines", "business_id", "journal_entry_id");
        assertIndexOnColumns("journal_entry_lines", "account_id");
    }

    @Test
    void salesIndexesExist() {
        assertIndexOnColumns("sales", "business_id", "status");
        assertIndexOnColumns("sales", "business_id", "created_at");
    }

    @Test
    void saleItemsIndexesExist() {
        assertIndexOnColumns("sale_items", "business_id", "sale_id");
        assertIndexOnColumns("sale_items", "business_id", "product_id");
        assertIndexOnColumns("sale_items", "business_id", "service_id");
    }

    @Test
    void operationalIndexesExist() {
        assertIndexOnColumns("inventory_movements", "business_id", "product_id");
        assertIndexOnColumns("payments", "business_id", "sale_id");
        assertIndexOnColumns("commissions", "business_id", "employee_id");
        assertIndexOnColumns("audit_logs", "business_id", "created_at");
    }

    /**
     * An index qualifies when its leading columns match exactly - a wider index
     * with the right prefix serves the same lookups, so column position matters,
     * not total width.
     */
    private void assertIndexOnColumns(String table, String... leadingColumns) {
        List<String> indexNames = jdbcTemplate.queryForList(
                "SELECT DISTINCT index_name FROM information_schema.statistics"
                        + " WHERE table_schema = DATABASE() AND table_name = ?",
                String.class, table);

        boolean found = false;
        for (String indexName : indexNames) {
            List<String> columns = jdbcTemplate.queryForList(
                    "SELECT column_name FROM information_schema.statistics"
                            + " WHERE table_schema = DATABASE() AND table_name = ? AND index_name = ?"
                            + " ORDER BY seq_in_index",
                    String.class, table, indexName);
            if (leadingMatches(columns, leadingColumns)) {
                found = true;
                break;
            }
        }
        assertThat(found)
                .as("index on %s(%s) exists; actual indexes: %s", table, String.join(",", leadingColumns), indexNames)
                .isTrue();
    }

    private boolean leadingMatches(List<String> actualColumns, String[] required) {
        if (actualColumns.size() < required.length) {
            return false;
        }
        for (int i = 0; i < required.length; i++) {
            if (!actualColumns.get(i).equalsIgnoreCase(required[i])) {
                return false;
            }
        }
        return true;
    }
}
