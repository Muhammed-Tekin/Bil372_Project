package tr.edu.etu.bil372.store.repository;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import tr.edu.etu.bil372.store.model.PlanComparison.Plan;

/**
 * Analitik raporlar (FR-19) ve performans ekranı (FR-20) sorguları (docs/14, "repository").
 * Çalıştırılan SQL uygulamanın içindeki sabit metinlerdir (sql/queries/qN.sql ve
 * ReportService'teki tekil aramalar); kullanıcının yazdığı metin buraya gelmez.
 * Admin bütün satırları görür (02_roles.sql, admin_all politikaları).
 */
public class ReportRepository {

    private static final Pattern PLANNING = Pattern.compile("Planning Time: ([0-9.]+) ms");
    private static final Pattern EXECUTION = Pattern.compile("Execution Time: ([0-9.]+) ms");

    /** Ham sorgu sonucu: sütun adları, sayısal olup olmadıkları ve satırlar. */
    public record Rows(List<String> columns, List<Boolean> numeric, List<List<Object>> rows) {
    }

    /** Tekil aramaların değerleri (07_index_benchmark.sql'deki bench_params ile aynı seçim). */
    public record SampleValues(int heavyPlayer, int popularGame, int playerOfPopularGame, int typicalPublisher) {
    }

    public Rows query(Connection connection, String sql) throws SQLException {
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery(sql)) {
            ResultSetMetaData md = rs.getMetaData();
            List<String> columns = new ArrayList<>();
            List<Boolean> numeric = new ArrayList<>();
            for (int i = 1; i <= md.getColumnCount(); i++) {
                columns.add(md.getColumnLabel(i));
                numeric.add(isNumeric(md.getColumnType(i)));
            }
            List<List<Object>> rows = new ArrayList<>();
            while (rs.next()) {
                List<Object> row = new ArrayList<>(columns.size());
                for (int i = 1; i <= columns.size(); i++) {
                    row.add(rs.getObject(i));
                }
                rows.add(row);
            }
            return new Rows(columns, numeric, rows);
        }
    }

    /**
     * EXPLAIN (ANALYZE, BUFFERS) ile bir ısınma, bir ölçüm. İndeksler açık; plan ve süreler
     * ölçüm turundan alınır.
     */
    public Plan explain(Connection connection, String sql) throws SQLException {
        explainOnce(connection, sql);                    // ısınma: önbellek ve plan
        return explainOnce(connection, sql);
    }

    /**
     * Aynı ölçüm, planlayıcıda indeks taramaları kapalıyken (S-10, TK-16). Ayarlar SET LOCAL
     * ile yalnızca bu transaction için verilir ve sonunda ROLLBACK yapılır: DDL yok, kilit
     * yok, tablo sahibi olmak gerekmez; bağlantı eski haline döner. Birincil anahtar
     * indeksleri de kapanır; indeks bazında karşılaştırma 07_index_benchmark.sql'dedir.
     */
    public Plan explainWithoutIndexes(Connection connection, String sql) throws SQLException {
        boolean previousAutoCommit = connection.getAutoCommit();
        connection.setAutoCommit(false);                 // BEGIN
        try {
            try (Statement st = connection.createStatement()) {
                st.execute("SET LOCAL enable_indexscan = off");
                st.execute("SET LOCAL enable_indexonlyscan = off");
                st.execute("SET LOCAL enable_bitmapscan = off");
            }
            explainOnce(connection, sql);                // ısınma
            return explainOnce(connection, sql);
        } finally {
            connection.rollback();                       // ROLLBACK: ayarlar geri döner
            connection.setAutoCommit(previousAutoCommit);
        }
    }

    /**
     * Tekil aramalar için değerler: en çok siparişi olan oyuncu, en çok başarım açılan oyun
     * ve onu oynayan bir oyuncu, ürün sayısı ortanca olan yayıncı. Tam veride ~1 sn.
     */
    public SampleValues sampleValues(Connection connection) throws SQLException {
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("""
                     WITH popular AS (
                         SELECT game_id FROM player_achievements
                          GROUP BY game_id ORDER BY count(*) DESC, game_id LIMIT 1
                     )
                     SELECT
                         (SELECT buyer_id FROM orders
                           GROUP BY buyer_id ORDER BY count(*) DESC, buyer_id LIMIT 1)       AS heavy_player,
                         (SELECT game_id FROM popular)                                        AS popular_game,
                         (SELECT min(s.player_id) FROM play_sessions s
                           WHERE s.game_id = (SELECT game_id FROM popular))                   AS player_of_popular,
                         (SELECT publisher_id
                            FROM (SELECT publisher_id,
                                         row_number() OVER (ORDER BY count(*), publisher_id) AS rn,
                                         count(*) OVER () AS n
                                    FROM products GROUP BY publisher_id) t
                           WHERE rn = (n + 1) / 2)                                             AS typical_publisher
                     """)) {
            rs.next();
            return new SampleValues(rs.getInt("heavy_player"), rs.getInt("popular_game"),
                    rs.getInt("player_of_popular"), rs.getInt("typical_publisher"));
        }
    }

    // ------------------------------------------------------------------

    private static Plan explainOnce(Connection connection, String sql) throws SQLException {
        StringBuilder text = new StringBuilder();
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("EXPLAIN (ANALYZE, BUFFERS, FORMAT TEXT)\n" + sql)) {
            while (rs.next()) {
                text.append(rs.getString(1)).append('\n');
            }
        }
        String plan = text.toString();
        return new Plan(plan, find(PLANNING, plan), find(EXECUTION, plan));
    }

    private static double find(Pattern pattern, String text) {
        Matcher m = pattern.matcher(text);
        return m.find() ? Double.parseDouble(m.group(1)) : 0;
    }

    private static boolean isNumeric(int sqlType) {
        return switch (sqlType) {
            case Types.BIGINT, Types.INTEGER, Types.SMALLINT, Types.NUMERIC, Types.DECIMAL,
                 Types.DOUBLE, Types.FLOAT, Types.REAL -> true;
            default -> false;
        };
    }
}
