package tr.edu.etu.bil372.store.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Mağazadaki bir ürün; v_catalog'un bir satırı (docs/12, "v_catalog").
 *
 * @param baseGameId     DLC ise ana oyunun kimliği, oyunsa null
 * @param discountPct    aktif indirim yüzdesi; indirim yoksa 0
 * @param currentPrice   indirim uygulanmış güncel fiyat
 * @param discountEndsAt aktif indirimin bitişi; indirim yoksa null
 * @param genres         türlerin virgülle ayrılmış listesi (DLC'de ana oyununki)
 * @param recommendRatio tavsiye oranı (0–1); değerlendirme yoksa null
 */
public record CatalogItem(
        int productId,
        String title,
        String description,
        String productType,
        LocalDate releaseDate,
        int ageRating,
        int publisherId,
        String publisherName,
        Integer baseGameId,
        BigDecimal basePrice,
        int discountPct,
        BigDecimal currentPrice,
        LocalDateTime discountEndsAt,
        String genres,
        long reviewCount,
        BigDecimal recommendRatio) {

    public boolean isDlc() {
        return "DLC".equals(productType);
    }

    public boolean isDiscounted() {
        return discountPct > 0;
    }

    public String typeLabel() {
        return isDlc() ? "DLC" : "Oyun";
    }
}
