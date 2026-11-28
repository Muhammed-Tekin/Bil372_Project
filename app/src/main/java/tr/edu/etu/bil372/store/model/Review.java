package tr.edu.etu.bil372.store.model;

import java.time.LocalDateTime;

/** Oyuncunun kendi değerlendirmesi (FR-11, FR-12). gameTitle mağazadan kaldırılmış oyunda da dolu. */
public record Review(int reviewId, int gameId, String gameTitle, boolean recommended, String body,
                     LocalDateTime createdAt) {
}
