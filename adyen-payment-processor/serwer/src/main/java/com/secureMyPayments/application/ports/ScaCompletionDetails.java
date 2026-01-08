package com.secureMyPayments.application.ports;

/**
 * SCA completion details after customer authenticates
 */
public record ScaCompletionDetails(
    String authorizationId,
    String challengeId,
    boolean success,
    String failureReason
) {
    public static ScaCompletionDetails success(String authorizationId, String challengeId) {
        return new ScaCompletionDetails(authorizationId, challengeId, true, null);
    }
    
    public static ScaCompletionDetails failure(String authorizationId, String challengeId, String reason) {
        return new ScaCompletionDetails(authorizationId, challengeId, false, reason);
    }
}
