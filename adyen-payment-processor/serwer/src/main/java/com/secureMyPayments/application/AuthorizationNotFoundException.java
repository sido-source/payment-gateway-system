package com.secureMyPayments.application;

public class AuthorizationNotFoundException extends RuntimeException {
    public AuthorizationNotFoundException(String authorizationId) {
        super("Authorization not found: " + authorizationId);
    }
}
