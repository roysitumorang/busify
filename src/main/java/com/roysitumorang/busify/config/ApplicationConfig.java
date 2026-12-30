package com.roysitumorang.busify.config;

import java.time.Duration;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;

/** Every setting of the server, read once at the start. .env.sample explains each variable. */
public record ApplicationConfig(
        int port,
        ZoneId timeZone,
        Duration shutdownTimeout,
        String databaseUrl,
        int databaseMaxConnections,
        String kafkaBrokers,
        String kafkaPrefix,
        short kafkaReplicationFactor,
        String jwtIssuer,
        String rsaPrivateKey,
        String rsaPublicKey,
        Duration accessTokenAge,
        int loginMaxFailedAttempts,
        Duration loginLockoutDuration,
        List<String> corsOrigins,
        KaseraConfig kasera,
        KirimEmailConfig kirimEmail,
        FirebaseConfig firebase) {

    public static ApplicationConfig from(Environment environment) {
        return new ApplicationConfig(
                environment.number("PORT", 8080, 0, 65_535),
                ZoneId.of(environment.optional("TIME_ZONE", "Asia/Jakarta")),
                Duration.ofSeconds(environment.number("SHUTDOWN_TIMEOUT_SECONDS", 20, 1, 300)),
                environment.required("DB_URL"),
                environment.number("DB_MAX_CONNECTIONS", 10, 2, 200),
                environment.required("KAFKA_BROKERS"),
                environment.optional("KAFKA_PREFIX", "busify"),
                (short) environment.number("KAFKA_REPLICATION_FACTOR", 1, 1, 9),
                environment.optional("JWT_ISSUER", "busify"),
                environment.required("RSA_PRIVATE_KEY"),
                environment.required("RSA_PUBLIC_KEY"),
                Duration.ofMinutes(environment.number("ACCESS_TOKEN_AGE_MINUTES", 720, 1, 43_200)),
                environment.number("LOGIN_MAX_FAILED_ATTEMPTS", 5, 1, 100),
                Duration.ofMinutes(environment.number("LOGIN_LOCKOUT_MINUTES", 15, 1, 1_440)),
                Arrays.stream(environment.optional("CORS_ORIGINS", "").split(","))
                        .map(String::strip)
                        .filter(origin -> !origin.isEmpty())
                        .toList(),
                KaseraConfig.from(environment),
                KirimEmailConfig.from(environment),
                FirebaseConfig.from(environment));
    }
}
