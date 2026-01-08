package com.secureMyPayments.domain.authorization;

import com.secureMyPayments.domain.commons.Money;
import com.secureMyPayments.domain.paymentProfile.PaymentMethod;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Authorization - Intent to Reserve Funds on a Payment Method
 * 
 * PURE DOMAIN AGGREGATE - No PSP-specific knowledge!
 * 
 * Responsibilities:
 * - Manage authorization lifecycle
 * - Enforce state transition rules
 * - Protect business invariants
 * - Capture successful payment method
 * 
 * Does NOT:
 * - Interpret PSP response codes (Application layer does this)
 * - Know about HTTP (Infrastructure layer handles this)
 * - Decide retry logic (Application layer orchestrates this)
 * 
 * Industry equivalent:
 * - Stripe: PaymentIntent
 * - Adyen: PaymentRequest
 * - Braintree: Transaction
 */
public class Authorization {
    
    private final String authorizationId;
    private final String merchantReference;
    private final AuthorizationStatus status;
    private Money authorizedMoney;
    
    // Successful payment method (only when AUTHORIZED)
    private final PaymentMethod paymentMethod;
    
    // SCA/3DS details (when customer action required)
    private final StrongCustomerAuthentication sca;
    
    // Failure details (when DECLINED or FAILED)
    private final AuthorizationFailure failure;
    
    // PSP's reference (when AUTHORIZED)
    private final String pspReference;
    
    // Audit trail (all PSP communications)
    private final List<PSPCommunication> communications;
    
    private final Instant createdAt;
    private final Instant updatedAt;
    private final Instant expiresAt;
    
    // Private constructor - use factory methods
    private Authorization(
            String authorizationId,
            String merchantReference,
            AuthorizationStatus status,
            PaymentMethod paymentMethod,
            StrongCustomerAuthentication sca,
            AuthorizationFailure failure,
            String pspReference,
            List<PSPCommunication> communications,
            Instant createdAt,
            Instant updatedAt,
            Instant expiresAt) {
        
        this.authorizationId = Objects.requireNonNull(authorizationId, "authorizationId is required");
        this.merchantReference = Objects.requireNonNull(merchantReference, "merchantReference is required");
        this.status = Objects.requireNonNull(status, "status is required");
        this.paymentMethod = paymentMethod;
        this.sca = sca;
        this.failure = failure;
        this.pspReference = pspReference;
        this.communications = communications != null ? new ArrayList<>(communications) : new ArrayList<>();
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt is required");
        this.updatedAt = Objects.requireNonNull(updatedAt, "updatedAt is required");
        this.expiresAt = expiresAt;
    }
    
    // ============================================
    // FACTORY METHODS
    // ============================================
    
    /**
     * Create new authorization intent
     * 
     * Initial state: CREATED
     * Used when: Merchant initiates payment
     * 
     * @param authorizationId Unique authorization identifier
     * @param merchantReference Merchant's order/transaction reference
     * @param expiresAt When this authorization expires
     * @return New authorization in CREATED state
     */
    public static Authorization create(
            String authorizationId,
            String merchantReference,
            Instant expiresAt,
            PaymentMethod paymentMethod) {
        
        Instant now = Instant.now();
        
        return new Authorization(
            authorizationId,
            merchantReference,
            AuthorizationStatus.CREATED,
            paymentMethod,
            null, // no SCA yet
            null, // no failure
            null, // no PSP reference
            new ArrayList<>(), // empty communications
            now,
            now,
            expiresAt
        );
    }
    
    // ============================================
    // STATE TRANSITION METHODS (Pure Domain Logic)
    // ============================================
    
    /**
     * Mark authorization as pending
     * 
     * Transition: CREATED → PENDING
     * Called by: Application layer after sending request to PSP
     * Business rule: Can only transition from CREATED state
     */
    public Authorization markPending() {
        if (this.status != AuthorizationStatus.CREATED) {
            throw new IllegalStateException(
                String.format("Cannot mark as pending from status: %s (must be CREATED)", this.status)
            );
        }
        
        return new Authorization(
            this.authorizationId,
            this.merchantReference,
            AuthorizationStatus.PENDING,
            this.paymentMethod,
            this.sca,
            this.failure,
            this.pspReference,
            this.communications,
            this.createdAt,
            Instant.now(),
            this.expiresAt
        );
    }
    
