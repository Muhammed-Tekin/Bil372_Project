package tr.edu.etu.bil372.store.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.text.NumberFormat;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

import tr.edu.etu.bil372.store.db.Session;
import tr.edu.etu.bil372.store.model.AnalyticQuery;
import tr.edu.etu.bil372.store.model.BenchmarkJob;
import tr.edu.etu.bil372.store.model.PlanComparison;
import tr.edu.etu.bil372.store.model.QueryResult;
import tr.edu.etu.bil372.store.repository.ReportRepository;
import tr.edu.etu.bil372.store.repository.ReportRepository.Rows;
import tr.edu.etu.bil372.store.repository.ReportRepository.SampleValues;

/**
 * Analitik raporlar (FR-19) ve performans karşılaştırması (FR-20). Sorgular sabittir:
 * 7 analitik sorgu uygulamanın kaynaklarındaki sql/queries/qN.sql dosyalarından okunur
 * (06_queries.sql ile aynı), tekil aramalar bu sınıftadır (07_index_benchmark.sql ile aynı
 * işler). Kullanıcı SQL yazamaz. Bütün çağrılar Background'ın tek thread'inde çalışmalıdır
 * (K-10); analitik sorgular tam veride 0,3–6 sn sürer.
 */
public class ReportService {

    private static final int QUERY_COUNT = 7;
    private static final Locale TR = Locale.forLanguageTag("tr");
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy");

    private static List<AnalyticQuery> queries;

    private final ReportRepository reports = new ReportRepository();

    /** 7 analitik sorgu; dosyalar ilk çağrıda bir kez okunur (veritabanına gitmez). */
    public static synchronized List<AnalyticQuery> queries() {
        if (queries == null) {
            List<AnalyticQuery> list = new ArrayList<>();
            for (int no = 1; no <= QUERY_COUNT; no++) {
                String text = readResource("/sql/queries/q" + no + ".sql");
                list.add(new AnalyticQuery(no, comment(text, "Soru:"), stripSemicolon(text)));
            }
            queries = List.copyOf(list);
        }
        return queries;
    }

    /** Sorguyu çalıştırır; hücreler Türkçe biçimlenir (binlik nokta, ondalık virgül). */
    public QueryResult run(AnalyticQuery query) throws SQLException {
        long start = System.nanoTime();
        Rows raw = reports.query(connection(), query.sql());
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;
        List<List<String>> rows = new ArrayList<>(raw.rows().size());
        for (List<Object> row : raw.rows()) {
            rows.add(row.stream().map(ReportService::format).toList());
        }
        return new QueryResult(raw.columns(), raw.numeric(), rows, elapsedMs);
    }

    /**
     * Performans ekranının işleri: önce ekranların tekil aramaları (indeksin etkisi burada
     * görünür), sonra 7 analitik sorgu. Tekil aramaların değerleri veritabanından seçilir
     * (~1 sn).
     */
    public List<BenchmarkJob> benchmarkJobs() throws SQLException {
        SampleValues v = reports.sampleValues(connection());
        List<BenchmarkJob> jobs = new ArrayList<>();
        jobs.add(new BenchmarkJob("Tekil: oyuncunun son 20 siparişi (Siparişlerim)", "ix_orders_buyer_date", """
                SELECT order_id, order_date, total_amount, status
                  FROM orders
                 WHERE buyer_id = %d
                 ORDER BY order_date DESC
                 LIMIT 20""".formatted(v.heavyPlayer())));
        jobs.add(new BenchmarkJob("Tekil: oyuncunun son 50 cüzdan hareketi (Cüzdan)", "ix_wallet_tx_player_created", """
                SELECT tx_id, created_at, tx_type, amount
                  FROM wallet_transactions
                 WHERE player_id = %d
                 ORDER BY created_at DESC
                 LIMIT 50""".formatted(v.heavyPlayer())));
        jobs.add(new BenchmarkJob("Tekil: oyuncunun bir oyundaki oynama süresi (iade, değerlendirme)",
                "ix_play_sessions_player_game", """
                SELECT sum(EXTRACT(EPOCH FROM (end_time - start_time))) / 60 AS minutes
                  FROM play_sessions
                 WHERE player_id = %d AND game_id = %d""".formatted(v.playerOfPopularGame(), v.popularGame())));
        jobs.add(new BenchmarkJob("Tekil: oyunun başarım açılma sayıları (Ürün detayı)", "ix_player_achievements_game_ach", """
                SELECT a.ach_no, a.name, count(pa.player_id) AS unlocked
                  FROM achievements a
                  LEFT JOIN player_achievements pa ON pa.game_id = a.game_id AND pa.ach_no = a.ach_no
                 WHERE a.game_id = %d
                 GROUP BY a.ach_no, a.name
                 ORDER BY a.ach_no""".formatted(v.popularGame())));
        jobs.add(new BenchmarkJob("Tekil: tipik yayıncının aylık satış raporu (Satış raporları)", "ix_order_items_product", """
                SELECT * FROM v_publisher_sales
                 WHERE publisher_id = %d
                 ORDER BY month DESC, title""".formatted(v.typicalPublisher())));
        jobs.add(new BenchmarkJob("Dar aralık: verinin son haftasında en çok oynanan oyunlar", "ix_play_sessions_start_time", """
                SELECT p.title, count(*) AS sessions,
                       round(sum(EXTRACT(EPOCH FROM (s.end_time - s.start_time))) / 60) AS minutes
                  FROM play_sessions s
                  JOIN products p ON p.product_id = s.game_id
                 WHERE s.start_time >= TIMESTAMP '2026-11-08' AND s.start_time < TIMESTAMP '2026-11-15'
                 GROUP BY p.title
                 ORDER BY minutes DESC
                 LIMIT 10"""));
        for (AnalyticQuery q : queries()) {
            String index = comment(readResource("/sql/queries/q" + q.no() + ".sql"), "İndeks");
            jobs.add(new BenchmarkJob(q.title() + ": " + q.question(), index, q.sql()));
        }
        return jobs;
    }

