package com.hzlgrn.pdxrail.data.db

import app.cash.sqldelight.db.SqlDriver

/**
 * Creates the arrivals freshness cache table if it doesn't exist.
 *
 * The SQLDelight schema version stays at 1, so installs that already have a
 * database file never get schema.create() run again and would be missing this
 * table. Running idempotent DDL at startup covers fresh installs, existing
 * installs and test databases alike. Keep in sync with ArrivalCache.sq.
 */
fun ensureArrivalCacheTable(driver: SqlDriver) {
    driver.execute(
        identifier = null,
        sql = "CREATE TABLE IF NOT EXISTS railsystem_arrival_cache (locids TEXT NOT NULL PRIMARY KEY, updated INTEGER NOT NULL)",
        parameters = 0,
    ) { }
}