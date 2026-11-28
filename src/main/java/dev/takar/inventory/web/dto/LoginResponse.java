package dev.takar.inventory.web.dto;

import dev.takar.inventory.security.JwtService.IssuedToken;

public record LoginResponse(String accessToken, String tokenType, long expiresInSeconds) {

    public static LoginResponse from(IssuedToken token) {
        return new LoginResponse(token.accessToken(), token.tokenType(), token.expiresInSeconds());
    }
}
