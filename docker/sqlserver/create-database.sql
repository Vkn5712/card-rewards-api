-- Run once by an administrator: sqlcmd -v APP_PASSWORD="..." -i create-database.sql
-- The application gets its own login, limited to its own database. It never connects as "sa".
IF DB_ID('cardrewards') IS NULL CREATE DATABASE cardrewards;
GO
-- By default a SQL Server reader waits for a writer's row lock, so looking at a card would hang while a
-- purchase on it is being decided. With this on, readers see the last committed row, as in PostgreSQL.
ALTER DATABASE cardrewards SET READ_COMMITTED_SNAPSHOT ON WITH ROLLBACK IMMEDIATE;
GO
IF SUSER_ID('cardrewards') IS NULL
    CREATE LOGIN cardrewards WITH PASSWORD = '$(APP_PASSWORD)', DEFAULT_DATABASE = cardrewards;
GO
USE cardrewards;
GO
IF USER_ID('cardrewards') IS NULL
BEGIN
    CREATE USER cardrewards FOR LOGIN cardrewards;
    ALTER ROLE db_owner ADD MEMBER cardrewards; -- of this database only; Flyway creates the tables
END
GO
