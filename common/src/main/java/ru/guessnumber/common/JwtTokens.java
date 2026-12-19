package ru.guessnumber.common;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

public final class JwtTokens {
    private final NimbusJwtEncoder encoder;
    private final NimbusJwtDecoder decoder;
    public JwtTokens(String secret) {
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32)
            throw new IllegalArgumentException("JWT_SECRET must contain at least 32 bytes");
        var key = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        encoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));
        decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer("guess-number"));
    }
    public String issue(String username) {
        var now = Instant.now();
        var claims = JwtClaimsSet.builder().issuer("guess-number").subject(username)
                .issuedAt(now).expiresAt(now.plusSeconds(12 * 3600)).build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
    }
    public JwtDecoder decoder() { return decoder; }
    public Jwt verify(String token) {
        Jwt jwt = decoder.decode(token);
        if (jwt.getSubject() == null || jwt.getExpiresAt() == null || !jwt.getExpiresAt().isAfter(Instant.now()))
            throw new JwtException("Invalid token");
        return jwt;
    }
}
