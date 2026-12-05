package za.co.salon.finance.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.salon.finance.entity.JournalEntry;
import za.co.salon.finance.entity.JournalEntryLine;

import java.time.LocalDate;
import java.util.List;

public interface JournalEntryLineRepository extends JpaRepository<JournalEntryLine, Long> {

    List<JournalEntryLine> findAllByJournalEntryId(Long journalEntryId);

    /**
     * Reporting aggregation (phase 8): per-account debit/credit sums over POSTED and
     * REVERSED entries. REVERSED entries and their reversals both count - they net to
     * zero and the trail must not disappear (blueprint phase-8 business rules).
     * Joins across plain FK columns because the codebase deliberately uses no JPA
     * associations; JPQL JOIN ON handles that. Returns Object[] rows of
     * (accountCode, accountName, accountType, normalBalance, sumDebit, sumCredit).
     */
    @Query("SELECT a.accountCode, a.accountName, a.accountType, a.normalBalance, SUM(l.debit), SUM(l.credit)"
            + " FROM JournalEntryLine l"
            + " JOIN JournalEntry e ON l.journalEntryId = e.id"
            + " JOIN Account a ON l.accountId = a.id"
            + " WHERE e.businessId = :businessId AND e.status IN :statuses"
            + " AND e.postingDate >= :from AND e.postingDate <= :to"
            + " GROUP BY a.accountCode, a.accountName, a.accountType, a.normalBalance"
            + " ORDER BY a.accountCode")
    List<Object[]> sumByAccountInRange(@Param("businessId") Long businessId,
                                       @Param("statuses") List<JournalEntry.Status> statuses,
                                       @Param("from") LocalDate from,
                                       @Param("to") LocalDate to);

    /**
     * Cash-flow aggregation (phase 8): movements on the cash and bank accounts grouped
     * by the journal entry's source type. Debits on cash accounts are money in, credits
     * are money out. Returns Object[] rows of (sourceType, sumDebit, sumCredit).
     */
    @Query("SELECT e.sourceType, SUM(l.debit), SUM(l.credit)"
            + " FROM JournalEntryLine l"
            + " JOIN JournalEntry e ON l.journalEntryId = e.id"
            + " JOIN Account a ON l.accountId = a.id"
            + " WHERE e.businessId = :businessId AND e.status IN :statuses"
            + " AND e.postingDate >= :from AND e.postingDate <= :to"
            + " AND a.accountCode IN ('1000', '1010')"
            + " GROUP BY e.sourceType ORDER BY e.sourceType")
    List<Object[]> sumCashMovementsBySourceType(@Param("businessId") Long businessId,
                                                @Param("statuses") List<JournalEntry.Status> statuses,
                                                @Param("from") LocalDate from,
                                                @Param("to") LocalDate to);
}
