package tr.edu.etu.bil372.store.service;

import java.sql.SQLException;
import java.util.List;

import tr.edu.etu.bil372.store.db.Session;
import tr.edu.etu.bil372.store.model.AchievementGame;
import tr.edu.etu.bil372.store.model.LibraryItem;
import tr.edu.etu.bil372.store.model.PlayerAchievement;
import tr.edu.etu.bil372.store.repository.LibraryRepository;

/** Kütüphane listesi (FR-06) ve başarımlarım (FR-07). Oyun başlatma ve bitirme PlayService'tedir. */
public class LibraryService {

    private final LibraryRepository library = new LibraryRepository();

    public List<LibraryItem> items() throws SQLException {
        return library.items(Session.current().connection());
    }

    /** Kütüphanedeki oyunlar ve başarım ilerlemesi (FR-07). */
    public List<AchievementGame> achievementGames() throws SQLException {
        return library.achievementGames(Session.current().connection());
    }

    /** Oyunun başarımları: açılanlar önce, nadirlik yüzdesiyle. */
    public List<PlayerAchievement> achievements(int gameId) throws SQLException {
        return library.achievements(Session.current().connection(), gameId);
    }
}
