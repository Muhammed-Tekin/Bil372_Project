package tr.edu.etu.bil372.store.model;

/**
 * Performans ekranının sonucu (FR-20, S-10, TK-16): aynı sorgunun indeksler açıkken ve
 * planlayıcıda indeks taramaları kapalıyken (enable_indexscan / indexonlyscan / bitmapscan
 * = off) EXPLAIN ANALYZE çıktısı.
 */
public record PlanComparison(Plan indexed, Plan withoutIndexes) {

    /** Bir EXPLAIN (ANALYZE, BUFFERS) çıktısı ve içinden okunan süreler. */
    public record Plan(String text, double planningMs, double executionMs) {

        /**
         * Plandaki tablo okuma düğümleri, tekrarsız ve sırayla, ör. "Index Scan Backward using
         * ix_orders_buyer_date on orders" ya da "Seq Scan on orders". İndeksin kullanılıp
         * kullanılmadığı en kolay buradan görülür.
         */
        public String scanNodes() {
            java.util.LinkedHashSet<String> scans = new java.util.LinkedHashSet<>();
            for (String line : text.split("\n")) {
                String s = line.strip();
                if (s.startsWith("->")) {
                    s = s.substring(2).strip();
                }
                int cost = s.indexOf("  (");
                if (cost > 0) {
                    s = s.substring(0, cost);
                }
                if (s.contains("Scan") && !s.contains(":")) {
                    scans.add(s);
                }
            }
            return String.join(" · ", scans);
        }
    }

    /** İndekssiz süre / indeksli süre; indeksli süre 0 ise 0. */
    public double speedup() {
        return indexed.executionMs() <= 0 ? 0 : withoutIndexes.executionMs() / indexed.executionMs();
    }
}
