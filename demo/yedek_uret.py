"""Demo yedekleri: demo senaryosunun (docs/08) veritabanı adımlarının psql çıktıları.

Demo sırasında bir şey çalışmazsa bu dosyalar gösterilir. Hiçbir adım veriyi kalıcı olarak
değiştirmez: denemeler ROLLBACK ile geri alınır, adım 7'nin test verisi sonunda silinir.

Çalıştırma (proje kök klasöründe, demo.sql'den sonra):
    python demo/yedek_uret.py
Bağlantı: psql -U postgres -d game_store (parola pgpass'ten; PGPASSWORD de kullanılabilir).
Çıktılar: demo/yedek/*.txt (her seferinde yeniden yazılır).
"""
import os
import subprocess
import sys
import time
from datetime import datetime
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "demo" / "yedek"
QUERIES = ROOT / "app" / "src" / "main" / "resources" / "sql" / "queries"
PSQL = ["psql", "-w", "-U", "postgres", "-d", "game_store", "-X", "-a", "-P", "pager=off"]
# psql'in kendi mesajları (satır sayısı, hata öneki) İngilizce ve ASCII olsun: Windows konsol
# kod sayfasıyla UTF-8 veri karışmasın. Sunucu mesajları da lc_messages=C ile İngilizce.
ENV = dict(os.environ, PGCLIENTENCODING="UTF8", PGOPTIONS="-c lc_messages=C", LC_ALL="C", LANG="C")


def psql(sql, extra=()):
    """SQL'i psql'e verir; komutlar (-a) ve hatalar yerinde, bütün çıktıyı döndürür."""
    r = subprocess.run(PSQL + list(extra), input=sql.encode("utf8"),
                       stdout=subprocess.PIPE, stderr=subprocess.STDOUT, env=ENV)
    return r.stdout.decode("utf8", "replace")


def value(sql):
    r = subprocess.run(["psql", "-w", "-U", "postgres", "-d", "game_store", "-X", "-tA"],
                       input=sql.encode("utf8"), capture_output=True, env=ENV)
    if r.returncode:
        sys.exit(r.stderr.decode("utf8", "replace"))
    return r.stdout.decode("utf8").strip()


def write(name, title, body):
    stamp = datetime.now().strftime("%d.%m.%Y %H:%M")
    (OUT / name).write_text(f"-- {title}\n-- Üretildi: {stamp}, demo/yedek_uret.py\n\n{body}",
                            encoding="utf8", newline="\n")
    print("yazıldı", name)


def user_id(username):
    uid = value(f"SELECT user_id FROM store.users WHERE username = '{username}';")
    if not uid:
        sys.exit(f"{username} yok: önce data-gen/demo.sql çalıştırın")
    return int(uid)


def step2_row_counts():
    tables = value("SELECT string_agg(quote_ident(relname), ',' ORDER BY relname) FROM pg_class "
                   "WHERE relnamespace = 'store'::regnamespace AND relkind = 'r';").split(",")
    union = "\nUNION ALL ".join(f"SELECT '{t}' AS tablo, count(*) AS satir FROM store.{t}" for t in tables)
    sql = (f"SELECT * FROM ({union}) t ORDER BY satir DESC;\n"
           "SELECT pg_size_pretty(pg_database_size('game_store')) AS veritabani_boyutu;\n")
    write("02_satir_sayilari.txt", "Adım 2: tabloların satır sayıları ve veritabanı boyutu", psql(sql))


def step3_permission(player):
    sql = f"""SET search_path TO store;
BEGIN;
SET LOCAL ROLE app_player;
SELECT set_config('app.user_id', '{player}', true);
-- Oyuncu kendi bakiyesini görebilir...
SELECT wallet_balance FROM v_player_profile WHERE player_id = {player};
-- ...ama doğrudan değiştiremez
UPDATE players SET wallet_balance = 999999 WHERE user_id = {player};
ROLLBACK;
BEGIN;
SET LOCAL ROLE app_player;
-- Kütüphaneye doğrudan ekleme de yasak
INSERT INTO library (player_id, product_id, source) VALUES ({player}, 1, 'PURCHASE');
ROLLBACK;
"""
    write("03_yetki_reddi.txt", "Adım 3: app_player bakiyeyi ve kütüphaneyi doğrudan değiştiremez", psql(sql))


def step7_concurrency():
    t11 = ROOT / "sql" / "tests" / "t11"
    fixture = psql((t11 / "1_fixture.sql").read_text(encoding="utf8"))
    # Betikler stdin'den verilir (-f ile verilince hata satırında Windows yolu bozuk yazılıyor)
    a = subprocess.Popen(PSQL, stdin=subprocess.PIPE, stdout=subprocess.PIPE,
                         stderr=subprocess.STDOUT, env=ENV)
    a.stdin.write((t11 / "2_session_a.sql").read_bytes())
    a.stdin.close()
    time.sleep(1)
    b = psql((t11 / "3_session_b.sql").read_text(encoding="utf8"))
    a_out = a.stdout.read().decode("utf8", "replace")
    a.wait()
    state = psql("SELECT wallet_balance FROM store.players WHERE user_id = 900011;\n"
                 "SELECT count(*) AS kutuphane FROM store.library WHERE player_id = 900011;\n")
    cleanup = psql((t11 / "4_cleanup.sql").read_text(encoding="utf8"))
    body = ("== Test verisi (bakiye 60; ürünler 50 ve 30 TL)\n" + fixture +
            "\n== Oturum A (1. pencere)\n" + a_out +
            "\n== Oturum B (2. pencere, A'dan 1 sn sonra başladı)\n" + b +
            "\n== Sonuç\n" + state + "\n== Temizlik\n" + cleanup)
    write("07_eszamanli_satin_alma.txt",
          "Adım 7: iki oturumda eşzamanlı satın alma (sql/tests/t11); B, A'nın kilidini bekler ve GS001 alır",
          body)


