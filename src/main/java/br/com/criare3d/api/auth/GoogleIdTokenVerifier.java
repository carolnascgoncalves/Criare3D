package br.com.criare3d.api.auth;

import java.util.Arrays;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Service;

/** Validates Google ID tokens server-side before associating them with a Cost3D account. */
@Service
public class GoogleIdTokenVerifier {
    private final List<String> clientIds;
    private volatile JwtDecoder decoder;

    public GoogleIdTokenVerifier(@Value("${criare.api.google.client-ids:}") String configuredIds) {
        this.clientIds = Arrays.stream(configuredIds.split(","))
                .map(String::trim).filter(value -> !value.isBlank()).toList();
    }

    public String verifiedEmail(String idToken, String expectedNonce) {
        if (idToken == null || idToken.isBlank() || expectedNonce == null || expectedNonce.isBlank() || clientIds.isEmpty())
            throw ApiAuthService.invalido();
        try {
            Jwt claims = decoder().decode(idToken);
            if (!clientIds.stream().anyMatch(claims.getAudience()::contains)
                    || !Boolean.TRUE.equals(claims.getClaim("email_verified"))
                    || !expectedNonce.equals(claims.getClaimAsString("nonce")))
                throw ApiAuthService.invalido();
            String email = claims.getClaimAsString("email");
            if (email == null || email.isBlank()) throw ApiAuthService.invalido();
            return email;
        } catch (JwtException ex) {
            throw ApiAuthService.invalido();
        }
    }

    private JwtDecoder decoder() {
        JwtDecoder current = decoder;
        if (current != null) return current;
        synchronized (this) {
            if (decoder == null) {
                NimbusJwtDecoder created = NimbusJwtDecoder
                        .withJwkSetUri("https://www.googleapis.com/oauth2/v3/certs").build();
                OAuth2TokenValidator<Jwt> audience = token -> clientIds.stream()
                        .anyMatch(token.getAudience()::contains)
                        ? OAuth2TokenValidatorResult.success()
                        : OAuth2TokenValidatorResult.failure(new org.springframework.security.oauth2.core.OAuth2Error("invalid_token"));
                created.setJwtValidator(new org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator<>(
                        JwtValidators.createDefaultWithIssuer("https://accounts.google.com"), audience));
                decoder = created;
            }
            return decoder;
        }
    }
}
