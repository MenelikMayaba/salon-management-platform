package za.co.salon.inventory;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import za.co.salon.inventory.repository.PurchasePaymentRepository;
import za.co.salon.support.TestApiHelper;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Same-purchase state transitions need the purchase row lock, unlike the WAC test for different purchases. */
@SpringBootTest
@AutoConfigureMockMvc
class ConcurrentPurchaseStateIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PurchasePaymentRepository paymentRepository;

    @Test
    void concurrentReceiveOfSamePurchaseAllowsOnlyOneSuccess() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("purchase.receive.race"));
        api.createBusiness(token, "Receive Race Salon");
        long supplierId = createSupplier(token);
        long productId = createProduct(token, true, true);
        long purchaseId = createPurchase(token, supplierId, productId);

        RaceResult result = runConcurrently(
                () -> postStatus(token, "/api/v1/purchases/" + purchaseId + "/receive", null),
                () -> postStatus(token, "/api/v1/purchases/" + purchaseId + "/receive", null));
        assertThat(result.successes()).as("exactly one receive may succeed").isEqualTo(1);
        assertThat(result.rejections()).as("the losing receive must be a controlled rejection").isEqualTo(1);
    }

    @Test
    void concurrentPaymentsSerializeAgainstOutstandingBalance() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("purchase.pay.race"));
        api.createBusiness(token, "Pay Race Salon");
        long supplierId = createSupplier(token);
        long productId = createProduct(token, true, true);
        long purchaseId = createPurchase(token, supplierId, productId);
        mockMvc.perform(post("/api/v1/purchases/" + purchaseId + "/receive")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
        String firstPayment = "{\"amount\":60,\"paymentMethod\":\"BANK\",\"idempotencyKey\":\"race-pay-1\"}";
        String secondPayment = "{\"amount\":60,\"paymentMethod\":\"BANK\",\"idempotencyKey\":\"race-pay-2\"}";

        RaceResult result = runConcurrently(
                () -> postStatus(token, "/api/v1/purchases/" + purchaseId + "/pay", firstPayment),
                () -> postStatus(token, "/api/v1/purchases/" + purchaseId + "/pay", secondPayment));
        assertThat(result.successes()).as("only one 60 payment fits the 100 total").isEqualTo(1);
        assertThat(result.rejections()).as("the losing payment must be rejected").isEqualTo(1);
    }

    @Test
    void concurrentSameKeyPaymentsProduceOnlyOnePaymentRow() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("purchase.pay.samekey"));
        api.createBusiness(token, "Same Key Race Salon");
        long supplierId = createSupplier(token);
        long productId = createProduct(token, true, true);
        long purchaseId = createPurchase(token, supplierId, productId);
        mockMvc.perform(post("/api/v1/purchases/" + purchaseId + "/receive")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
        String payment = "{\"amount\":60,\"paymentMethod\":\"BANK\",\"idempotencyKey\":\"same-race-key\"}";

        RaceResult result = runConcurrently(
                () -> postStatus(token, "/api/v1/purchases/" + purchaseId + "/pay", payment),
                () -> postStatus(token, "/api/v1/purchases/" + purchaseId + "/pay", payment));
        assertThat(result.successes()).as("both exact retries may report the original successful payment").isEqualTo(2);
        assertThat(paymentRepository.findAllByPurchaseIdOrderByReceivedAtAsc(purchaseId))
                .as("the retried key must create exactly one payment row")
                .hasSize(1);
    }

    private RaceResult runConcurrently(ThrowingCall first, ThrowingCall second) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        try {
            Future<Integer> a = pool.submit(() -> call(first, ready, go));
            Future<Integer> b = pool.submit(() -> call(second, ready, go));
            ready.await();
            go.countDown();
            return new RaceResult(a.get(), b.get());
        } finally {
            pool.shutdownNow();
        }
    }

    private int call(ThrowingCall call, CountDownLatch ready, CountDownLatch go) throws Exception {
        ready.countDown();
        go.await();
        return call.run();
    }

    private int postStatus(String token, String path, String body) throws Exception {
        var request = post(path).header("Authorization", "Bearer " + token);
        if (body != null) request.contentType(MediaType.APPLICATION_JSON).content(body);
        MvcResult result = mockMvc.perform(request).andReturn();
        return result.getResponse().getStatus();
    }

    private long createSupplier(String token) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/suppliers")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"BeautyWholesale\"}"))
                .andExpect(status().isCreated()).andReturn();
        return extractId(result.getResponse().getContentAsString());
    }

    private long createProduct(String token, boolean active, boolean tracked) throws Exception {
        MvcResult category = mockMvc.perform(post("/api/v1/product-categories")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Retail\"}"))
                .andExpect(status().isCreated()).andReturn();
        long categoryId = extractId(category.getResponse().getContentAsString());
        MvcResult product = mockMvc.perform(post("/api/v1/products")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"categoryId\":" + categoryId + ",\"name\":\"Shampoo\",\"sellingPrice\":150"
                                + ",\"trackInventory\":" + tracked + ",\"active\":" + active + "}"))
                .andExpect(status().isCreated()).andReturn();
        return extractId(product.getResponse().getContentAsString());
    }

    private long createPurchase(String token, long supplierId, long productId) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/purchases")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"supplierId\":" + supplierId + ",\"purchaseDate\":\"2026-11-28\""
                                + ",\"items\":[{\"productId\":" + productId + ",\"quantity\":2,\"unitCost\":50}]}"))
                .andExpect(status().isCreated()).andReturn();
        return extractId(result.getResponse().getContentAsString());
    }

    private long extractId(String json) {
        int index = json.indexOf("\"id\":");
        int start = index + 5;
        int end = start;
        while (end < json.length() && Character.isDigit(json.charAt(end))) end++;
        return Long.parseLong(json.substring(start, end));
    }

    private interface ThrowingCall { int run() throws Exception; }

    private record RaceResult(int first, int second) {
        int successes() { return (first == 200 ? 1 : 0) + (second == 200 ? 1 : 0); }
        int rejections() { return (first == 422 ? 1 : 0) + (second == 422 ? 1 : 0); }
    }
}