    /**
     * Mark authorization as requiring customer action (SCA/3DS)
     * 
     * Transition: PENDING → REQUIRES_ACTION
     * Called by: Application layer when PSP requires customer authentication
     * Business rule: Can only transition from PENDING state
     * 
     * @param sca Strong customer authentication details (challenge URL, expiry, etc.)
     */
    public Authorization requireSca(StrongCustomerAuthentication sca) {
        if (this.status != AuthorizationStatus.PENDING) {
            throw new IllegalStateException(
                String.format("Cannot require SCA from status: %s (must be PENDING)", this.status)
            );
        }
        
        Objects.requireNonNull(sca, "SCA details are required");
        
        return new Authorization(
            this.authorizationId,
            this.merchantReference,
            AuthorizationStatus.REQUIRES_ACTION,
            this.paymentMethod,
            sca,
            null, // clear any previous failure
            this.pspReference,
            this.communications,
            this.createdAt,
            Instant.now(),
            this.expiresAt
        );
    }
    
    /**
     * Update SCA status
     * 
     * Stays in: REQUIRES_ACTION state
     * Called by: Application layer when SCA status changes (authenticating, succeeded, failed)
     * Business rule: Must have existing SCA
     * 
     * @param updatedSca Updated SCA with new status
     */
    public Authorization updateSca(StrongCustomerAuthentication updatedSca) {
        if (this.sca == null) {
            throw new IllegalStateException("Cannot update SCA when none exists");
        }
        
        Objects.requireNonNull(updatedSca, "Updated SCA is required");
        
        return new Authorization(
            this.authorizationId,
            this.merchantReference,
            this.status, // status unchanged (still REQUIRES_ACTION)
            this.paymentMethod,
            updatedSca,
            this.failure,
            this.pspReference,
            this.communications,
            this.createdAt,
            Instant.now(),
            this.expiresAt
        );
    }
    
    /**
     * Resume authorization after successful SCA
     * 
     * Transition: REQUIRES_ACTION → PENDING
     * Called by: Application layer after customer successfully authenticates
     * Business rule: Must be in REQUIRES_ACTION with successful SCA
     */
    public Authorization resumeAfterSca() {
        if (this.status != AuthorizationStatus.REQUIRES_ACTION) {
            throw new IllegalStateException(
                String.format("Cannot resume after SCA from status: %s (must be REQUIRES_ACTION)", this.status)
            );
        }
        
        if (this.sca == null || this.sca.getStatus() != ScaStatus.SUCCEEDED) {
            throw new IllegalStateException("Can only resume after successful SCA");
        }
        
        return new Authorization(
            this.authorizationId,
            this.merchantReference,
            AuthorizationStatus.PENDING,
            this.paymentMethod,
            this.sca,
            null, // clear failure
            this.pspReference,
            this.communications,
            this.createdAt,
            Instant.now(),
            this.expiresAt
        );
    }
    
    /**
     * Mark authorization as successfully authorized
     * 
     * Transition: PENDING → AUTHORIZED (terminal)
     * Called by: Application layer when PSP confirms successful authorization
     * Business rule: Must be in PENDING state, requires payment method and PSP reference
     * 
     * @param paymentMethod The payment method that was successfully authorized
     * @param pspReference PSP's transaction reference
     */
    public Authorization markAuthorized(PaymentMethod paymentMethod, String pspReference) {
        if (this.status == AuthorizationStatus.AUTHORIZED) {
            throw new IllegalStateException("Already authorized");
        }
        
        if (this.status != AuthorizationStatus.PENDING) {
            throw new IllegalStateException(
                String.format("Cannot authorize from status: %s (must be PENDING)", this.status)
            );
        }
        
        Objects.requireNonNull(paymentMethod, "Payment method is required for successful authorization");
        Objects.requireNonNull(pspReference, "PSP reference is required for successful authorization");
        
        return new Authorization(
            this.authorizationId,
            this.merchantReference,
            AuthorizationStatus.AUTHORIZED,
            paymentMethod, // Capture successful payment method
            this.sca,
            null, // Clear any failure
            pspReference,
            this.communications,
            this.createdAt,
            Instant.now(),
            this.expiresAt
        );
    }
    
