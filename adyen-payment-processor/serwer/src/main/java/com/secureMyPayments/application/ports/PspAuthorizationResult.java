package com.secureMyPayments.application.ports;

import com.secureMyPayments.domain.authorization.acl.CanonicalPspResult;

import java.util.Optional;

/**
 * PSP Authorization Result - Canonical format
 * 
 * This bridges PSP responses to domain
 * Adapters translate PSP-specific responses to this format
 * Application layer uses this to decide which domain methods to call
 */
public class PspAuthorizationResult {
    
    private final CanonicalPspResult canonicalResult;
    private final String pspReference;
    private final String pspRawCode;
    private final ScaDetails scaDetails;
    private final ErrorDetails errorDetails;
    private final String rawResponse;
    
    private PspAuthorizationResult(
            CanonicalPspResult canonicalResult,
            String pspReference,
            String pspRawCode,
            ScaDetails scaDetails,
            ErrorDetails errorDetails,
            String rawResponse) {
        this.canonicalResult = canonicalResult;
        this.pspReference = pspReference;
        this.pspRawCode = pspRawCode;
        this.scaDetails = scaDetails;
        this.errorDetails = errorDetails;
        this.rawResponse = rawResponse;
    }
    
    public static PspAuthorizationResult success(String pspReference, String rawCode, String rawResponse) {
        return new PspAuthorizationResult(
            CanonicalPspResult.AUTHORIZED,
            pspReference,
            rawCode,
            null,
            null,
            rawResponse
        );
    }
    
    public static PspAuthorizationResult declined(String rawCode, ErrorDetails errorDetails, String rawResponse) {
        return new PspAuthorizationResult(
            CanonicalPspResult.DECLINED,
            null,
            rawCode,
            null,
            errorDetails,
            rawResponse
        );
    }
    
    public static PspAuthorizationResult requiresSca(ScaDetails scaDetails, String rawCode, String rawResponse) {
        return new PspAuthorizationResult(
            CanonicalPspResult.SCA_REQUIRED,
            null,
            rawCode,
            scaDetails,
            null,
            rawResponse
        );
    }
    
    public static PspAuthorizationResult networkError(ErrorDetails errorDetails, String rawResponse) {
        return new PspAuthorizationResult(
            CanonicalPspResult.NETWORK_ERROR,
            null,
            "NETWORK_ERROR",
            null,
            errorDetails,
            rawResponse
        );
    }
    
    public static PspAuthorizationResult processingError(ErrorDetails errorDetails, String rawCode, String rawResponse) {
        return new PspAuthorizationResult(
            CanonicalPspResult.PROCESSING_ERROR,
            null,
            rawCode,
            null,
            errorDetails,
            rawResponse
        );
    }
    
    // Query methods
    public boolean isAuthorized() {
        return canonicalResult == CanonicalPspResult.AUTHORIZED;
    }
    
    public boolean isDeclined() {
        return canonicalResult == CanonicalPspResult.DECLINED;
    }
    
    public boolean requiresSca() {
        return canonicalResult == CanonicalPspResult.SCA_REQUIRED;
    }
    
    public boolean isError() {
        return canonicalResult == CanonicalPspResult.NETWORK_ERROR ||
               canonicalResult == CanonicalPspResult.PROCESSING_ERROR ||
               canonicalResult == CanonicalPspResult.INVALID_REQUEST;
    }
    
    public boolean isRetryable() {
        return canonicalResult == CanonicalPspResult.NETWORK_ERROR;
    }
    
    // Getters
    public CanonicalPspResult getCanonicalResult() { return canonicalResult; }
    public Optional<String> getPspReference() { return Optional.ofNullable(pspReference); }
    public String getPspRawCode() { return pspRawCode; }
    public Optional<ScaDetails> getScaDetails() { return Optional.ofNullable(scaDetails); }
    public Optional<ErrorDetails> getErrorDetails() { return Optional.ofNullable(errorDetails); }
    public String getRawResponse() { return rawResponse; }
    
    // Value objects
    public record ScaDetails(
        String challengeUrl,
        String challengeId,
        String scaMethod,
        java.time.Instant expiresAt
    ) {}
    
    public record ErrorDetails(
        String errorCode,
        String errorMessage,
        String errorCategory
    ) {}
}
