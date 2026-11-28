package dev.takar.inventory.domain;

public class AuthenticationFailedException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public AuthenticationFailedException() {
        super("Invalid username or password");
    }
}