    /**
     * Mark authorization as declined
     * 
     * Transition: PENDING → DECLINED (terminal)
     * Called by: Application layer when PSP/bank declines payment
     * Business rule: Must be in PENDING state, requires decline failure details
     * 
     * @param failure Failure details (must be BUSINESS_DECLINE category)
     */
    public Authorization markDeclined(AuthorizationFailure failure) {
        if (this.status != AuthorizationStatus.PENDING) {
            throw new IllegalStateException(
                String.format("Cannot decline from status: %s (must be PENDING)", this.status)
            );
        }
        
        Objects.requireNonNull(failure, "Failure details are required");
        
        if (failure.getCategory() != FailureCategory.BUSINESS_DECLINE) {
            throw new IllegalArgumentException("Decline requires BUSINESS_DECLINE failure category");
        }
        
        return new Authorization(
            this.authorizationId,
            this.merchantReference,
            AuthorizationStatus.DECLINED,
            this.paymentMethod,
            this.sca,
            failure,
            this.pspReference,
            this.communications,
            this.createdAt,
            Instant.now(),
            this.expiresAt
        );
    }
    
    /**
     * Mark authorization as failed
     * 
     * Transition: PENDING/REQUIRES_ACTION → FAILED (terminal)
     * Called by: Application layer when technical error occurs
     * Business rule: Requires failure details
     * 
     * @param failure Failure details (network error, PSP error, SCA failed, etc.)
     */
    public Authorization markFailed(AuthorizationFailure failure) {
        if (this.status.isTerminal()) {
            throw new IllegalStateException(
                String.format("Cannot mark as failed from terminal status: %s", this.status)
            );
        }
        
        Objects.requireNonNull(failure, "Failure details are required");
        
        return new Authorization(
            this.authorizationId,
            this.merchantReference,
            AuthorizationStatus.FAILED,
            this.paymentMethod,
            this.sca,
            failure,
            this.pspReference,
            this.communications,
            this.createdAt,
            Instant.now(),
            this.expiresAt
        );
    }
    
    /**
     * Mark authorization as expired
     * 
     * Transition: Any non-terminal → EXPIRED (terminal)
     * Called by: Application layer when authorization time window expires
     * Business rule: Cannot expire from terminal states
     */
    public Authorization markExpired() {
        if (this.status.isTerminal()) {
            throw new IllegalStateException(
                String.format("Cannot expire from terminal status: %s", this.status)
            );
        }
        
        AuthorizationFailure expiredFailure = AuthorizationFailure.expired();
        
        return new Authorization(
            this.authorizationId,
            this.merchantReference,
            AuthorizationStatus.EXPIRED,
            this.paymentMethod,
            this.sca,
            expiredFailure,
            this.pspReference,
            this.communications,
            this.createdAt,
            Instant.now(),
            this.expiresAt
        );
    }
    
    /**
     * Cancel authorization
     * 
     * Transition: Any non-terminal → CANCELED (terminal)
     * Called by: Application layer when merchant/customer cancels
     * Business rule: Cannot cancel from terminal states
     * 
     * @param reason Cancellation reason
     */
    public Authorization cancel(String reason) {
        if (this.status.isTerminal()) {
            throw new IllegalStateException(
                String.format("Cannot cancel from terminal status: %s", this.status)
            );
        }
        
        Objects.requireNonNull(reason, "Cancellation reason is required");
        
        AuthorizationFailure canceledFailure = AuthorizationFailure.canceled(reason);
        
        return new Authorization(
            this.authorizationId,
            this.merchantReference,
            AuthorizationStatus.CANCELED,
            this.paymentMethod,
            this.sca,
            canceledFailure,
            this.pspReference,
            this.communications,
            this.createdAt,
            Instant.now(),
            this.expiresAt
        );
    }
    
    // ============================================
    // AUDIT TRAIL (Communication Recording)
    // ============================================
    
