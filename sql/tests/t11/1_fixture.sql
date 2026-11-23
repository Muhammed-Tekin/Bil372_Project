-- T-11 eşzamanlı satın alma: 1/4 test verisi (kalıcı yazılır; sonunda 4_cleanup.sql çalıştırın)
-- Ali'nin bakiyesi 60; iki oturum aynı anda 50 ve 30 TL'lik ürün almaya çalışır.
-- Sıra: 1_fixture.sql, sonra iki ayrı terminalde 2_session_a.sql ve (1 sn içinde) 3_session_b.sql, en son 4_cleanup.sql

SET search_path TO store;
INSERT INTO users (user_id, username, email, password_hash, country, birth_date, user_type) VALUES
 (900001,'t_pub1','t_pub1@test.local','x','TR','1990-01-01','PUBLISHER'),
 (900011,'t_ali','t_ali@test.local','x','TR','2000-01-01','PLAYER');
INSERT INTO publishers VALUES (900001,'Test Yayıncı 1','9000000001',NULL);
INSERT INTO players (user_id, wallet_balance) VALUES (900011, 60);
INSERT INTO products (product_id, publisher_id, title, base_price, release_date, age_rating, product_type) VALUES
 (900102,900001,'T Oyun 2',50,'2025-01-01',12,'GAME'), (900105,900001,'T Oyun 5',30,'2025-01-01',12,'GAME');
INSERT INTO games VALUES (900102,'Test',4,10),(900105,'Test',4,10);
