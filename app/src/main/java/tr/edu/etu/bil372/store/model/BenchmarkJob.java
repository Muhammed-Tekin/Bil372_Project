package tr.edu.etu.bil372.store.model;

/**
 * Performans ekranında seçilebilen bir iş (FR-20): 7 analitik sorgudan biri ya da
 * ekranların yaptığı tekil aramalardan biri (07_index_benchmark.sql'deki işlerle aynı).
 * SQL sabittir; tekil aramalardaki değerler (en çok siparişi olan oyuncu vb.) ekran
 * açılırken veritabanından seçilir.
 *
 * @param title başlık, ör. "Tekil: oyuncunun son 20 siparişi"
 * @param index işe yaraması beklenen indeks, ör. "ix_orders_buyer_date"
 * @param sql   çalıştırılacak sorgu
 */
public record BenchmarkJob(String title, String index, String sql) {

    @Override
    public String toString() {
        return title;
    }
}
