-- Run in the payment-wallet MySQL database, in one session.
-- Populate ONLY with shop UUIDs verified as eligible/APPROVED in Auth User.
-- Review the list and take a database backup before running the transaction.
CREATE TEMPORARY TABLE approved_shop_ids (
    shop_id BINARY(16) PRIMARY KEY
);
-- Example (replace with verified UUIDs):
-- INSERT INTO approved_shop_ids VALUES (UUID_TO_BIN('00000000-0000-0000-0000-000000000000'));

SELECT BIN_TO_UUID(shop_id) AS shop_id FROM approved_shop_ids;

START TRANSACTION;
INSERT INTO wallets (id, shop_id, currency, available_balance, pending_balance, status, version)
SELECT UUID_TO_BIN(UUID()), shop_id, 'VND', 0, 0, 'ACTIVE', 0
FROM approved_shop_ids
ON DUPLICATE KEY UPDATE id = wallets.id;

INSERT INTO ledger_accounts (id, account_code, account_type, owner_type, owner_id, currency, status)
SELECT UUID_TO_BIN(UUID()), CONCAT('SELLER_PENDING:', BIN_TO_UUID(shop_id), ':VND'),
       'SELLER_PENDING', 'SHOP', shop_id, 'VND', 'ACTIVE'
FROM approved_shop_ids
ON DUPLICATE KEY UPDATE id = ledger_accounts.id;

INSERT INTO ledger_accounts (id, account_code, account_type, owner_type, owner_id, currency, status)
SELECT UUID_TO_BIN(UUID()), CONCAT('SELLER_AVAILABLE:', BIN_TO_UUID(shop_id), ':VND'),
       'SELLER_AVAILABLE', 'SHOP', shop_id, 'VND', 'ACTIVE'
FROM approved_shop_ids
ON DUPLICATE KEY UPDATE id = ledger_accounts.id;
COMMIT;

DROP TEMPORARY TABLE approved_shop_ids;
