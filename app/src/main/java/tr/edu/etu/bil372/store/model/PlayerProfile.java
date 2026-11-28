package tr.edu.etu.bil372.store.model;

import java.math.BigDecimal;

/** Profil özeti (v_player_profile satırı, FR-12). */
public record PlayerProfile(int playerId, String username, String country, Integer age, BigDecimal walletBalance,
                            int level, long gameCount, long totalPlayMinutes, long achievementCount,
                            long achievementPoints, long friendCount, long reviewCount) {
}
