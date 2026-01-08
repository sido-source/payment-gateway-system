package com.secureMyPayments.domain.authorization;

/**
 * FailureCategory - Classification of Authorization Failures
 * 
 * Categorizes failures to help developers understand:
 * - What went wrong
 * - Whether it's retryable
 * - How to handle it
 * 
 * Used in conjunction with AuthorizationFailure for detailed error information.
 */
public enum FailureCategory {
    
    /**
     * Business decline by bank or PSP
     * 
     * Examples:
     * - Insufficient funds
     * - Card expired
     * - Card blocked/restricted
     * - Fraud detection
     * - Transaction limit exceeded
     * 
     * Retryable: NO - requires different payment method
     * User action: Try different payment method
     */
    BUSINESS_DECLINE,
    
    /**
     * Network error or connectivity issue
     * 
     * Examples:
     * - Connection timeout
     * - DNS resolution failure
     * - Network unreachable
     * 
     * Retryable: YES - transient issue
     * User action: Try again
     */
    NETWORK_ERROR,
    
    /**
     * PSP system error
     * 
     * Examples:
     * - PSP service unavailable
     * - PSP internal server error
     * - PSP maintenance
     * 
     * Retryable: YES - PSP temporary outage
     * User action: Try again later
     */
    PSP_ERROR,
    
    /**
     * Request timeout
     * 
     * Examples:
     * - PSP did not respond within timeout
     * - Long-running request exceeded limit
     * 
     * Retryable: YES - might succeed on retry
     * User action: Try again
     */
    TIMEOUT,
    
    /**
     * SCA/3DS authentication failed
     * 
     * Examples:
     * - Customer entered wrong 3DS password
     * - Customer canceled 3DS challenge
     * - Biometric authentication failed
     * - SCA challenge expired
     * 
     * Retryable: DEPENDS - customer might retry authentication
     * User action: Try authentication again
     */
    SCA_FAILED,
    
    /**
     * Invalid data sent to PSP
     * 
     * Examples:
     * - Invalid card number format
     * - Missing required fields
     * - Invalid currency code
     * - Amount out of allowed range
     * 
     * Retryable: NO - requires data correction
     * User action: Fix payment information
     */
    INVALID_DATA,
    
    /**
     * Authorization expired
     * 
     * Examples:
     * - Authorization window exceeded
     * - SCA challenge expired before completion
     * 
     * Retryable: NO - requires new authorization
     * User action: Start new payment
     */
    EXPIRED,
    
    /**
     * Canceled by merchant or customer
     * 
     * Retryable: NO
     * User action: None (intentional cancellation)
     */
    CANCELED,
    
    /**
     * Unknown/unclassified error
     * 
     * Fallback category for unexpected errors
     * 
     * Retryable: UNKNOWN
     * User action: Contact support
     */
    UNKNOWN
}
