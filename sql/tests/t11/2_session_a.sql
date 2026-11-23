-- T-11 oturum A: kilidi alır, 4 saniye bekler, commit eder

SET search_path TO store;
BEGIN;
SET LOCAL ROLE app_player;
SELECT set_config('app.user_id','900011',true) \gset
SELECT create_order() AS o \gset
SELECT purchase_item(:o, 900102);
SELECT 'A kilitledi ' || to_char(clock_timestamp(),'HH24:MI:SS.MS');
SELECT pg_sleep(4);
SELECT finalize_order(:o);
COMMIT;
SELECT 'A commit ' || to_char(clock_timestamp(),'HH24:MI:SS.MS');
