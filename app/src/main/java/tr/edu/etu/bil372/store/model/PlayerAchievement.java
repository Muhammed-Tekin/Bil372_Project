package tr.edu.etu.bil372.store.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Bir oyunun başarımı ve oyuncunun durumu (FR-07). unlockedAt açılmamışsa null; unlockPct
 * oyuna sahip olanların yüzde kaçının açtığı (v_achievement_stats, S-11).
 */
public record PlayerAchievement(int achNo, String name, String description, int points,
                                LocalDateTime unlockedAt, BigDecimal unlockPct) {

    public boolean unlocked() {
        return unlockedAt != null;
    }
}
