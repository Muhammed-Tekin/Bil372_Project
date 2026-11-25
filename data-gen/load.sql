-- BİL372 Dijital Oyun Mağazası
-- data-gen/load.sql: generate.py'nin ürettiği CSV'leri yükler.
-- Spesifikasyon: docs/13-veri-uretimi.md, "load.sql".
--
-- Önkoşul: 01_schema.sql, 03_views.sql, 04_functions.sql ve 02_roles.sql çalışmış,
-- tablolar boş olmalı. Proje kök klasöründen çalıştırılır (yollar data-gen/out/...):
--   psql -U postgres -d game_store -v ON_ERROR_STOP=1 -v demo_pw=PAROLA -f data-gen/load.sql
--
-- * \copy istemci tarafında çalışır; sunucu dosya erişimi gerekmez.
-- * Değerlendirme trigger'ı yükleme sırasında kapatılır (docs/13); verinin kurala
--   uyduğu T-17 ile ayrıca kontrol edilir.
-- * Bütün yükleme tek transaction'dır: bir tablo hata verirse hiçbir şey kalmaz.
-- * \timing on ile her adımın süresi ekrana yazılır (son rapor bölüm 5.6).

\set ON_ERROR_STOP on
\timing on

BEGIN;

ALTER TABLE store.reviews DISABLE TRIGGER trg_reviews_rules;

-- Yabancı anahtar sırasıyla
\copy store.users               FROM 'data-gen/out/users.csv'               WITH (FORMAT csv, HEADER true)
\copy store.admins              FROM 'data-gen/out/admins.csv'              WITH (FORMAT csv, HEADER true)
\copy store.publishers          FROM 'data-gen/out/publishers.csv'          WITH (FORMAT csv, HEADER true)
\copy store.players             FROM 'data-gen/out/players.csv'             WITH (FORMAT csv, HEADER true)
\copy store.friendships         FROM 'data-gen/out/friendships.csv'         WITH (FORMAT csv, HEADER true)
\copy store.products            FROM 'data-gen/out/products.csv'            WITH (FORMAT csv, HEADER true)
\copy store.games               FROM 'data-gen/out/games.csv'               WITH (FORMAT csv, HEADER true)
\copy store.game_languages      FROM 'data-gen/out/game_languages.csv'      WITH (FORMAT csv, HEADER true)
\copy store.dlcs                FROM 'data-gen/out/dlcs.csv'                WITH (FORMAT csv, HEADER true)
\copy store.genres              FROM 'data-gen/out/genres.csv'              WITH (FORMAT csv, HEADER true)
\copy store.game_genres         FROM 'data-gen/out/game_genres.csv'         WITH (FORMAT csv, HEADER true)
\copy store.discounts           FROM 'data-gen/out/discounts.csv'           WITH (FORMAT csv, HEADER true)
\copy store.achievements        FROM 'data-gen/out/achievements.csv'        WITH (FORMAT csv, HEADER true)
\copy store.orders              FROM 'data-gen/out/orders.csv'              WITH (FORMAT csv, HEADER true)
\copy store.order_items         FROM 'data-gen/out/order_items.csv'         WITH (FORMAT csv, HEADER true)
\copy store.library             FROM 'data-gen/out/library.csv'             WITH (FORMAT csv, HEADER true)
\copy store.wallet_transactions FROM 'data-gen/out/wallet_transactions.csv' WITH (FORMAT csv, HEADER true)
\copy store.refunds             FROM 'data-gen/out/refunds.csv'             WITH (FORMAT csv, HEADER true)
\copy store.play_sessions       FROM 'data-gen/out/play_sessions.csv'       WITH (FORMAT csv, HEADER true)
\copy store.player_achievements FROM 'data-gen/out/player_achievements.csv' WITH (FORMAT csv, HEADER true)
\copy store.reviews             FROM 'data-gen/out/reviews.csv'             WITH (FORMAT csv, HEADER true)
\copy store.wishlist            FROM 'data-gen/out/wishlist.csv'            WITH (FORMAT csv, HEADER true)

ALTER TABLE store.reviews ENABLE TRIGGER trg_reviews_rules;

-- Bütün kullanıcılara aynı parola hash'i; alt sorgu bir kez hesaplanır (TK-12)
-- pgcrypto store şemasına kurulu (01_schema.sql), bu yüzden şema adıyla çağrılır
UPDATE store.users SET password_hash = (SELECT store.crypt(:'demo_pw', store.gen_salt('bf', 8)));

-- ID'ler CSV'de açıkça verildiği için sequence'ler ileri alınır; yoksa uygulamanın
-- ilk INSERT'i "duplicate key" hatası verir. Tablo boşsa sequence 1'den başlar.
SELECT setval(pg_get_serial_sequence('store.users', 'user_id'),
              COALESCE(max(user_id), 1), max(user_id) IS NOT NULL) FROM store.users;
SELECT setval(pg_get_serial_sequence('store.products', 'product_id'),
              COALESCE(max(product_id), 1), max(product_id) IS NOT NULL) FROM store.products;
SELECT setval(pg_get_serial_sequence('store.genres', 'genre_id'),
              COALESCE(max(genre_id), 1), max(genre_id) IS NOT NULL) FROM store.genres;
SELECT setval(pg_get_serial_sequence('store.discounts', 'discount_id'),
              COALESCE(max(discount_id), 1), max(discount_id) IS NOT NULL) FROM store.discounts;
SELECT setval(pg_get_serial_sequence('store.orders', 'order_id'),
              COALESCE(max(order_id), 1), max(order_id) IS NOT NULL) FROM store.orders;
SELECT setval(pg_get_serial_sequence('store.order_items', 'item_id'),
              COALESCE(max(item_id), 1), max(item_id) IS NOT NULL) FROM store.order_items;
SELECT setval(pg_get_serial_sequence('store.wallet_transactions', 'tx_id'),
              COALESCE(max(tx_id), 1), max(tx_id) IS NOT NULL) FROM store.wallet_transactions;
SELECT setval(pg_get_serial_sequence('store.refunds', 'refund_id'),
              COALESCE(max(refund_id), 1), max(refund_id) IS NOT NULL) FROM store.refunds;
SELECT setval(pg_get_serial_sequence('store.play_sessions', 'session_id'),
              COALESCE(max(session_id), 1), max(session_id) IS NOT NULL) FROM store.play_sessions;
SELECT setval(pg_get_serial_sequence('store.reviews', 'review_id'),
              COALESCE(max(review_id), 1), max(review_id) IS NOT NULL) FROM store.reviews;

COMMIT;

ANALYZE;

-- Yükleme özeti
SELECT 'users' AS tablo, count(*) AS satir FROM store.users
UNION ALL SELECT 'products', count(*) FROM store.products
UNION ALL SELECT 'orders', count(*) FROM store.orders
UNION ALL SELECT 'order_items', count(*) FROM store.order_items
UNION ALL SELECT 'library', count(*) FROM store.library
UNION ALL SELECT 'wallet_transactions', count(*) FROM store.wallet_transactions
UNION ALL SELECT 'refunds', count(*) FROM store.refunds
UNION ALL SELECT 'play_sessions', count(*) FROM store.play_sessions
UNION ALL SELECT 'player_achievements', count(*) FROM store.player_achievements
UNION ALL SELECT 'reviews', count(*) FROM store.reviews
UNION ALL SELECT 'wishlist', count(*) FROM store.wishlist;
