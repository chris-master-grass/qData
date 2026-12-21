-- The MySQL image runs these non-persistent settings in a temporary server.
-- Avoid flushing each individual seed statement to disk on Docker Desktop.
SET GLOBAL innodb_flush_log_at_trx_commit = 2;
SET GLOBAL sync_binlog = 0;
