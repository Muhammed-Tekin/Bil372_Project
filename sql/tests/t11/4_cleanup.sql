-- T-11 test verisini siler

SET search_path TO store;
DELETE FROM wallet_transactions WHERE player_id = 900011;
DELETE FROM library WHERE player_id = 900011;
DELETE FROM order_items WHERE recipient_id = 900011;
DELETE FROM orders WHERE buyer_id = 900011;
DELETE FROM games WHERE product_id IN (900102, 900105);
DELETE FROM products WHERE product_id IN (900102, 900105);
DELETE FROM players WHERE user_id = 900011;
DELETE FROM publishers WHERE user_id = 900001;
DELETE FROM users WHERE user_id IN (900001, 900011);
