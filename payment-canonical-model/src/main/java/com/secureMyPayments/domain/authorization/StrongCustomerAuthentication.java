package com.secureMyPayments.domain.authorization;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * StrongCustomerAuthentication - PSD2/3DS Authentication Domain Object
 * 
 * PURE DOMAIN ENTITY - No PSP-specific knowledge!
 * 
 * Represents Strong Customer Authentication as mandated by PSD2.
 * Typically implemented via 3D Secure (3DS) protocol.
 * 
 * Responsibilities:
 * - Manage SCA lifecycle
 * - Track challenge status
 * - Enforce SCA state transitions
 * 
 * Does NOT:
 * - Parse PSP webhook responses (Application layer does this)
 * - Know about PSP-specific protocols (Application layer handles this)
 * - Decide when to expire (Application layer schedules this)
 * 
 * Industry equivalent:
 * - Stripe: PaymentIntent.next_action
 * - Adyen: PaymentResponse.action
 * - Braintree: Transaction.threeDSecureInfo
 */
public class StrongCustomerAuthentication {
    
    private final ScaStatus status;
    private final ScaMethod method;
    private final String challengeUrl;
    private final String challengeId;
    private final Instant issuedAt;
    private final Instant expiresAt;
    
    // Private constructor - use factory methods
    private StrongCustomerAuthentication(
            ScaStatus status,
            ScaMethod method,
            String challengeUrl,
            String challengeId,
            Instant issuedAt,
            Instant expiresAt) {
        
        this.status = Objects.requireNonNull(status, "status is required");
        this.method = method;
        this.challengeUrl = challengeUrl;
        this.challengeId = challengeId;
        this.issuedAt = issuedAt;
        this.expiresAt = expiresAt;
    }
    
    // ============================================
    // FACTORY METHODS
    // ============================================
    
    /**
     * SCA not required for this authorization
     * 
     * Used when: PSP determines no authentication needed (low amount, low risk, etc.)
     */
    public static StrongCustomerAuthentication notRequired() {
        return new StrongCustomerAuthentication(
            ScaStatus.NOT_REQUIRED,
            null, // no method
            null, // no challenge URL
            null, // no challenge ID
            null, // no issue time
            null  // no expiry
        );
    }
    
    /**
     * Issue SCA challenge to customer
     * 
     * Called by: Application layer when PSP requires customer authentication
     * Initial state: CHALLENGE_ISSUED
     * 
     * @param method Authentication method (3DS1, 3DS2, biometric, etc.)
     * @param challengeUrl URL where customer should authenticate
     * @param challengeId PSP's challenge identifier
     * @param expiresAt When challenge expires
     */
    public static StrongCustomerAuthentication issueChallenge(
            ScaMethod method,
            String challengeUrl,
            String challengeId,
            Instant expiresAt) {
        
        Objects.requireNonNull(method, "method is required");
        Objects.requireNonNull(challengeUrl, "challengeUrl is required");
        Objects.requireNonNull(challengeId, "challengeId is required");
        Objects.requireNonNull(expiresAt, "expiresAt is required");
        
        return new StrongCustomerAuthentication(
            ScaStatus.CHALLENGE_ISSUED,
            method,
            challengeUrl,
            challengeId,
            Instant.now(),
            expiresAt
        );
    }
    
    // ============================================
    // STATE TRANSITION METHODS
    // ============================================
    
    /**
     * Mark customer as currently authenticating
     * 
     * Transition: CHALLENGE_ISSUED → CUSTOMER_AUTHENTICATING
     * Called by: Application layer when customer clicks authentication link
     * Business rule: Can only transition from CHALLENGE_ISSUED
     */
    public StrongCustomerAuthentication markAuthenticating() {
        if (this.status != ScaStatus.CHALLENGE_ISSUED) {
            throw new IllegalStateException(
                String.format("Cannot mark authenticating from status: %s (must be CHALLENGE_ISSUED)", this.status)
            );
        }
        
        return new StrongCustomerAuthentication(
            ScaStatus.CUSTOMER_AUTHENTICATING,
            this.method,
            this.challengeUrl,
            this.challengeId,
            this.issuedAt,
            this.expiresAt
        );
    }
    
    /**
     * Mark authentication as succeeded
     * 
     * Transition: CHALLENGE_ISSUED/CUSTOMER_AUTHENTICATING → SUCCEEDED
     * Called by: Application layer after interpreting PSP success response
     * Business rule: Can only succeed from active challenge states
     */
    public StrongCustomerAuthentication markSucceeded() {
        if (this.status != ScaStatus.CHALLENGE_ISSUED && 
            this.status != ScaStatus.CUSTOMER_AUTHENTICATING) {
            throw new IllegalStateException(
                String.format("Cannot mark succeeded from status: %s", this.status)
            );
        }
        
        return new StrongCustomerAuthentication(
            ScaStatus.SUCCEEDED,
            this.method,
            this.challengeUrl,
            this.challengeId,
            this.issuedAt,
            this.expiresAt
        );
    }
    
