package tr.edu.etu.bil372.store.db;

/**
 * Uygulama rolleri. Adlar {@code users.user_type} değerleriyle aynıdır; her rol
 * db.properties'te kendi giriş rolüne (app_player, app_publisher, app_admin) bağlanır.
 */
public enum Role {
    PLAYER("player", "Oyuncu"),
    PUBLISHER("publisher", "Yayıncı"),
    ADMIN("admin", "Admin");

    private final String propertyPrefix;
    private final String displayName;

    Role(String propertyPrefix, String displayName) {
        this.propertyPrefix = propertyPrefix;
        this.displayName = displayName;
    }

    /** db.properties'teki anahtar öneki, ör. "player" → player.user, player.password */
    public String propertyPrefix() {
        return propertyPrefix;
    }

    public String displayName() {
        return displayName;
    }

    /** {@code users.user_type} değerinden rol; bilinmeyen değerde hata verir. */
    public static Role fromUserType(String userType) {
        return Role.valueOf(userType);
    }
}