    /**
     * İşi indeksler açıkken ve planlayıcıda indeks taramaları kapalıyken ölçer (her biri bir
     * ısınma + bir ölçüm). Analitik sorgularda dört çalıştırma 30 sn'yi bulabilir.
     */
    public PlanComparison compare(BenchmarkJob job) throws SQLException {
        Connection c = connection();
        return new PlanComparison(reports.explain(c, job.sql()), reports.explainWithoutIndexes(c, job.sql()));
    }

    // ------------------------------------------------------------------

    /** Hücreyi metne çevirir: sayılar Türkçe, tarihler gg.aa.yyyy, NULL boş. */
    static String format(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof BigDecimal d) {
            NumberFormat f = NumberFormat.getNumberInstance(TR);
            f.setMinimumFractionDigits(Math.max(0, Math.min(d.scale(), 3)));
            f.setMaximumFractionDigits(Math.max(0, Math.min(d.scale(), 3)));
            return f.format(d);
        }
        if (value instanceof Double || value instanceof Float) {
            NumberFormat f = NumberFormat.getNumberInstance(TR);
            f.setMaximumFractionDigits(2);
            return f.format(value);
        }
        if (value instanceof Number n) {
            return NumberFormat.getIntegerInstance(TR).format(n.longValue());
        }
        if (value instanceof Timestamp ts) {
            return ts.toLocalDateTime().format(DATE_TIME);
        }
        if (value instanceof java.sql.Date d) {
            return d.toLocalDate().format(DATE);
        }
        if (value instanceof Boolean b) {
            return b ? "evet" : "hayır";
        }
        return value.toString();
    }

    /**
     * Dosyanın başındaki yorumdan bir alanı okur, ör. "-- Soru: ..." ve onu izleyen girintili
     * satırlar ("--       devamı"). Alan yoksa boş metin.
     */
    static String comment(String text, String label) {
        StringBuilder out = new StringBuilder();
        boolean inside = false;
        for (String line : text.split("\\R")) {
            if (!line.startsWith("--")) {
                break;
            }
            String body = line.substring(2);
            if (!inside && body.strip().startsWith(label)) {
                String rest = body.strip().substring(label.length());
                int colon = rest.indexOf(':');
                out.append(colon >= 0 ? rest.substring(colon + 1).strip() : rest.strip());
                inside = true;
            } else if (inside && body.startsWith("  ")) {
                out.append(' ').append(body.strip());
            } else if (inside) {
                break;
            }
        }
        return out.toString();
    }

    private static String stripSemicolon(String sql) {
        String s = sql.strip();
        return s.endsWith(";") ? s.substring(0, s.length() - 1) : s;
    }

    private static String readResource(String path) {
        try (InputStream in = Objects.requireNonNull(ReportService.class.getResourceAsStream(path),
                "Kaynak bulunamadı: " + path)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Connection connection() {
        return Session.current().connection();
    }
}
