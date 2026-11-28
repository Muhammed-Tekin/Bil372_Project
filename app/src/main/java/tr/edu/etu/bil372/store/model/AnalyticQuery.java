package tr.edu.etu.bil372.store.model;

/**
 * 06_queries.sql'deki analitik sorgulardan biri (FR-19). Metin uygulamanın kaynaklarındaki
 * sql/queries/qN.sql dosyasından okunur; kullanıcı SQL yazamaz.
 *
 * @param no       sorgu numarası (1–7)
 * @param question dosyanın başındaki "Soru:" açıklaması
 * @param sql      dosyanın tamamı (yorumlar dahil, sondaki ';' olmadan)
 */
public record AnalyticQuery(int no, String question, String sql) {

    public String title() {
        return "Sorgu " + no;
    }

    @Override
    public String toString() {
        return title() + " — " + question;
    }
}
