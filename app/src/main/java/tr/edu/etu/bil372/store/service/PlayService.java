package tr.edu.etu.bil372.store.service;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;

import tr.edu.etu.bil372.store.db.Session;
import tr.edu.etu.bil372.store.model.LibraryItem;
import tr.edu.etu.bil372.store.repository.LibraryRepository;

/**
 * Oyun başlatma ve bitirme (FR-06). Oturum veritabanına yalnızca bittiğinde, tek bir
 * record_session() çağrısıyla yazılır (docs/12: start_session/end_session yok). Çalışan
 * oyun bellekte tutulur; ekrandan çıkılsa da sürer. Aynı anda tek oyun oynanır.
 *
 * <p>Başlangıç ve bitiş zamanı veritabanı sunucusunun saatinden alınır; record_session
 * bitişi sunucu saatiyle karşılaştırdığı için (GS015) bilgisayarın saati farklı olsa da
 * oturum reddedilmez. Oturumdaki kullanıcı değişirse çalışan oyun kaydedilmeden bırakılır;
 * çıkışta MainMenuController önce {@link #stopOnLogout()} çağırır.
 *
 * <p>start ve stop veritabanına gider; Background'ın tek thread'inde çağrılmalıdır (K-10).
 */
public final class PlayService {

    private static final Logger LOG = Logger.getLogger(PlayService.class.getName());

    /** Çalışan oyun: başlangıcı sunucu saatiyle, ekrandaki sayaç için de yerel monotonik saatle. */
    public record Running(int gameId, String title, LocalDateTime startedAt, long startedNanos) {
        public Duration elapsed() {
            return Duration.ofNanos(System.nanoTime() - startedNanos);
        }
    }

    /** Kaydedilen oturumun özeti. */
    public record Recorded(long sessionId, String title, Duration length) {
    }

    private static final LibraryRepository LIBRARY = new LibraryRepository();
    private static Running running;
    private static int ownerUserId = -1;

    private PlayService() {
    }

    /** Oturumdaki oyuncunun çalışan oyunu. */
    public static synchronized Optional<Running> running() {
        ensureOwner();
        return Optional.ofNullable(running);
    }

    /**
     * Oyunu başlatır. DLC başlatılamaz; başka bir oyun çalışıyorsa IllegalStateException
     * (mesajı ekranda gösterilir).
     */
    public static synchronized Running start(LibraryItem item) throws SQLException {
        ensureOwner();
        if (!item.isGame()) {
            throw new IllegalStateException("DLC ayrı başlatılmaz; ana oyunu başlatın.");
        }
        if (running != null) {
            throw new IllegalStateException("Önce \"" + running.title() + "\" oyununu bitirin.");
        }
        LocalDateTime now = LIBRARY.serverNow(connection());
        running = new Running(item.productId(), item.title(), now, System.nanoTime());
        LOG.info(() -> "Oyun başladı: " + item.title() + " (" + item.productId() + ")");
        return running;
    }

    /**
     * Çalışan oyunu bitirir ve oturumu yazar. İş kuralı hatasında (oyun bu arada iade
     * edilip kütüphaneden çıktıysa 23503, zaman geçersizse GS015) oturum yazılamaz ve
     * oyun bırakılır; bağlantı hatası gibi diğer hatalarda oyun çalışmaya devam eder,
     * "Bitir" tekrar denenebilir.
     */
    public static synchronized Recorded stop() throws SQLException {
        ensureOwner();
        if (running == null) {
            throw new IllegalStateException("Çalışan bir oyun yok.");
        }
        Running r = running;
        Connection c = connection();
        try {
            LocalDateTime end = LIBRARY.serverNow(c);
            if (!end.isAfter(r.startedAt())) {
                // Aynı mikro saniyede bitirme; play_sessions CHECK (end_time > start_time)
                end = r.startedAt().plusNanos(1_000);
            }
            long id = LIBRARY.recordSession(c, r.gameId(), r.startedAt(), end);
            running = null;
            Duration length = Duration.between(r.startedAt(), end);
            LOG.info(() -> "Oturum kaydedildi: " + r.title() + ", " + length.toSeconds() + " sn (" + id + ")");
            return new Recorded(id, r.title(), length);
        } catch (SQLException e) {
            String state = e.getSQLState() == null ? "" : e.getSQLState();
            if (state.startsWith("GS") || state.startsWith("23")) {
                running = null;
            }
            throw e;
        }
    }

    /** Çıkışta çağrılır: oyun çalışıyorsa oturumu yazmayı dener; hata çıkışı engellemez. */
    public static synchronized void stopOnLogout() {
        if (running == null || ownerUserId != Session.current().userId()) {
            return;
        }
        try {
            stop();
        } catch (SQLException | RuntimeException e) {
            LOG.log(Level.WARNING, "Çıkışta oturum kaydedilemedi", e);
            running = null;
        }
    }

    /** Oyun başka bir kullanıcıya aitse bırakır. Her erişimde çağrılır. */
    private static void ensureOwner() {
        int current = Session.current().userId();
        if (current != ownerUserId) {
            running = null;
            ownerUserId = current;
        }
    }

    private static Connection connection() {
        return Session.current().connection();
    }
}
