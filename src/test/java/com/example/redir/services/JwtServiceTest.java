package com.example.redir.services;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.Base64;

import org.junit.jupiter.api.Test;

class JwtServiceTest {

    @Test
    void createsAndParsesTokenWithBase64EncodedSecret() {
        assertTokenRoundTrip(Base64.getEncoder().encodeToString(keyBytes()));
    }

    @Test
    void createsAndParsesTokenWithBase64UrlEncodedSecret() {
        assertTokenRoundTrip(Base64.getUrlEncoder().withoutPadding().encodeToString(keyBytes()));
    }

    private static byte[] keyBytes() {
        byte[] keyBytes = new byte[32];
        Arrays.fill(keyBytes, (byte) 0xff);
        return keyBytes;
    }

    private static void assertTokenRoundTrip(String encodedSecret) {
        JwtService jwtService = new JwtService(encodedSecret);
        String token = jwtService.createToken("user@example.com");

        assertThat(jwtService.getSubject(token)).isEqualTo("user@example.com");
    }
}
