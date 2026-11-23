-- BİL372 Dijital Oyun Mağazası
-- 01_schema.sql: tablolar, anahtarlar, kısıtlar ve silme/güncelleme kuralları
-- VTYS: PostgreSQL 16

DROP SCHEMA IF EXISTS store CASCADE;
CREATE SCHEMA store;
SET search_path TO store;

-- İndirim aralıklarının çakışmasını engelleyen EXCLUDE kısıtı için
CREATE EXTENSION IF NOT EXISTS btree_gist;

-- Parola hash'i için crypt() ve gen_salt() (authenticate, TK-12)
CREATE EXTENSION IF NOT EXISTS pgcrypto;

------------------------------------------------------------
-- Kullanıcılar (disjoint, total specialization)
------------------------------------------------------------

CREATE TABLE users (
    user_id        SERIAL       PRIMARY KEY,
    username       VARCHAR(30)  NOT NULL UNIQUE,
    email          VARCHAR(100) NOT NULL UNIQUE,
    password_hash  VARCHAR(100) NOT NULL,
    country        CHAR(2)      NOT NULL,
    birth_date     DATE         NOT NULL,
    created_at     TIMESTAMP    NOT NULL DEFAULT now(),
    is_active      BOOLEAN      NOT NULL DEFAULT TRUE,
    user_type      VARCHAR(10)  NOT NULL
        CHECK (user_type IN ('PLAYER', 'PUBLISHER', 'ADMIN')),
    CHECK (email LIKE '%_@_%')
);

CREATE TABLE players (
    user_id         INTEGER       PRIMARY KEY
        REFERENCES users (user_id) ON DELETE CASCADE ON UPDATE CASCADE,
    wallet_balance  NUMERIC(10,2) NOT NULL DEFAULT 0 CHECK (wallet_balance >= 0),
    level           INTEGER       NOT NULL DEFAULT 1 CHECK (level >= 1)
);

CREATE TABLE publishers (
    user_id       INTEGER      PRIMARY KEY
        REFERENCES users (user_id) ON DELETE CASCADE ON UPDATE CASCADE,
    company_name  VARCHAR(100) NOT NULL UNIQUE,
    tax_no        CHAR(10)     NOT NULL UNIQUE,
    website       VARCHAR(200)
);

CREATE TABLE admins (
    user_id           INTEGER  PRIMARY KEY
        REFERENCES users (user_id) ON DELETE CASCADE ON UPDATE CASCADE,
    permission_level  SMALLINT NOT NULL DEFAULT 1 CHECK (permission_level BETWEEN 1 AND 3)
);

-- Recursive M:N: her arkadaşlık tek satırda tutulur (user_a < user_b)
CREATE TABLE friendships (
    user_a        INTEGER     NOT NULL
        REFERENCES players (user_id) ON DELETE CASCADE ON UPDATE CASCADE,
    user_b        INTEGER     NOT NULL
        REFERENCES players (user_id) ON DELETE CASCADE ON UPDATE CASCADE,
    requester_id  INTEGER     NOT NULL,
    status        VARCHAR(10) NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'ACCEPTED')),
    since         TIMESTAMP   NOT NULL DEFAULT now(),
    PRIMARY KEY (user_a, user_b),
    CHECK (user_a < user_b),
    CHECK (requester_id IN (user_a, user_b))
);

------------------------------------------------------------
-- Katalog (ürün → oyun / DLC: disjoint, total specialization)
------------------------------------------------------------

CREATE TABLE products (
    product_id    SERIAL       PRIMARY KEY,
    publisher_id  INTEGER      NOT NULL
        REFERENCES publishers (user_id) ON DELETE RESTRICT ON UPDATE CASCADE,
    title         VARCHAR(150) NOT NULL,
    description   TEXT,
    base_price    NUMERIC(8,2) NOT NULL CHECK (base_price >= 0),
    release_date  DATE         NOT NULL,
    age_rating    SMALLINT     NOT NULL CHECK (age_rating IN (3, 7, 12, 16, 18)),
    product_type  VARCHAR(4)   NOT NULL CHECK (product_type IN ('GAME', 'DLC')),
    is_listed     BOOLEAN      NOT NULL DEFAULT TRUE,
    UNIQUE (publisher_id, title)
);

CREATE TABLE games (
    product_id  INTEGER      PRIMARY KEY
        REFERENCES products (product_id) ON DELETE CASCADE ON UPDATE CASCADE,
    developer   VARCHAR(100) NOT NULL,
    min_ram_gb  SMALLINT     NOT NULL CHECK (min_ram_gb > 0),
    storage_gb  SMALLINT     NOT NULL CHECK (storage_gb > 0)
);

