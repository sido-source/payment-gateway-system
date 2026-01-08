package com.secureMyPayments.domain.authorization;

/**
 * AuthorizationStatus - Business States of Authorization
 * 
 * Simplified, business-focused states aligned with industry standards:
 * - Stripe: requires_payment_method, requires_action, processing, succeeded, canceled
 * - Adyen: Authorised, Refused, Error, Cancelled, RedirectShopper
 * 
 * Key principle: These are BUSINESS states, not technical states
 * Technical details (network errors, PSP codes) are captured in AuthorizationFailure
 */
public enum AuthorizationStatus {
    
    /**
     * Authorization created but not yet sent to PSP
     * 
     * - Payment intent initialized
     * - Payment details validated
     * - NOT yet sent to PSP
     * 
     * Industry equivalent:
     * - Stripe: "requires_confirmation"
     * - Adyen: (not yet submitted)
     * 
     * Next step: Send to PSP → PENDING
     */
    CREATED,
    
    /**
     * Authorization request sent to PSP, awaiting response
     * 
     * - Request sent to PSP
     * - Waiting for PSP response
     * - After successful SCA, waiting for final authorization
     * 
     * Industry equivalent:
     * - Stripe: "processing"
     * - Adyen: (waiting for result)
     */
    PENDING,
    
    /**
     * Customer action required
     * 
     * - 3DS authentication required
     * - Biometric verification needed
     * - Bank app confirmation required
     * 
     * Industry equivalent:
     * - Stripe: "requires_action"
     * - Adyen: "RedirectShopper", "ChallengeShopper"
     * 
     * Next steps:
     * - Get SCA details: authorization.getSca()
     * - Redirect customer to: sca.getChallengeUrl()
     */
    REQUIRES_ACTION,
    
    /**
     * Successfully authorized - funds reserved
     * 
     * Terminal state - funds are on hold
     * Next step: Capture to actually charge the customer
     * 
     * Industry equivalent:
     * - Stripe: "succeeded"
     * - Adyen: "Authorised"
     */
    AUTHORIZED,
    
    /**
     * Declined by bank or PSP
     * 
     * Business decline reasons:
     * - Insufficient funds
     * - Card expired
     * - Card restrictions (fraud, blocked)
     * - Transaction limit exceeded
     * 
     * Terminal state - cannot retry
     * 
     * Industry equivalent:
     * - Stripe: "requires_payment_method" (after decline)
     * - Adyen: "Refused"
     * 
     * Details: authorization.getFailure().getReason()
     */
    DECLINED,
    
    /**
     * Technical failure
     * 
     * Technical errors:
     * - Network timeout
     * - PSP system error
     * - Invalid data format
     * - SCA authentication failed
     * - Retry attempts exhausted
     * 
     * May be retryable depending on failure category
     * 
     * Industry equivalent:
     * - Stripe: "requires_payment_method" (after error)
     * - Adyen: "Error"
     * 
     * Details: authorization.getFailure()
     */
    FAILED,
    
    /**
     * Authorization window expired
     * 
     * - Authorization not completed within time limit
     * - SCA challenge expired before customer completed
     * 
     * Terminal state
     */
    EXPIRED,
    
    /**
     * Canceled by merchant or customer
     * 
     * Terminal state
     * 
     * Industry equivalent:
     * - Stripe: "canceled"
     * - Adyen: "Cancelled"
     */
    CANCELED;
    
    /**
     * Check if status is terminal (no further state changes possible)
     */
    public boolean isTerminal() {
        return this == AUTHORIZED ||
               this == DECLINED ||
               this == FAILED ||
               this == EXPIRED ||
               this == CANCELED;
    }
    
    /**
     * Check if status represents a successful authorization
     */
    public boolean isSuccessful() {
        return this == AUTHORIZED;
    }
    
    /**
     * Check if status represents an active (non-terminal) authorization
     */
    public boolean isActive() {
        return this == CREATED || this == PENDING || this == REQUIRES_ACTION;
    }
}
