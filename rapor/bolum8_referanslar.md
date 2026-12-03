# 8. Referanslar

*Son rapor taslağı (T, 2 Aralık). Çevrim içi kaynaklara erişim tarihi: 2 Aralık 2026. Sürümler projede kullanılanlardır (bölüm 5.2).*

## Kitap ve makaleler

1. R. Elmasri, S. B. Navathe, *Fundamentals of Database Systems*, 7. baskı, Pearson, 2016. EER modeli ve Chen gösterimi (bölüm 3), EER'den ilişkisel modele dönüşüm adımları, fonksiyonel bağımlılıklar ve normal formlar (bölüm 4), transaction ve eşzamanlılık kavramları (bölüm 5.9).
2. N. Provos, D. Mazières, "A Future-Adaptable Password Scheme", *Proceedings of the 1999 USENIX Annual Technical Conference*, FREENIX Track, 1999. Parolaların saklanmasında kullanılan bcrypt yöntemi.

## PostgreSQL 16 belgeleri

The PostgreSQL Global Development Group, *PostgreSQL 16 Documentation*, https://www.postgresql.org/docs/16/. Projede kullanılan başlıca bölümler:

3. Kısıtlar (CHECK, UNIQUE, yabancı anahtar ve ON DELETE kuralları): https://www.postgresql.org/docs/16/ddl-constraints.html
4. EXCLUDE kısıtı (`CREATE TABLE`): https://www.postgresql.org/docs/16/sql-createtable.html
5. Satır düzeyi güvenlik (Row Level Security): https://www.postgresql.org/docs/16/ddl-rowsecurity.html
6. Roller ve yetkiler (`GRANT`, `REVOKE`): https://www.postgresql.org/docs/16/user-manag.html
7. `SECURITY DEFINER` fonksiyonlar ve güvenli `search_path`: https://www.postgresql.org/docs/16/sql-createfunction.html
8. PL/pgSQL ve hata kodlarıyla `RAISE`: https://www.postgresql.org/docs/16/plpgsql.html
9. Transaction yalıtımı (READ COMMITTED) ve satır kilitleri (`SELECT … FOR UPDATE`): https://www.postgresql.org/docs/16/transaction-iso.html, https://www.postgresql.org/docs/16/explicit-locking.html
10. Toplu yükleme (`COPY`): https://www.postgresql.org/docs/16/sql-copy.html ve büyük veri yükleme önerileri: https://www.postgresql.org/docs/16/populate.html
11. İndeksler: https://www.postgresql.org/docs/16/indexes.html
12. Sorgu planları ve `EXPLAIN ANALYZE`: https://www.postgresql.org/docs/16/using-explain.html
13. Planlayıcı ayarları (`enable_indexscan` vb.): https://www.postgresql.org/docs/16/runtime-config-query.html
14. Window fonksiyonları: https://www.postgresql.org/docs/16/tutorial-window.html
15. CTE (`WITH` sorguları): https://www.postgresql.org/docs/16/queries-with.html
16. `pgcrypto` eklentisi: https://www.postgresql.org/docs/16/pgcrypto.html
17. `btree_gist` eklentisi: https://www.postgresql.org/docs/16/btree-gist.html

## Uygulama

18. PostgreSQL JDBC sürücüsü (pgJDBC) 42.7.4 belgeleri: https://jdbc.postgresql.org/documentation/
19. Oracle, *Java SE 21 API: java.sql paketi* (`Connection`, `PreparedStatement`, transaction yönetimi): https://docs.oracle.com/en/java/javase/21/docs/api/java.sql/module-summary.html
20. OpenJFX, *JavaFX 21 API Documentation*: https://openjfx.io/javadoc/21/
21. OpenJFX, *JavaFX CSS Reference Guide* (tema ve stil dosyaları): https://openjfx.io/javadoc/21/javafx.graphics/javafx/scene/doc-files/cssref.html
22. Apache Maven belgeleri: https://maven.apache.org/guides/

## Veri üretimi

23. Python Software Foundation, *Python 3 Standard Library*: `csv` (https://docs.python.org/3/library/csv.html) ve `random` (https://docs.python.org/3/library/random.html) modülleri.

## Domain

24. Valve Corporation, Steam mağazası: https://store.steampowered.com/. Miniworld için örnek alınan mağaza (cüzdan, kütüphane, iade, başarım ve arkadaşlık kavramları).
25. Epic Games, Epic Games Store: https://store.epicgames.com/. Miniworld için örnek alınan ikinci mağaza.
26. Steam iade koşulları (14 gün ve 2 saat oynama sınırı): https://store.steampowered.com/steam_refunds/. Projedeki iade kuralının (BR-05) dayanağı.

## Ders

27. TOBB ETÜ, BİL372 dersi dönem projesi rehberi.

## Proje deposu

28. M. M. Tekin, M. Türker, *Bil372_Project*: kaynak kod, SQL betikleri, veri üretimi, test betikleri ve belgeler: https://github.com/Muhammed-Tekin/Bil372_Project