    /**
     * Mark authentication as failed
     * 
     * Transition: CHALLENGE_ISSUED/CUSTOMER_AUTHENTICATING → FAILED
     * Called by: Application layer after interpreting PSP failure response
     * Business rule: Cannot fail if not required or already completed
     */
    public StrongCustomerAuthentication markFailed() {
        if (this.status == ScaStatus.NOT_REQUIRED) {
            throw new IllegalStateException("Cannot mark as failed when SCA not required");
        }
        
        if (this.status == ScaStatus.SUCCEEDED || 
            this.status == ScaStatus.FAILED || 
            this.status == ScaStatus.EXPIRED) {
            throw new IllegalStateException(
                String.format("Cannot mark failed from terminal status: %s", this.status)
            );
        }
        
        return new StrongCustomerAuthentication(
            ScaStatus.FAILED,
            this.method,
            this.challengeUrl,
            this.challengeId,
            this.issuedAt,
            this.expiresAt
        );
    }
    
    /**
     * Mark challenge as expired
     * 
     * Transition: CHALLENGE_ISSUED/CUSTOMER_AUTHENTICATING → EXPIRED
     * Called by: Application layer when expiry time reached
     * Business rule: Can only expire active challenges
     */
    public StrongCustomerAuthentication markExpired() {
        if (this.status == ScaStatus.NOT_REQUIRED) {
            throw new IllegalStateException("Cannot mark as expired when SCA not required");
        }
        
        if (this.status == ScaStatus.SUCCEEDED || 
            this.status == ScaStatus.FAILED || 
            this.status == ScaStatus.EXPIRED) {
            throw new IllegalStateException(
                String.format("Cannot mark expired from terminal status: %s", this.status)
            );
        }
        
        return new StrongCustomerAuthentication(
            ScaStatus.EXPIRED,
            this.method,
            this.challengeUrl,
            this.challengeId,
            this.issuedAt,
            this.expiresAt
        );
    }
    
    // ============================================
    // QUERY METHODS (Read-only)
    // ============================================
    
    public boolean isRequired() {
        return status != ScaStatus.NOT_REQUIRED;
    }
    
    public boolean isInProgress() {
        return status == ScaStatus.CHALLENGE_ISSUED || 
               status == ScaStatus.CUSTOMER_AUTHENTICATING;
    }
    
    public boolean isCompleted() {
        return status == ScaStatus.SUCCEEDED ||
               status == ScaStatus.FAILED ||
               status == ScaStatus.EXPIRED;
    }
    
    public boolean isSuccessful() {
        return status == ScaStatus.SUCCEEDED;
    }
    
    public boolean hasFailed() {
        return status == ScaStatus.FAILED;
    }
    
    public boolean hasExpired() {
        if (expiresAt == null) {
            return false;
        }
        return status == ScaStatus.EXPIRED ||
               Instant.now().isAfter(expiresAt);
    }
    
    public boolean isThreeDS2() {
        return method == ScaMethod.THREE_DS_V2;
    }
    
    // ============================================
    // GETTERS
    // ============================================
    
    public ScaStatus getStatus() {
        return status;
    }
    
    public Optional<ScaMethod> getMethod() {
        return Optional.ofNullable(method);
    }
    
    /**
     * Get URL where customer should be redirected for authentication
     */
    public Optional<String> getChallengeUrl() {
        return Optional.ofNullable(challengeUrl);
    }
    
    /**
     * Get PSP's challenge identifier
     */
    public Optional<String> getChallengeId() {
        return Optional.ofNullable(challengeId);
    }
    
    public Optional<Instant> getIssuedAt() {
        return Optional.ofNullable(issuedAt);
    }
    
    public Optional<Instant> getExpiresAt() {
        return Optional.ofNullable(expiresAt);
    }
    
    // ============================================
    // EQUALS & HASHCODE
    // ============================================
    
    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        StrongCustomerAuthentication that = (StrongCustomerAuthentication) o;
        return status == that.status &&
               method == that.method &&
               Objects.equals(challengeId, that.challengeId);
    }
    
    @Override
    public int hashCode() {
        return Objects.hash(status, method, challengeId);
    }
    
    @Override
    public String toString() {
        return "StrongCustomerAuthentication{" +
               "status=" + status +
               ", method=" + method +
               ", hasChallenge=" + (challengeUrl != null) +
               ", challengeId='" + challengeId + '\'' +
               ", expiresAt=" + expiresAt +
               '}';
    }
}
