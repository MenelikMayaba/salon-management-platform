package za.co.salon.sales.dto;

import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

@Getter
@Setter
public class SaleResponse {

    private Long id;
    private Long customerId;
    private String saleNumber;
    private String status;
    private BigDecimal subtotal;
    private BigDecimal discountAmount;
    private BigDecimal taxAmount;
    private BigDecimal totalAmount;
    private Instant createdAt;
    private Instant completedAt;
    private BigDecimal paidAmount = BigDecimal.ZERO;
    private BigDecimal refundedAmount = BigDecimal.ZERO;
    private BigDecimal outstandingAmount = BigDecimal.ZERO;
    private List<SaleItemResponse> items;
    private List<PaymentResponse> payments;
    private List<RefundHistoryResponse> refunds;
}
