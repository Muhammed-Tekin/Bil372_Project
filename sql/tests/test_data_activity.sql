-- BİL372 Dijital Oyun Mağazası
-- tests/test_data_activity.sql: adım 10–12'nin ürettiği tabloları kontrol eder
-- (play_sessions, player_achievements, reviews, wishlist).
-- docs/07-test-plani.md: T-16, T-17; docs/13 adım 10–12.
--
-- Önkoşul: data-gen/load.sql çalışmış olmalı. Çalıştırma (proje kök klasöründe):
--   psql -U postgres -d game_store -f sql/tests/test_data_activity.sql
--
-- Her kontrol kuralı bozan satır sayısını sayar; "GEÇTİ" için 0 olmalı.
-- Veritabanında hiçbir şey değiştirmez. test_data_load.sql ile aynı biçimdedir.

SET search_path TO store;

WITH play AS (
    SELECT player_id, game_id,
           sum(EXTRACT(EPOCH FROM (end_time - start_time)) / 60) AS minutes
      FROM play_sessions
     GROUP BY player_id, game_id
),
checks(no, kontrol, ihlal) AS (
    -- T-16: ana işlem tablolarında en az 250.000 satır (yalnızca tam ölçekte anlamlı)
    SELECT 1, 'T-16 play_sessions >= 250.000 (tam ölçek)',
           CASE WHEN (SELECT count(*) FROM play_sessions) >= 250000 THEN 0 ELSE 1 END
    UNION ALL
    SELECT 2, 'T-16 player_achievements >= 250.000 (tam ölçek)',
           CASE WHEN (SELECT count(*) FROM player_achievements) >= 250000 THEN 0 ELSE 1 END

    -- T-17: oturum, edinmeden önce başlamıyor ve şu andan sonra bitmiyor
    UNION ALL
    SELECT 3, 'T-17 oturum edinmeden sonra başlıyor', count(*)
      FROM play_sessions s
      JOIN library l ON l.player_id = s.player_id AND l.product_id = s.game_id
     WHERE s.start_time < l.acquired_at

    UNION ALL
    SELECT 4, 'Oturum süresi 5–600 dakika, bitiş başlangıçtan sonra', count(*)
      FROM play_sessions
     WHERE end_time <= start_time
        OR end_time - start_time > interval '600 minutes'
        OR end_time - start_time < interval '5 minutes'

    -- Oturumlar yalnızca oyunlar için (DLC için oturum yok)
    UNION ALL
    SELECT 5, 'Oturumlar yalnızca GAME ürünleri için', count(*)
      FROM play_sessions s
      JOIN products p ON p.product_id = s.game_id
     WHERE p.product_type <> 'GAME'

    -- T-17: başarım yalnızca en az bir oturumu olan oyunda ve bir oturumun içinde açılmış
    UNION ALL
    SELECT 6, 'T-17 başarım oynanan oyunda açılmış', count(*)
      FROM player_achievements pa
     WHERE NOT EXISTS (SELECT 1 FROM play_sessions s
                        WHERE s.player_id = pa.player_id AND s.game_id = pa.game_id)

    UNION ALL
    SELECT 7, 'Başarım bir oturumun içinde açılmış', count(*)
      FROM player_achievements pa
     WHERE NOT EXISTS (SELECT 1 FROM play_sessions s
                        WHERE s.player_id = pa.player_id AND s.game_id = pa.game_id
                          AND pa.unlocked_at BETWEEN s.start_time AND s.end_time)

    -- BR-04b: değerlendirme yalnızca sahip olunan ve en az 60 dk oynanan oyuna
    UNION ALL
    SELECT 8, 'BR-04b değerlendirme: sahip ve >= 60 dk', count(*)
      FROM reviews r
      LEFT JOIN library l ON l.player_id = r.player_id AND l.product_id = r.game_id
      LEFT JOIN play    p ON p.player_id = r.player_id AND p.game_id = r.game_id
     WHERE l.player_id IS NULL OR COALESCE(p.minutes, 0) < 60

    -- Değerlendirme, oyuncunun 60. dakikayı doldurduğu andan sonra yazılmış:
    -- değerlendirme anına kadar oynanan süre en az 60 dk olmalı
    UNION ALL
    SELECT 9, 'Değerlendirme 60. dakikadan sonra yazılmış', count(*)
      FROM reviews r
     WHERE (SELECT COALESCE(sum(EXTRACT(EPOCH FROM (LEAST(s.end_time, r.created_at) - s.start_time)) / 60), 0)
              FROM play_sessions s
             WHERE s.player_id = r.player_id AND s.game_id = r.game_id
               AND s.start_time < r.created_at) < 60

    -- İstek listesindeki ürün kütüphanede değil ve satışta
    UNION ALL
    SELECT 10, 'İstek listesi: sahip olunmayan, satıştaki ürün', count(*)
      FROM wishlist w
      JOIN products p ON p.product_id = w.product_id
     WHERE NOT p.is_listed
        OR EXISTS (SELECT 1 FROM library l
                    WHERE l.player_id = w.player_id AND l.product_id = w.product_id)

    UNION ALL
    SELECT 11, 'İstek listesi kayıt tarihinden sonra eklenmiş', count(*)
      FROM wishlist w
      JOIN users u ON u.user_id = w.player_id
     WHERE w.added_at < u.created_at

    -- BR-05: bekleyen iade talebi olan oyunlar hâlâ iade edilebilir (< 120 dk)
    UNION ALL
    SELECT 12, 'Bekleyen iade talepleri 120 dakikanın altında', count(*)
      FROM refunds r
      JOIN order_items oi ON oi.item_id = r.item_id
      JOIN products    pr ON pr.product_id = oi.product_id
      LEFT JOIN play   p  ON p.player_id = oi.recipient_id AND p.game_id = oi.product_id
     WHERE r.status = 'PENDING'
       AND pr.product_type = 'GAME'
       AND COALESCE(p.minutes, 0) >= 120

    -- Zaman tutarlılığı: hiçbir etkinlik referans "şimdi"den (2026-11-15) sonra değil.
    -- demo.sql'in hesapları (demo_*) bilinçli olarak güncel tarihlidir; sayılmaz.
    UNION ALL
    SELECT 13, 'Etkinlikler 2026-11-15 öncesinde (demo hesapları hariç)',
           (SELECT count(*) FROM play_sessions WHERE end_time > '2026-11-15'
               AND player_id NOT IN (SELECT user_id FROM users WHERE username LIKE 'demo\_%'))
         + (SELECT count(*) FROM player_achievements WHERE unlocked_at > '2026-11-15'
               AND player_id NOT IN (SELECT user_id FROM users WHERE username LIKE 'demo\_%'))
         + (SELECT count(*) FROM reviews WHERE created_at > '2026-11-15'
               AND player_id NOT IN (SELECT user_id FROM users WHERE username LIKE 'demo\_%'))
         + (SELECT count(*) FROM wishlist WHERE added_at > '2026-11-15'
               AND player_id NOT IN (SELECT user_id FROM users WHERE username LIKE 'demo\_%'))
)
SELECT no,
       CASE WHEN ihlal = 0 THEN 'GEÇTİ' ELSE 'KALDI' END AS sonuc,
       kontrol,
       ihlal
  FROM checks
 ORDER BY no;

-- Bilgi: satır sayıları ve dağılım
SELECT 'play_sessions'       AS tablo, count(*) AS satir FROM play_sessions
UNION ALL SELECT 'player_achievements', count(*) FROM player_achievements
UNION ALL SELECT 'reviews',             count(*) FROM reviews
UNION ALL SELECT 'wishlist',            count(*) FROM wishlist
UNION ALL SELECT 'oynanmamış oyunlar (sorgu 6)',
          count(*) FROM library l JOIN products p ON p.product_id = l.product_id
          WHERE p.product_type = 'GAME'
            AND NOT EXISTS (SELECT 1 FROM play_sessions s
                             WHERE s.player_id = l.player_id AND s.game_id = l.product_id);
