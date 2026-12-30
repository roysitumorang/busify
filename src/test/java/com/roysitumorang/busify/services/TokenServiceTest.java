package com.roysitumorang.busify.services;

import com.roysitumorang.busify.cli.KeysCommand;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TokenServiceTest {
    private static final Instant NOW = Instant.parse("2027-01-01T00:00:00Z");
    private static final Instant TOMORROW = NOW.plus(Duration.ofDays(1));

    private static TokenService service(KeyPair keys, String issuer) {
        return new TokenService(
                issuer,
                Base64.getEncoder().encodeToString(keys.getPrivate().getEncoded()),
                Base64.getEncoder().encodeToString(keys.getPublic().getEncoded()));
    }

    @Test
    @DisplayName("USR-01: only an unchanged token that we signed and that hasn't expired works")
    void verify() {
        KeyPair keys = KeysCommand.generate();
        TokenService service = service(keys, "busify");
        UUID tokenId = UUID.randomUUID();
        String token = service.create(tokenId, UUID.randomUUID(), NOW, TOMORROW);
        assertEquals(Optional.of(tokenId), service.verify(token, NOW));
        assertTrue(service.verify(token, TOMORROW).isEmpty());
        assertTrue(service(KeysCommand.generate(), "busify").verify(token, NOW).isEmpty());
        assertTrue(service(keys, "someone else").verify(token, NOW).isEmpty());

        String[] parts = token.split("\\.");
        String otherClaims = service.create(UUID.randomUUID(), UUID.randomUUID(), NOW, TOMORROW).split("\\.")[1];
        assertTrue(service.verify(parts[0] + "." + otherClaims + "." + parts[2], NOW).isEmpty());
        // a header that asks for no signature
        String unsigned = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"alg\":\"none\"}".getBytes(StandardCharsets.UTF_8));
        assertTrue(service.verify(unsigned + "." + parts[1] + ".", NOW).isEmpty());
        for (String nonsense : List.of("", "a.b", "a.b.c", "...")) {
            assertTrue(service.verify(nonsense, NOW).isEmpty());
        }
    }
}
