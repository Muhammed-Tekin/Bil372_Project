package tr.edu.etu.bil372.store.model;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Yayıncının ürün listesindeki bir satır (FR-13, FR-14). activeDiscountPct şu an geçerli
 * indirim yoksa 0. Mağazadan kaldırılmış ürünler de gelir (listed = false).
 */
public record PublisherProduct(int productId, String title, String productType, BigDecimal basePrice,
                               LocalDate releaseDate, int ageRating, boolean listed, Integer baseGameId,
                               String baseGameTitle, int activeDiscountPct) {

    public boolean isGame() {
        return "GAME".equals(productType);
    }

    public String typeLabel() {
        return isGame() ? "Oyun" : "DLC";
    }

    @Override
    public String toString() {
        return title;
    }
}
