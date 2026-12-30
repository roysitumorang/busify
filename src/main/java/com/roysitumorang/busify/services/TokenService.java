package com.roysitumorang.busify.services;

import com.roysitumorang.busify.helper.Json;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Makes and checks sign-in tokens: JSON web tokens signed with RS256. */
public final class TokenService {
    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder DECODER = Base64.getUrlDecoder();

    private final String issuer;
    private final PrivateKey privateKey;
    private final PublicKey publicKey;

    /** @param privateKey PKCS#8 and @param publicKey X.509, both base64 without the PEM lines (see `make keys`) */
    public TokenService(String issuer, String privateKey, String publicKey) {
        this.issuer = issuer;
        try {
            KeyFactory factory = KeyFactory.getInstance("RSA");
            this.privateKey = factory.generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(privateKey)));
            this.publicKey = factory.generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(publicKey)));
        } catch (GeneralSecurityException | IllegalArgumentException exception) {
            throw new IllegalStateException(
                    "env RSA_PRIVATE_KEY or RSA_PUBLIC_KEY can't be read, make new ones with `make keys`", exception);
        }
    }

    record Claims(String iss, String sub, String jti, long iat, long exp) {
    }

    public String create(UUID tokenId, UUID userId, Instant createdAt, Instant expiredAt) {
        String header = encode(Map.of("alg", "RS256", "typ", "JWT"));
        String claims = encode(new Claims(
                issuer, userId.toString(), tokenId.toString(), createdAt.getEpochSecond(), expiredAt.getEpochSecond()));
        String content = header + "." + claims;
        try {
            Signature signature = Signature.getInstance("SHA256withRSA");
            signature.initSign(privateKey);
            signature.update(content.getBytes(StandardCharsets.US_ASCII));
            return content + "." + ENCODER.encodeToString(signature.sign());
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("cannot sign the token", exception);
        }
    }

    /**
     * Returns the token's id when we signed it and it hasn't expired. The algorithm is always RS256, whatever the
     * token's own header says, so nobody can pick a weaker one.
     */
    public Optional<UUID> verify(String token, Instant now) {
        String[] parts = token.split("\\.", -1);
        if (parts.length != 3) {
            return Optional.empty();
        }
        try {
            Signature signature = Signature.getInstance("SHA256withRSA");
            signature.initVerify(publicKey);
            signature.update((parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII));
            if (!signature.verify(DECODER.decode(parts[2]))) {
                return Optional.empty();
            }
            Claims claims = Json.fromText(new String(DECODER.decode(parts[1]), StandardCharsets.UTF_8), Claims.class);
            if (!issuer.equals(claims.iss()) || now.getEpochSecond() >= claims.exp()) {
                return Optional.empty();
            }
            return Optional.of(UUID.fromString(claims.jti()));
        } catch (GeneralSecurityException | IllegalArgumentException exception) {
            return Optional.empty();
        }
    }

    private static String encode(Object value) {
        return ENCODER.encodeToString(Json.toBytes(value));
    }
}
