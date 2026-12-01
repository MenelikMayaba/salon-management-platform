package za.co.salon.finance;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;
import za.co.salon.finance.entity.Account;
import za.co.salon.finance.entity.JournalEntry;
import za.co.salon.finance.entity.JournalEntryLine;
import za.co.salon.finance.repository.AccountRepository;
import za.co.salon.finance.repository.JournalEntryLineRepository;
import za.co.salon.finance.repository.JournalEntryRepository;
import za.co.salon.support.TestApiHelper;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Phase 7 tests #7 and #8: an expense posts its journal entry in the same
 * transaction, and voiding reverses it to zero. Written before implementation (RGR).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ExpenseIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JournalEntryRepository entryRepository;

    @Autowired
    private JournalEntryLineRepository lineRepository;

    @Autowired
    private AccountRepository accountRepository;

    @Test
    void expensePostsExactlyOneLinkedEntry() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("expense.post"));
        long businessId = api.createBusiness(token, "Expense Salon");
        long rentAccountId = accountIdOf(businessId, "5100");

        MvcResult created = mockMvc.perform(post("/api/v1/expenses")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expenseAccountId\":" + rentAccountId + ",\"description\":\"Rent November\""
                                + ",\"amount\":2000.0000,\"paymentMethod\":\"EFT\",\"expenseDate\":\"2026-11-28\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        String body = created.getResponse().getContentAsString();
        assertThat(body).contains("\"status\":\"POSTED\"");
        long expenseId = extractId(body);

        // R2000 rent paid by EFT: DR 5100 Rent Expense / CR 1010 Bank.
        JournalEntry entry = entryRepository
                .findByBusinessIdAndSourceTypeAndSourceId(businessId, "EXPENSE", expenseId)
                .orElseThrow(() -> new AssertionError("missing expense entry"));
        assertLines(entry, new String[][]{{"5100", "2000.0000", "0"}, {"1010", "0", "2000.0000"}});
    }

    @Test
    void voidedExpenseNetsLedgerToZero() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("expense.void"));
        long businessId = api.createBusiness(token, "Void Expense Salon");
        long rentAccountId = accountIdOf(businessId, "5100");

        MvcResult created = mockMvc.perform(post("/api/v1/expenses")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expenseAccountId\":" + rentAccountId + ",\"description\":\"Rent\""
                                + ",\"amount\":2000.0000,\"paymentMethod\":\"EFT\",\"expenseDate\":\"2026-11-28\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        long expenseId = extractId(created.getResponse().getContentAsString());

        MvcResult voided = mockMvc.perform(post("/api/v1/expenses/" + expenseId + "/void")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(voided.getResponse().getContentAsString()).contains("\"status\":\"VOIDED\"");

        JournalEntry original = entryRepository
                .findByBusinessIdAndSourceTypeAndSourceId(businessId, "EXPENSE", expenseId).orElseThrow();
        assertThat(original.getStatus()).isEqualTo(JournalEntry.Status.REVERSED);
        JournalEntry reversal = entryRepository
                .findByBusinessIdAndSourceTypeAndSourceId(businessId, "REVERSAL", original.getId())
                .orElseThrow(() -> new AssertionError("missing reversal entry"));

        BigDecimal debitTotal = BigDecimal.ZERO;
        BigDecimal creditTotal = BigDecimal.ZERO;
        List<JournalEntryLine> lines = lineRepository.findAllByJournalEntryId(original.getId());
        lines.addAll(lineRepository.findAllByJournalEntryId(reversal.getId()));
        for (JournalEntryLine line : lines) {
            debitTotal = debitTotal.add(line.getDebit());
            creditTotal = creditTotal.add(line.getCredit());
        }
        assertThat(debitTotal.compareTo(creditTotal)).as("voided expense nets to zero").isZero();
    }

    private long accountIdOf(long businessId, String code) {
        for (Account account : accountRepository.findAll()) {
            if (account.getBusinessId().longValue() == businessId && account.getAccountCode().equals(code)) {
                return account.getId();
            }
        }
        throw new AssertionError("account " + code + " not seeded");
    }

    private void assertLines(JournalEntry entry, String[][] expected) {
        List<JournalEntryLine> lines = lineRepository.findAllByJournalEntryId(entry.getId());
        assertThat(lines).hasSize(expected.length);
        Map<String, BigDecimal[]> byCode = new HashMap<>();
        for (JournalEntryLine line : lines) {
            Account account = accountRepository.findById(line.getAccountId()).orElseThrow();
            byCode.put(account.getAccountCode(), new BigDecimal[]{line.getDebit(), line.getCredit()});
        }
        for (String[] expectation : expected) {
            BigDecimal[] amounts = byCode.get(expectation[0]);
            assertThat(amounts).as("line for account " + expectation[0]).isNotNull();
            assertThat(amounts[0].compareTo(new BigDecimal(expectation[1]))).as("debit on " + expectation[0]).isZero();
            assertThat(amounts[1].compareTo(new BigDecimal(expectation[2]))).as("credit on " + expectation[0]).isZero();
        }
    }

    private long extractId(String json) {
        int index = json.indexOf("\"id\":");
        int start = index + 5;
        int end = start;
        while (end < json.length() && Character.isDigit(json.charAt(end))) {
            end++;
        }
        return Long.parseLong(json.substring(start, end));
    }
}
