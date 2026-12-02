package com.ishanchhabra.loan_origination.utility;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;

@Component
public class JwtUtil {

    public static final String ISSUER = "newgen-loan-origination";
    public static final String AUDIENCE = "newgen-loan-api";

    private final JwtEncoder encoder;
    private final long tokenTtlSeconds;

    public JwtUtil(JwtEncoder encoder, @Value("${app.auth.token-ttl-seconds:3600}") long tokenTtlSeconds) {
        if (tokenTtlSeconds <= 0) {
            throw new IllegalArgumentException("Access token lifetime must be positive");
        }
        this.encoder = encoder;
        this.tokenTtlSeconds = tokenTtlSeconds;
    }

    public String issue(long employeeId) {
        // Token lifetime follows the real clock even when the loan business date is overridden.
        Instant issuedAt = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(ISSUER)
                .audience(List.of(AUDIENCE))
                .subject(Long.toString(employeeId))
                .issuedAt(issuedAt)
                .expiresAt(issuedAt.plusSeconds(tokenTtlSeconds))
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }
}
