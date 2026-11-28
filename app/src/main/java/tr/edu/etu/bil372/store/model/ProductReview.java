package tr.edu.etu.bil372.store.model;

import java.time.LocalDateTime;

/**
 * Ürün detayında gösterilen bir değerlendirme.
 *
 * @param username yazan oyuncu; hesabı pasifse null
 */
public record ProductReview(String username, boolean recommended, String body, LocalDateTime createdAt) {
}
