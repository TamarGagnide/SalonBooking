package com.salonbooking.security;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.salonbooking.domain.Customer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TokenServiceTest {

    private static final String SECRET = "unit-test-secret-unit-test-secret-0123456789";

    private SecretKey key;
    private JwtDecoder decoder;
    private TokenService tokenService;
    private Customer customer;

    @BeforeEach
    void setUp() throws Exception {
        key = new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
        tokenService = new TokenService(new NimbusJwtEncoder(new ImmutableSecret<>(key)), 60);
        customer = new Customer("Ana", "ana@example.com", "hash");
        var idField = Customer.class.getDeclaredField("id");
        idField.setAccessible(true);
        idField.set(customer, 42L);
    }

    @Test
    void issuedToken_decodesToTheCustomerIdAndExpiresInTheFuture() {
        Jwt jwt = decoder.decode(tokenService.issue(customer));

        assertThat(TokenService.customerId(jwt)).isEqualTo(42L);
        assertThat(jwt.getClaimAsString("name")).isEqualTo("Ana");
        assertThat(jwt.getClaimAsString("role")).isEqualTo("CUSTOMER");
        assertThat(jwt.getExpiresAt()).isAfter(Instant.now());
    }

    @Test
    void tokenSignedWithAnotherSecret_isRejected() {
        SecretKey otherKey = new SecretKeySpec(
                "another-secret-another-secret-0123456789ab".getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        TokenService forged = new TokenService(new NimbusJwtEncoder(new ImmutableSecret<>(otherKey)), 60);

        String forgedToken = forged.issue(customer);

        assertThatThrownBy(() -> decoder.decode(forgedToken)).isInstanceOf(BadJwtException.class);
    }

    @Test
    void expiredToken_isRejected() {
        Instant twoHoursAgo = Instant.now().minusSeconds(7200);
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("salonbooking").subject("42")
                .issuedAt(twoHoursAgo).expiresAt(twoHoursAgo.plusSeconds(3600)) // expired an hour ago
                .build();
        String expired = new NimbusJwtEncoder(new ImmutableSecret<>(key))
                .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();

        assertThatThrownBy(() -> decoder.decode(expired)).isInstanceOf(BadJwtException.class);
    }

    @Test
    void tamperedPayload_isRejected() {
        String token = tokenService.issue(customer);
        String[] parts = token.split("\\.");
        // Swap in a payload for another customer but keep the original signature
        String evilPayload = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(
                ("{\"sub\":\"1\",\"iss\":\"salonbooking\",\"exp\":" + (Instant.now().getEpochSecond() + 3600) + "}")
                        .getBytes(StandardCharsets.UTF_8));
        String tampered = parts[0] + "." + evilPayload + "." + parts[2];

        assertThatThrownBy(() -> decoder.decode(tampered)).isInstanceOf(BadJwtException.class);
    }
}
