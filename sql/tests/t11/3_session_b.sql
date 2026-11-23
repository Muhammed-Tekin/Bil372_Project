-- T-11 oturum B: A'nın kilidini bekler; A commit edince bakiye 10 kaldığı için GS001 alır
-- Beklenen: 'Bakiye yetersiz (bakiye 10.00, fiyat 30.00)' hatası, A'nın commit saatinden sonra

SET search_path TO store;
BEGIN;
SET LOCAL ROLE app_player;
SELECT set_config('app.user_id','900011',true) \gset
SELECT 'B başladı ' || to_char(clock_timestamp(),'HH24:MI:SS.MS');
SELECT create_order() AS o \gset
\set ON_ERROR_STOP off
SELECT purchase_item(:o, 900105);
SELECT 'B bitti ' || to_char(clock_timestamp(),'HH24:MI:SS.MS');
ROLLBACK;