-- Çok değerli nitelik: oyunun desteklediği diller (ISO 639-1)
CREATE TABLE game_languages (
    game_id        INTEGER NOT NULL
        REFERENCES games (product_id) ON DELETE CASCADE ON UPDATE CASCADE,
    language_code  CHAR(2) NOT NULL CHECK (language_code ~ '^[a-z]{2}$'),
    PRIMARY KEY (game_id, language_code)
);

CREATE TABLE dlcs (
    product_id    INTEGER PRIMARY KEY
        REFERENCES products (product_id) ON DELETE CASCADE ON UPDATE CASCADE,
    base_game_id  INTEGER NOT NULL
        REFERENCES games (product_id) ON DELETE RESTRICT ON UPDATE CASCADE
);

CREATE TABLE genres (
    genre_id  SERIAL      PRIMARY KEY,
    name      VARCHAR(40) NOT NULL UNIQUE
);

CREATE TABLE game_genres (
    game_id   INTEGER NOT NULL
        REFERENCES games (product_id) ON DELETE CASCADE ON UPDATE CASCADE,
    genre_id  INTEGER NOT NULL
        REFERENCES genres (genre_id) ON DELETE CASCADE ON UPDATE CASCADE,
    PRIMARY KEY (game_id, genre_id)
);

CREATE TABLE discounts (
    discount_id  SERIAL    PRIMARY KEY,
    product_id   INTEGER   NOT NULL
        REFERENCES products (product_id) ON DELETE CASCADE ON UPDATE CASCADE,
    percent      SMALLINT  NOT NULL CHECK (percent BETWEEN 1 AND 90),
    start_at     TIMESTAMP NOT NULL,
    end_at       TIMESTAMP NOT NULL,
    CHECK (end_at > start_at),
    -- Aynı üründe zaman aralığı çakışan iki indirim olamaz
    EXCLUDE USING gist (product_id WITH =, tsrange(start_at, end_at) WITH &&)
);

-- Zayıf varlık: kısmi anahtar ach_no, sahibi games
CREATE TABLE achievements (
    game_id      INTEGER      NOT NULL
        REFERENCES games (product_id) ON DELETE CASCADE ON UPDATE CASCADE,
    ach_no       SMALLINT     NOT NULL CHECK (ach_no > 0),
    name         VARCHAR(100) NOT NULL,
    description  VARCHAR(300),
    points       SMALLINT     NOT NULL CHECK (points BETWEEN 5 AND 100),
    PRIMARY KEY (game_id, ach_no),
    UNIQUE (game_id, name)
);

------------------------------------------------------------
-- Satın alma ve cüzdan
------------------------------------------------------------

CREATE TABLE orders (
    order_id      SERIAL        PRIMARY KEY,
    buyer_id      INTEGER       NOT NULL
        REFERENCES players (user_id) ON DELETE RESTRICT ON UPDATE CASCADE,
    order_date    TIMESTAMP     NOT NULL DEFAULT now(),
    total_amount  NUMERIC(10,2) NOT NULL CHECK (total_amount >= 0),
    status        VARCHAR(20)   NOT NULL DEFAULT 'COMPLETED'
        CHECK (status IN ('COMPLETED', 'PARTIALLY_REFUNDED', 'REFUNDED'))
);

-- recipient_id = buyer_id ise kendine alım, farklıysa hediye
CREATE TABLE order_items (
    item_id       SERIAL       PRIMARY KEY,
    order_id      INTEGER      NOT NULL
        REFERENCES orders (order_id) ON DELETE CASCADE ON UPDATE CASCADE,
    product_id    INTEGER      NOT NULL
        REFERENCES products (product_id) ON DELETE RESTRICT ON UPDATE CASCADE,
    recipient_id  INTEGER      NOT NULL
        REFERENCES players (user_id) ON DELETE RESTRICT ON UPDATE CASCADE,
    unit_price    NUMERIC(8,2) NOT NULL CHECK (unit_price >= 0),
    discount_pct  SMALLINT     NOT NULL DEFAULT 0 CHECK (discount_pct BETWEEN 0 AND 90),
    UNIQUE (order_id, product_id, recipient_id)
);

-- Sahiplik (M:N oyuncu–ürün); play_sessions ve player_achievements buna bağlanır
CREATE TABLE library (
    player_id    INTEGER     NOT NULL
        REFERENCES players (user_id) ON DELETE CASCADE ON UPDATE CASCADE,
    product_id   INTEGER     NOT NULL
        REFERENCES products (product_id) ON DELETE RESTRICT ON UPDATE CASCADE,
    item_id      INTEGER
        REFERENCES order_items (item_id) ON DELETE SET NULL ON UPDATE CASCADE,
    acquired_at  TIMESTAMP   NOT NULL DEFAULT now(),
    source       VARCHAR(10) NOT NULL CHECK (source IN ('PURCHASE', 'GIFT', 'FREE')),
    PRIMARY KEY (player_id, product_id),
    -- Ücretsiz edinimin sipariş kalemi olmaz
    CHECK (source <> 'FREE' OR item_id IS NULL)
);

