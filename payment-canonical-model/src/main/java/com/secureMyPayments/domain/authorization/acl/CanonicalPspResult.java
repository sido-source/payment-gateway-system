package com.secureMyPayments.domain.authorization.acl;

/**
 * CanonicalPspResult - PSP-Independent Result Classification
 * 
 * This enum is part of the Anti-Corruption Layer (ACL) between PSP-specific responses
 * and our domain model.
 * 
 * PSP-specific adapters (Adyen, Stripe, Braintree) map their result codes to these
 * canonical values. The domain remains independent of PSP implementations.
 * 
 * Examples:
 * - Adyen "Authorised" → AUTHORIZED
 * - Stripe "succeeded" → AUTHORIZED
 * - Adyen "Refused" → DECLINED
 * - Stripe "payment_method_declined" → DECLINED
 * - Adyen "ChallengeShopper" → SCA_REQUIRED
 * - Stripe "requires_action" → SCA_REQUIRED
 * 
 * This is NOT a domain enum - it's an adapter layer concept!
 * Domain uses AuthorizationStatus. This helps adapters know WHICH domain method to call.
 */
public enum CanonicalPspResult {
    
    /**
     * PSP successfully authorized the payment
     * Funds are reserved
     * 
     * Adapter should: Call authorization.markAuthorized(paymentMethod, pspRef)
     * 
     * Examples:
     * - Adyen: "Authorised"
     * - Stripe: "succeeded"
     * - Braintree: "authorized"
     */
    AUTHORIZED,
    
    /**
     * PSP/Bank declined the payment
     * Business decline (insufficient funds, fraud, card restrictions)
     * 
     * Adapter should: Call authorization.markDeclined(failure)
     * 
     * Examples:
     * - Adyen: "Refused"
     * - Stripe: "payment_method_declined", "card_declined"
     * - Braintree: "gateway_rejected", "processor_declined"
     */
    DECLINED,
    
    /**
     * PSP requires customer authentication (3DS, biometric, etc.)
     * 
     * Adapter should: 
     * 1. Extract SCA details from PSP response
     * 2. Call authorization.requireSca(scaChallenge)
     * 
     * Examples:
     * - Adyen: "ChallengeShopper", "RedirectShopper", "IdentifyShopper"
     * - Stripe: "requires_action"
     * - Braintree: (3DS initiated)
     */
    SCA_REQUIRED,
    
    /**
     * Temporary/transient error (retryable)
     * Network errors, timeouts, PSP temporary unavailability
     * 
     * Adapter should: Call authorization.markFailed(failure) with retryable=true
     * 
     * Examples:
     * - Network timeout
     * - PSP 503 Service Unavailable
     * - Connection errors
     */
    TEMPORARY_ERROR,
    
    /**
     * Permanent error (not retryable)
     * Invalid request data, configuration errors, API errors
     * 
     * Adapter should: Call authorization.markFailed(failure) with retryable=false
     * 
     * Examples:
     * - Adyen: "Error" (with invalid data)
     * - Stripe: "api_error", "invalid_request_error"
     * - HTTP 400 Bad Request
     */
    PERMANENT_ERROR,
    
    /**
     * Unknown/ambiguous result
     * Unable to determine outcome
     * 
     * Adapter should: 
     * - Log for investigation
     * - Call authorization.markFailed(failure)
     * - Trigger reconciliation process
     */
    UNKNOWN
}
