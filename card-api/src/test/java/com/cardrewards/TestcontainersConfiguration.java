package com.cardrewards;

import java.io.IOException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.containers.Container.ExecResult;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.mssqlserver.MSSQLServerContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

/**
 * Starts throwaway databases in Docker and points the app at them. The same tests run on either database:
 * {@code ./mvnw verify} uses PostgreSQL, {@code ./mvnw verify -Dtest.db=sqlserver} uses SQL Server.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

    @Bean
    @ServiceConnection(name = "redis")
    GenericContainer<?> redis() {
        return new GenericContainer<>(DockerImageName.parse("redis:8.6.10-alpine")).withExposedPorts(6379);
    }

    @Bean
    DynamicPropertyRegistrar tokenIssuer() {
        return registry -> {
            registry.add("spring.security.oauth2.resourceserver.jwt.issuer-uri", () -> TestTokens.ISSUER);
            registry.add("spring.security.oauth2.resourceserver.jwt.jwk-set-uri", () -> TestTokens.JWKS_URI);
        };
    }

    @TestConfiguration(proxyBeanMethods = false)
    @ConditionalOnProperty(name = "test.db", havingValue = "postgresql", matchIfMissing = true)
    static class Postgres {

        @Bean
        @ServiceConnection
        PostgreSQLContainer postgres() {
            return new PostgreSQLContainer(DockerImageName.parse("postgres:17-alpine"));
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    @ConditionalOnProperty(name = "test.db", havingValue = "sqlserver")
    static class SqlServer {

        private static final String APP_PASSWORD = "Card-rewards-1";

        @Bean
        MSSQLServerContainer sqlServer() {
            return new MSSQLServerContainer(DockerImageName.parse("mcr.microsoft.com/mssql/server:2022-latest"))
                    .acceptLicense();
        }

        /** Sets the database up with the script an administrator would run, then connects as the application's login. */
        @Bean
        DynamicPropertyRegistrar sqlServerConnection(MSSQLServerContainer sqlServer)
                throws IOException, InterruptedException {
            sqlServer.copyFileToContainer(MountableFile.forHostPath("../docker/sqlserver/create-database.sql"), "/tmp/create.sql");
            ExecResult result = sqlServer.execInContainer("/opt/mssql-tools18/bin/sqlcmd", "-C", "-b", "-S", "localhost",
                    "-U", sqlServer.getUsername(), "-P", sqlServer.getPassword(),
                    "-v", "APP_PASSWORD=" + APP_PASSWORD, "-i", "/tmp/create.sql");
            if (result.getExitCode() != 0) {
                throw new IllegalStateException("create-database.sql failed: " + result.getStdout() + result.getStderr());
            }
            return registry -> {
                registry.add("spring.datasource.url", () -> "jdbc:sqlserver://%s:%d;databaseName=cardrewards;encrypt=true;"
                        .formatted(sqlServer.getHost(), sqlServer.getMappedPort(1433))
                        + "trustServerCertificate=true;sendStringParametersAsUnicode=false");
                registry.add("spring.datasource.username", () -> "cardrewards");
                registry.add("spring.datasource.password", () -> APP_PASSWORD);
            };
        }
    }
}
