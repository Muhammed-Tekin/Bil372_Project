package tr.edu.etu.bil372.store.model;

import java.util.List;

/**
 * Bir sorgunun sonucu, ekranda dinamik tabloya basılmak üzere metne çevrilmiş halde
 * (FR-19). Sütun adları sorgudaki takma adlardır.
 *
 * @param columns   sütun adları
 * @param numeric   sütun sayısalsa true (sağa hizalanır)
 * @param rows      satırlar; her hücre biçimlenmiş metin, NULL boş metin
 * @param elapsedMs sorgunun uygulamadan ölçülen süresi (ağ ve satırların okunması dahil)
 */
public record QueryResult(List<String> columns, List<Boolean> numeric, List<List<String>> rows, long elapsedMs) {
}