def step9_rls(publisher):
    sql = f"""SET search_path TO store;
SELECT count(*) AS butun_urunler FROM products;
BEGIN;
SET LOCAL ROLE app_publisher;
SELECT set_config('app.user_id', '{publisher}', true);
-- Yayıncı yalnızca kendi ürünlerini görür (RLS)
SELECT count(*) AS gorunen_urunler, count(DISTINCT publisher_id) AS yayinci_sayisi FROM products;
SELECT product_id, title, base_price, is_listed FROM products ORDER BY product_id;
-- Satış raporu da yalnızca kendi ürünleri
SELECT title, month, units_sold, net_revenue FROM v_publisher_sales ORDER BY month DESC, title LIMIT 10;
-- Başka yayıncının ürününü değiştirme denemesi: RLS yüzünden 0 satır
UPDATE products SET base_price = 1 WHERE publisher_id <> {publisher};
-- Sipariş tablosu tamamen kapalı
SELECT count(*) FROM orders;
ROLLBACK;
"""
    write("09_rls_yayinci.txt", "Adım 9: demo_publisher yalnızca kendi ürünlerini ve satışlarını görür", psql(sql))


def step10_queries():
    for n in range(1, 8):
        q = (QUERIES / f"q{n}.sql").read_text(encoding="utf8").strip().rstrip(";")
        sql = ("SET search_path TO store;\n\\timing on\n"
               f"SELECT * FROM (\n{q}\n) sonuc LIMIT 20;\n")
        write(f"10_sorgu_{n}.txt", f"Adım 10: analitik sorgu {n} (ilk 20 satır; süre \\timing satırında)",
              psql(sql))


def step11_explain():
    v = value("""
        WITH popular AS (SELECT game_id FROM store.player_achievements
                          GROUP BY game_id ORDER BY count(*) DESC, game_id LIMIT 1)
        SELECT (SELECT buyer_id FROM store.orders GROUP BY buyer_id ORDER BY count(*) DESC, buyer_id LIMIT 1),
               (SELECT game_id FROM popular),
               (SELECT min(s.player_id) FROM store.play_sessions s WHERE s.game_id = (SELECT game_id FROM popular));
    """).split("|")
    heavy, game, player_of_game = v
    q6 = (QUERIES / "q6.sql").read_text(encoding="utf8").strip().rstrip(";")
    jobs = [
        ("11_explain_siparisler.txt", "son 20 sipariş (ix_orders_buyer_date)",
         f"SELECT order_id, order_date, total_amount, status FROM orders WHERE buyer_id = {heavy} "
         "ORDER BY order_date DESC LIMIT 20"),
        ("11_explain_cuzdan.txt", "son 50 cüzdan hareketi (ix_wallet_tx_player_created)",
         f"SELECT tx_id, created_at, tx_type, amount FROM wallet_transactions WHERE player_id = {heavy} "
         "ORDER BY created_at DESC LIMIT 50"),
        ("11_explain_oynama_suresi.txt", "bir oyundaki oynama süresi (ix_play_sessions_player_game)",
         "SELECT sum(EXTRACT(EPOCH FROM (end_time - start_time))) / 60 AS minutes FROM play_sessions "
         f"WHERE player_id = {player_of_game} AND game_id = {game}"),
        ("11_explain_sorgu6.txt", "sorgu 6 (ix_play_sessions_player_game, Index Only Scan)", q6),
    ]
    for name, title, q in jobs:
        sql = f"""SET search_path TO store;
-- 1) İndeksler açık
BEGIN;
EXPLAIN (ANALYZE, BUFFERS) {q};
ROLLBACK;
-- 2) Performans ekranındaki gibi: indeks kullanımı yalnızca bu transaction'da kapalı
BEGIN;
SET LOCAL enable_indexscan = off;
SET LOCAL enable_indexonlyscan = off;
SET LOCAL enable_bitmapscan = off;
EXPLAIN (ANALYZE, BUFFERS) {q};
ROLLBACK;
"""
        write(name, f"Adım 11: {title}, indeksli ve indekssiz plan", psql(sql))


def step12_restrict(player):
    sql = f"""SET search_path TO store;
SELECT count(*) AS siparis_sayisi FROM orders WHERE buyer_id = {player};
BEGIN;
-- Siparişi olan oyuncu silinemez: orders.buyer_id ON DELETE RESTRICT
DELETE FROM users WHERE user_id = {player};
ROLLBACK;
"""
    write("12_silme_restrict.txt", "Adım 12: siparişi olan oyuncuyu silme denemesi (RESTRICT)", psql(sql))


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    player, publisher = user_id("demo_player"), user_id("demo_publisher")
    step2_row_counts()
    step3_permission(player)
    step7_concurrency()
    step9_rls(publisher)
    step10_queries()
    step11_explain()
    step12_restrict(player)


if __name__ == "__main__":
    main()
