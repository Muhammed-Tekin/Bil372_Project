package tr.edu.etu.bil372.store.model;

import java.math.BigDecimal;

/**
 * Bir başarım ve onu açan oyuncuların oranı; v_achievement_stats'ın bir satırı (S-11).
 *
 * @param unlockPct oyuna sahip olanların yüzde kaçının açtığı; sahibi yoksa null
 */
public record AchievementStat(
        int gameId,
        int achNo,
        String name,
        String description,
        int points,
        long owners,
        long unlocked,
        BigDecimal unlockPct) {
}
