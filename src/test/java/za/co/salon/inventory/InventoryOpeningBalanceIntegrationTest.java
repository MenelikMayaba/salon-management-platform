package za.co.salon.inventory;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import za.co.salon.inventory.entity.InventoryMovement;
import za.co.salon.inventory.entity.ProductStockBalance;
import za.co.salon.inventory.repository.InventoryMovementRepository;
import za.co.salon.inventory.repository.ProductStockBalanceRepository;
import za.co.salon.support.TestApiHelper;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Opening stock is a once-only inventory event, not an editable product field:
 * it must write the immutable movement and the balancing ledger entry in the
 * same business transaction. Written before implementation (RGR).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class InventoryOpeningBalanceIntegrationTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ProductStockBalanceRepository balanceRepository;

    @Autowired
    private InventoryMovementRepository movementRepository;

    @Autowired
    private JournalEntryRepository journalEntryRepository;

    @Autowired
    private JournalEntryLineRepository journalEntryLineRepository;

    @Autowired
    private AccountRepository accountRepository;

    @Test
    void productCreationWithOpeningStockWritesMovementAndBalancedOpeningEntry() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("opening.create"));
        long businessId = api.createBusiness(token, "Opening Create Salon");
        long categoryId = createCategory(token, "Retail");

        MvcResult created = mockMvc.perform(post("/api/v1/products")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"categoryId\":" + categoryId
                                + ",\"name\":\"Opening shampoo\",\"sellingPrice\":99.0000"
                                + ",\"trackInventory\":true,\"openingQuantity\":12,\"openingUnitCost\":45.5000}"))
                .andExpect(status().isCreated())
                .andReturn();
        long productId = extractId(created.getResponse().getContentAsString());

        assertBalance(businessId, productId, "12.0000", "45.5000");
        assertOpeningMovement(businessId, productId, "12.0000", "45.5000");
        assertOpeningJournal(businessId, productId, new BigDecimal("546.0000"));

        MvcResult valuation = mockMvc.perform(get("/api/v1/reports/inventory")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode report = objectMapper.readTree(valuation.getResponse().getContentAsString());
        assertThat(report.get("variance").decimalValue().compareTo(BigDecimal.ZERO))
                .as("opening stock must not bypass the ledger").isZero();
    }

    @Test
    void invalidOpeningStockProductCreateRequestsAreRejected() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("opening.create.invalid"));
        api.createBusiness(token, "Invalid Opening Create Salon");
        long categoryId = createCategory(token, "Retail");

        assertProductOpeningCreateRejected(token,
                "{\"categoryId\":" + categoryId
                        + ",\"name\":\"Missing cost\",\"sellingPrice\":99.0000"
                        + ",\"trackInventory\":true,\"openingQuantity\":5,\"openingUnitCost\":0}");
        assertProductOpeningCreateRejected(token,
                "{\"categoryId\":" + categoryId
                        + ",\"name\":\"Missing quantity\",\"sellingPrice\":99.0000"
                        + ",\"trackInventory\":true,\"openingQuantity\":0,\"openingUnitCost\":40}");
        assertProductOpeningCreateRejected(token,
                "{\"categoryId\":" + categoryId
                        + ",\"name\":\"Negative quantity\",\"sellingPrice\":99.0000"
                        + ",\"trackInventory\":true,\"openingQuantity\":-1,\"openingUnitCost\":40}");
        assertProductOpeningCreateRejected(token,
                "{\"categoryId\":" + categoryId
                        + ",\"name\":\"Nontracked opening\",\"sellingPrice\":99.0000"
                        + ",\"trackInventory\":false,\"openingQuantity\":5,\"openingUnitCost\":40}");
    }

    @Test
    void productUpdateDoesNotChangeOpeningStockOrWriteAnotherMovement() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("opening.update"));
        long businessId = api.createBusiness(token, "Opening Update Salon");
        long categoryId = createCategory(token, "Retail");
        MvcResult created = mockMvc.perform(post("/api/v1/products")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"categoryId\":" + categoryId
                                + ",\"name\":\"Update shampoo\",\"sellingPrice\":99.0000"
                                + ",\"trackInventory\":true,\"openingQuantity\":5,\"openingUnitCost\":20.0000}"))
                .andExpect(status().isCreated())
                .andReturn();
        long productId = extractId(created.getResponse().getContentAsString());

        mockMvc.perform(put("/api/v1/products/" + productId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"categoryId\":" + categoryId
                                + ",\"name\":\"Update shampoo renamed\",\"sellingPrice\":110.0000"
                                + ",\"reorderLevel\":2,\"trackInventory\":true,\"active\":true}"))
                .andExpect(status().isOk());

        assertBalance(businessId, productId, "5.0000", "20.0000");
        assertThat(movementRepository.findAllByBusinessIdAndProductIdOrderByIdDesc(businessId, productId))
                .as("catalogue update must never write inventory movements").hasSize(1);
    }

    @Test
    void openingBalanceEndpointStocksExistingZeroProductOnlyOnce() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("opening.existing"));
        long businessId = api.createBusiness(token, "Opening Existing Salon");
        long productId = createProduct(token, "Existing shampoo", true);

        mockMvc.perform(post("/api/v1/inventory/opening-balances")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":" + productId
                                + ",\"quantity\":10,\"unitCost\":40.0000}"))
                .andExpect(status().isCreated());

        assertBalance(businessId, productId, "10.0000", "40.0000");
        assertOpeningMovement(businessId, productId, "10.0000", "40.0000");
        assertOpeningJournal(businessId, productId, new BigDecimal("400.0000"));

        MvcResult repeated = mockMvc.perform(post("/api/v1/inventory/opening-balances")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":" + productId
                                + ",\"quantity\":10,\"unitCost\":40.0000}"))
                .andReturn();
        assertThat(repeated.getResponse().getStatus()).isEqualTo(422);
        assertThat(movementRepository.findAllByBusinessIdAndProductIdOrderByIdDesc(businessId, productId))
                .as("a repeated opening balance must not write a second movement").hasSize(1);
    }

    @Test
    void openingBalanceValidationRejectsInvalidInput() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("opening.validation"));
        api.createBusiness(token, "Opening Validation Salon");
        long trackedProductId = createProduct(token, "Tracked product", true);
        long nonTrackedProductId = createProduct(token, "Non-tracked product", false);

        assertOpeningRejected(token, trackedProductId, "0", "40.0000");
        assertOpeningRejected(token, trackedProductId, "-1", "40.0000");
        assertOpeningRejected(token, trackedProductId, "5", "0");
        assertOpeningRejected(token, nonTrackedProductId, "5", "40.0000");
        assertOpeningMalformedRejected(token,
                "{\"quantity\":5,\"unitCost\":40.0000}");
        assertOpeningMalformedRejected(token,
                "{\"productId\":" + trackedProductId + ",\"unitCost\":40.0000}");
        assertOpeningMalformedRejected(token,
                "{\"productId\":" + trackedProductId + ",\"quantity\":5}");
    }

    @Test
    void openingBalanceRequiresOwnerOrManager() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String ownerToken = api.registerUser(TestApiHelper.uniqueEmail("opening.role.owner"));
        api.createBusiness(ownerToken, "Opening Role Salon");
        long productId = createProduct(ownerToken, "Role shampoo", true);
        String receptionistEmail = TestApiHelper.uniqueEmail("opening.role.rec");
        String receptionistToken = api.registerUser(receptionistEmail);
        api.addMember(ownerToken, receptionistEmail, "RECEPTIONIST");

        MvcResult result = mockMvc.perform(post("/api/v1/inventory/opening-balances")
                        .header("Authorization", "Bearer " + receptionistToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":" + productId
                                + ",\"quantity\":5,\"unitCost\":40.0000}"))
                .andReturn();
        assertThat(result.getResponse().getStatus()).isIn(401, 403);
    }

    @Test
    void inventoryBalancesArePagedAndExcludeNonTrackedProducts() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("inventory.paged"));
        api.createBusiness(token, "Inventory Paged Salon");
        createProduct(token, "Tracked product", true);
        createProduct(token, "Non-tracked product", false);

        MvcResult result = mockMvc.perform(get("/api/v1/inventory?page=0&size=10&sort=id,desc")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode page = objectMapper.readTree(result.getResponse().getContentAsString());
        assertThat(page.has("content")).as("inventory balances must use the standard page shape").isTrue();
        assertThat(page.get("totalElements").asLong()).isEqualTo(1);
        assertThat(page.get("totalPages").asInt()).isEqualTo(1);
        JsonNode item = page.get("content").get(0);
        assertThat(item.get("productName").asText()).isEqualTo("Tracked product");
        assertThat(item.has("active")).isTrue();
        assertThat(item.has("stockValue")).isTrue();
        assertThat(item.get("openingBalanceEligible").asBoolean())
                .as("a tracked zero-stock product with no movements is eligible for opening stock").isTrue();
    }

    @Test
    void zeroQuantityAfterMovementsIsNotOpeningBalanceEligible() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("opening.eligibility"));
        long businessId = api.createBusiness(token, "Opening Eligibility Salon");
        long productId = createProduct(token, "Counted shampoo", true);
        seedStock(businessId, productId, "2.0000", "30.0000");
        mockMvc.perform(post("/api/v1/inventory/adjustments")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":" + productId
                                + ",\"quantityChange\":-2,\"movementType\":\"DAMAGE\"}"))
                .andExpect(status().isCreated());

        MvcResult result = mockMvc.perform(get("/api/v1/inventory?page=0&size=10&sort=id,desc")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode page = objectMapper.readTree(result.getResponse().getContentAsString());
        JsonNode item = page.get("content").get(0);
        assertThat(item.get("quantityOnHand").decimalValue().compareTo(BigDecimal.ZERO)).isZero();
        assertThat(item.get("openingBalanceEligible").asBoolean())
                .as("zero after damage is movement history, not an unset opening balance").isFalse();
    }

    @Test
    void movementHistoryIsPagedAndCrossTenantProductIsNotExposed() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("movement.paged"));
        long businessId = api.createBusiness(token, "Movement Paged Salon");
        long productId = createProduct(token, "Movement shampoo", true);
        seedStock(businessId, productId, "2.0000", "30.0000");
        mockMvc.perform(post("/api/v1/inventory/adjustments")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":" + productId
                                + ",\"quantityChange\":1,\"movementType\":\"STOCK_ADJUSTMENT\"}"))
                .andExpect(status().isCreated());

        MvcResult result = mockMvc.perform(get("/api/v1/inventory/" + productId
                        + "/movements?page=0&size=10&sort=id,desc")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode page = objectMapper.readTree(result.getResponse().getContentAsString());
        assertThat(page.has("content")).as("movement history must use the standard page shape").isTrue();
        assertThat(page.get("totalElements").asLong()).isEqualTo(1);
        assertThat(page.get("content").get(0).get("movementType").asText()).isEqualTo("STOCK_ADJUSTMENT");

        String foreignToken = api.registerUser(TestApiHelper.uniqueEmail("movement.foreign"));
        api.createBusiness(foreignToken, "Foreign Movement Salon");
        MvcResult foreign = mockMvc.perform(get("/api/v1/inventory/" + productId + "/movements")
                        .header("Authorization", "Bearer " + foreignToken))
                .andReturn();
        assertThat(foreign.getResponse().getStatus()).isEqualTo(404);
    }

    private void assertBalance(long businessId, long productId, String quantity, String averageCost) {
        Optional<ProductStockBalance> found = balanceRepository.findByBusinessIdAndProductId(businessId, productId);
        assertThat(found).isPresent();
        ProductStockBalance balance = found.get();
        assertThat(balance.getQuantityOnHand().compareTo(new BigDecimal(quantity))).isZero();
        assertThat(balance.getAverageUnitCost().compareTo(new BigDecimal(averageCost))).isZero();
    }

    private void assertOpeningMovement(long businessId, long productId, String quantity, String unitCost) {
        List<InventoryMovement> movements = movementRepository
                .findAllByBusinessIdAndProductIdOrderByIdDesc(businessId, productId);
        assertThat(movements).hasSize(1);
        InventoryMovement movement = movements.get(0);
        assertThat(movement.getMovementType()).isEqualTo(InventoryMovement.MovementType.OPENING_BALANCE);
        assertThat(movement.getQuantityChange().compareTo(new BigDecimal(quantity))).isZero();
        assertThat(movement.getUnitCost().compareTo(new BigDecimal(unitCost))).isZero();
        assertThat(movement.getReferenceType()).isEqualTo("PRODUCT");
        assertThat(movement.getReferenceId()).isEqualTo(productId);
    }

    private void assertOpeningJournal(long businessId, long productId, BigDecimal expectedValue) {
        Optional<JournalEntry> foundEntry = journalEntryRepository
                .findByBusinessIdAndSourceTypeAndSourceId(businessId, "PRODUCT_OPENING_BALANCE", productId);
        assertThat(foundEntry).isPresent();
        List<JournalEntryLine> lines = journalEntryLineRepository.findAllByJournalEntryId(foundEntry.get().getId());
        assertThat(lines).hasSize(2);

        Map<Long, String> accountCodes = new HashMap<>();
        for (Account account : accountRepository.findAllByBusinessId(businessId)) {
            accountCodes.put(account.getId(), account.getAccountCode());
        }
        boolean inventoryDebitFound = false;
        boolean equityCreditFound = false;
        for (JournalEntryLine line : lines) {
            String accountCode = accountCodes.get(line.getAccountId());
            if ("1200".equals(accountCode)
                    && line.getDebit().compareTo(expectedValue) == 0
                    && line.getCredit().compareTo(BigDecimal.ZERO) == 0) {
                inventoryDebitFound = true;
            }
            if ("3000".equals(accountCode)
                    && line.getCredit().compareTo(expectedValue) == 0
                    && line.getDebit().compareTo(BigDecimal.ZERO) == 0) {
                equityCreditFound = true;
            }
        }
        assertThat(inventoryDebitFound).as("opening value must debit Inventory 1200").isTrue();
        assertThat(equityCreditFound).as("opening value must credit Owner's Equity 3000").isTrue();
    }

    private void assertProductOpeningCreateRejected(String token, String body) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/products")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(422);
    }

    private void assertOpeningRejected(String token, long productId, String quantity, String unitCost) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/inventory/opening-balances")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":" + productId
                                + ",\"quantity\":" + quantity + ",\"unitCost\":" + unitCost + "}"))
                .andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(422);
    }

    private void assertOpeningMalformedRejected(String token, String body) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/inventory/opening-balances")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(400);
    }

    private long createCategory(String token, String name) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/product-categories")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name + "\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return extractId(result.getResponse().getContentAsString());
    }

    private long createProduct(String token, String name, boolean trackInventory) throws Exception {
        long categoryId = createCategory(token, "Retail " + name);
        MvcResult result = mockMvc.perform(post("/api/v1/products")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"categoryId\":" + categoryId + ",\"name\":\"" + name
                                + "\",\"sellingPrice\":99.0000,\"trackInventory\":" + trackInventory + "}"))
                .andExpect(status().isCreated())
                .andReturn();
        return extractId(result.getResponse().getContentAsString());
    }

    private void seedStock(long businessId, long productId, String quantity, String averageCost) {
        Optional<ProductStockBalance> found = balanceRepository.findByBusinessIdAndProductId(businessId, productId);
        assertThat(found).isPresent();
        ProductStockBalance balance = found.get();
        balance.setQuantityOnHand(new BigDecimal(quantity));
        balance.setAverageUnitCost(new BigDecimal(averageCost));
        balanceRepository.save(balance);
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