    /**
     * Record PSP communication for audit trail
     * 
     * Domain only records for audit - does NOT change status based on communication!
     * Application layer interprets communication and calls appropriate state transition method.
     * 
     * @param communication PSP communication to record
     */
    public Authorization recordCommunication(PSPCommunication communication) {
        Objects.requireNonNull(communication, "Communication is required");
        
        List<PSPCommunication> updated = new ArrayList<>(this.communications);
        updated.add(communication);
        
        return new Authorization(
            this.authorizationId,
            this.merchantReference,
            this.status, // Status unchanged - application layer changes status!
            this.paymentMethod,
            this.sca,
            this.failure,
            this.pspReference,
            updated,
            this.createdAt,
            Instant.now(),
            this.expiresAt
        );
    }
    
    // ============================================
    // QUERY METHODS (Read-only)
    // ============================================
    
    public boolean isCreated() {
        return status == AuthorizationStatus.CREATED;
    }
    
    public boolean isPending() {
        return status == AuthorizationStatus.PENDING;
    }
    
    public boolean requiresCustomerAction() {
        return status == AuthorizationStatus.REQUIRES_ACTION;
    }
    
    public boolean isAuthorized() {
        return status == AuthorizationStatus.AUTHORIZED;
    }
    
    public boolean isDeclined() {
        return status == AuthorizationStatus.DECLINED;
    }
    
    public boolean isFailed() {
        return status == AuthorizationStatus.FAILED;
    }
    
    public boolean isExpired() {
        return status == AuthorizationStatus.EXPIRED;
    }
    
    public boolean isCanceled() {
        return status == AuthorizationStatus.CANCELED;
    }
    
    public boolean isTerminal() {
        return status.isTerminal();
    }
    
    public boolean hasScaChallenge() {
        return sca != null && sca.isRequired();
    }
    
    public boolean isScaInProgress() {
        return sca != null && sca.isInProgress();
    }
    
    public boolean hasExpired() {
        return expiresAt != null && Instant.now().isAfter(expiresAt);
    }
    
    public boolean hasSuccessfulPaymentMethod() {
        return paymentMethod != null && isAuthorized();
    }
    
    // ============================================
    // GETTERS
    // ============================================
    
    public String getAuthorizationId() {
        return authorizationId;
    }
    
    public String getMerchantReference() {
        return merchantReference;
    }
    
    public AuthorizationStatus getStatus() {
        return status;
    }
    
    /**
     * Get the payment method that was successfully authorized
     * Only present when status = AUTHORIZED
     */
    public Optional<PaymentMethod> getPaymentMethod() {
        return Optional.ofNullable(paymentMethod);
    }
    
    public Optional<StrongCustomerAuthentication> getSca() {
        return Optional.ofNullable(sca);
    }
    
    public Optional<AuthorizationFailure> getFailure() {
        return Optional.ofNullable(failure);
    }
    
    public Optional<String> getPspReference() {
        return Optional.ofNullable(pspReference);
    }
    
    /**
     * Get all PSP communications in chronological order
     * Immutable list for safety
     */
    public List<PSPCommunication> getCommunications() {
        return Collections.unmodifiableList(communications);
    }
    
    /**
     * Get the most recent PSP communication
     */
    public Optional<PSPCommunication> getLastCommunication() {
        if (communications.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(communications.get(communications.size() - 1));
    }
    
    public Instant getCreatedAt() {
        return createdAt;
    }
    
    public Instant getUpdatedAt() {
        return updatedAt;
    }
    
    public Optional<Instant> getExpiresAt() {
        return Optional.ofNullable(expiresAt);
    }

    public Money getAuthorizedMoney() {
        return authorizedMoney;
    }

    // ============================================
    // EQUALS & HASHCODE (Entity Identity)
    // ============================================
    
    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        Authorization that = (Authorization) o;
        return Objects.equals(authorizationId, that.authorizationId);
    }
    
    @Override
    public int hashCode() {
        return Objects.hash(authorizationId);
    }
    
    @Override
    public String toString() {
        return "Authorization{" +
               "id='" + authorizationId + '\'' +
               ", merchantRef='" + merchantReference + '\'' +
               ", status=" + status +
               ", hasPaymentMethod=" + (paymentMethod != null) +
               ", hasSca=" + (sca != null) +
               ", hasFailure=" + (failure != null) +
               ", pspRef='" + pspReference + '\'' +
               ", commCount=" + communications.size() +
               '}';
    }
}
