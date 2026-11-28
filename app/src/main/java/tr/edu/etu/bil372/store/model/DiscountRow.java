package tr.edu.etu.bil372.store.model;

import java.time.LocalDateTime;

/** Bir ürünün indirimi (discounts satırı, FR-14) ve şu ana göre durumu. */
public record DiscountRow(int discountId, int productId, int percent, LocalDateTime startAt, LocalDateTime endAt,
                          Status status) {

    public enum Status {
        ACTIVE("Geçerli"), UPCOMING("Başlamadı"), PAST("Bitti");

        private final String label;

        Status(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }
}
