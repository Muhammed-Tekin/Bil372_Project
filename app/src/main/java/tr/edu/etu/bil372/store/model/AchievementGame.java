package tr.edu.etu.bil372.store.model;

/** Başarımlarım ekranındaki bir oyun: başarım sayısı, açılan ve kazanılan puan (FR-07). */
public record AchievementGame(int gameId, String title, int total, int unlocked, int earnedPoints, int totalPoints) {

    /** "12 / 30" */
    public String progressLabel() {
        return unlocked + " / " + total;
    }
}
