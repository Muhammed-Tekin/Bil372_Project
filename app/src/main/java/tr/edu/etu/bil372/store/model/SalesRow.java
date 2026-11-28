package tr.edu.etu.bil372.store.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;

/**
 * Yayıncı satış raporunun bir satırı (v_publisher_sales toplamı, FR-16). Aylık raporda
 * month dolu, productId/title boş; ürün raporlarında tersi.
 */
public record SalesRow(LocalDate month, Integer productId, String title, long unitsSold, BigDecimal grossRevenue,
                       long refundCount, BigDecimal refundedAmount, BigDecimal netRevenue, long discountedUnits,
                       BigDecimal discountedRevenue) {

    /** İade oranı, yüzde (ör. 2,5). Satış yoksa 0. */
    public BigDecimal refundRatePct() {
        return pct(refundCount, unitsSold);
    }

    /** İndirimle satılan adedin payı, yüzde. */
    public BigDecimal discountedSharePct() {
        return pct(discountedUnits, unitsSold);
    }

    private static BigDecimal pct(long part, long whole) {
        if (whole == 0) {
            return BigDecimal.ZERO;
        }
        return BigDecimal.valueOf(part * 100L).divide(BigDecimal.valueOf(whole), 1, RoundingMode.HALF_UP);
    }
}
