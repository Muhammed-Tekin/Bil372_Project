package tr.edu.etu.bil372.store.model;

/**
 * Yayıncının oyunundaki bir başarım (FR-15). Kaç oyuncunun açtığı burada yok: yayıncı
 * player_achievements'ı okuyamaz (kişisel veri, 02_roles.sql).
 */
public record PublisherAchievement(int gameId, int achNo, String name, String description, int points) {
}
