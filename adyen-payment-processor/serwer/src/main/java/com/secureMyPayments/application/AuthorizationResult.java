package com.secureMyPayments.application;

import com.secureMyPayments.domain.authorization.Authorization;
import com.secureMyPayments.domain.authorization.AuthorizationStatus;

/**
 * Result DTO for authorization operations
 * Returned to presentation layer
 */
public class AuthorizationResult {
    
    private final String authorizationId;
    private final String merchantReference;
    private final AuthorizationStatus status;
    private final String pspReference;
    private final ScaInfo scaInfo;
    private final FailureInfo failureInfo;
    
    private AuthorizationResult(
            String authorizationId,
            String merchantReference,
            AuthorizationStatus status,
            String pspReference,
            ScaInfo scaInfo,
            FailureInfo failureInfo) {
        this.authorizationId = authorizationId;
        this.merchantReference = merchantReference;
        this.status = status;
        this.pspReference = pspReference;
        this.scaInfo = scaInfo;
        this.failureInfo = failureInfo;
    }
    
    public static AuthorizationResult fromDomain(Authorization authorization) {
        ScaInfo scaInfo = authorization.getSca()
            .map(sca -> new ScaInfo(
                sca.getChallengeUrl().orElse(null),
                sca.getStatus().name(),
                sca.getExpiresAt().orElse(null).toString()
            ))
            .orElse(null);
        
        FailureInfo failureInfo = authorization.getFailure()
            .map(failure -> new FailureInfo(
                failure.getReason(),
                failure.getCategory().name()
            ))
            .orElse(null);
        
        return new AuthorizationResult(
            authorization.getAuthorizationId(),
            authorization.getMerchantReference(),
            authorization.getStatus(),
            authorization.getPspReference().orElse(null),
            scaInfo,
            failureInfo
        );
    }
    
    // Getters
    public String getAuthorizationId() { return authorizationId; }
    public String getMerchantReference() { return merchantReference; }
    public AuthorizationStatus getStatus() { return status; }
    public String getPspReference() { return pspReference; }
    public ScaInfo getScaInfo() { return scaInfo; }
    public FailureInfo getFailureInfo() { return failureInfo; }
    
    public record ScaInfo(String challengeUrl, String status, String expiresAt) {}
    public record FailureInfo(String reason, String category) {}
}
