package tr.edu.etu.bil372.store.model;

import java.time.LocalDateTime;

/** Kullanıcı yönetimi ekranındaki bir kullanıcı (FR-17). companyName yalnızca yayıncılarda dolu. */
public record UserRow(int userId, String username, String email, String userType, String country,
                      LocalDateTime createdAt, boolean active, String companyName) {

    public String typeLabel() {
        return switch (userType) {
            case "PLAYER" -> "Oyuncu";
            case "PUBLISHER" -> "Yayıncı";
            case "ADMIN" -> "Admin";
            default -> userType;
        };
    }
}