CREATE TABLE wallet_transactions (
    tx_id       BIGSERIAL     PRIMARY KEY,
    player_id   INTEGER       NOT NULL
        REFERENCES players (user_id) ON DELETE RESTRICT ON UPDATE CASCADE,
    order_id    INTEGER
        REFERENCES orders (order_id) ON DELETE RESTRICT ON UPDATE CASCADE,
    amount      NUMERIC(10,2) NOT NULL CHECK (amount <> 0),
    tx_type     VARCHAR(10)   NOT NULL CHECK (tx_type IN ('DEPOSIT', 'PURCHASE', 'REFUND')),
    created_at  TIMESTAMP     NOT NULL DEFAULT now(),
    -- Yükleme ve iade pozitif, harcama negatif tutar; satın alma ve iade bir siparişe bağlı
    CHECK ((tx_type = 'PURCHASE' AND amount < 0) OR (tx_type <> 'PURCHASE' AND amount > 0)),
    CHECK ((tx_type = 'DEPOSIT') = (order_id IS NULL))
);

CREATE TABLE refunds (
    refund_id     SERIAL        PRIMARY KEY,
    item_id       INTEGER       NOT NULL UNIQUE
        REFERENCES order_items (item_id) ON DELETE RESTRICT ON UPDATE CASCADE,
    requested_at  TIMESTAMP     NOT NULL DEFAULT now(),
    decided_at    TIMESTAMP,
    status        VARCHAR(10)   NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    reason        VARCHAR(300),
    amount        NUMERIC(8,2)  NOT NULL CHECK (amount >= 0),
    decided_by    INTEGER
        REFERENCES admins (user_id) ON DELETE SET NULL ON UPDATE CASCADE,
    CHECK ((status = 'PENDING') = (decided_at IS NULL)),
    CHECK (decided_at IS NULL OR decided_at >= requested_at)
);

------------------------------------------------------------
-- Oynama ve sosyal
------------------------------------------------------------

-- Bileşik FK: oyuncu yalnızca kütüphanesindeki oyunu oynayabilir
CREATE TABLE play_sessions (
    session_id  BIGSERIAL PRIMARY KEY,
    player_id   INTEGER   NOT NULL,
    game_id     INTEGER   NOT NULL
        REFERENCES games (product_id) ON DELETE CASCADE ON UPDATE CASCADE,
    start_time  TIMESTAMP NOT NULL,
    end_time    TIMESTAMP NOT NULL,
    CHECK (end_time > start_time),
    FOREIGN KEY (player_id, game_id)
        REFERENCES library (player_id, product_id) ON DELETE CASCADE ON UPDATE CASCADE
);

CREATE TABLE player_achievements (
    player_id    INTEGER   NOT NULL,
    game_id      INTEGER   NOT NULL,
    ach_no       SMALLINT  NOT NULL,
    unlocked_at  TIMESTAMP NOT NULL DEFAULT now(),
    PRIMARY KEY (player_id, game_id, ach_no),
    FOREIGN KEY (game_id, ach_no)
        REFERENCES achievements (game_id, ach_no) ON DELETE CASCADE ON UPDATE CASCADE,
    FOREIGN KEY (player_id, game_id)
        REFERENCES library (player_id, product_id) ON DELETE CASCADE ON UPDATE CASCADE
);

CREATE TABLE reviews (
    review_id    SERIAL    PRIMARY KEY,
    player_id    INTEGER
        REFERENCES players (user_id) ON DELETE SET NULL ON UPDATE CASCADE,
    game_id      INTEGER   NOT NULL
        REFERENCES games (product_id) ON DELETE CASCADE ON UPDATE CASCADE,
    recommended  BOOLEAN   NOT NULL,
    body         TEXT,
    created_at   TIMESTAMP NOT NULL DEFAULT now(),
    UNIQUE (player_id, game_id)
);

CREATE TABLE wishlist (
    player_id   INTEGER   NOT NULL
        REFERENCES players (user_id) ON DELETE CASCADE ON UPDATE CASCADE,
    product_id  INTEGER   NOT NULL
        REFERENCES products (product_id) ON DELETE CASCADE ON UPDATE CASCADE,
    added_at    TIMESTAMP NOT NULL DEFAULT now(),
    PRIMARY KEY (player_id, product_id)
);
