package za.co.salon.reporting.dto;

import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Cash movements by source type over a posting-date range. Deliberately NOT a formal
 * IAS 7 cash-flow statement - v1 classifies purely by which cash account was touched
 * and which workflow posted the entry (blueprint phase-8 documented simplification).
 */
@Getter
@Setter
public class CashFlowResponse {

    private LocalDate from;
    private LocalDate to;
    private Instant generatedAt;
    private String note = "Cash movements by source type on accounts 1000/1010 - not a formal IAS 7 statement";
    private List<CashFlowLine> lines = new ArrayList<>();
    private BigDecimal totalInflow = BigDecimal.ZERO;
    private BigDecimal totalOutflow = BigDecimal.ZERO;
    private BigDecimal netCashMovement = BigDecimal.ZERO;

    @Getter
    @Setter
    public static class CashFlowLine {
        private String sourceType;
        private BigDecimal inflow = BigDecimal.ZERO;
        private BigDecimal outflow = BigDecimal.ZERO;
        private BigDecimal net = BigDecimal.ZERO;
    }
}
