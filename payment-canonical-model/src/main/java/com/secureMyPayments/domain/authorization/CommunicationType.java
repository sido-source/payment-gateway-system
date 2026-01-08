package com.secureMyPayments.domain.authorization;

/**
 * CommunicationType - Type of PSP Communication
 * 
 * Identifies what kind of interaction occurred with the PSP.
 * Used for debugging and audit trail.
 */
public enum CommunicationType {
    
    /**
     * Initial authorization request
     * 
     * First call to PSP to authorize payment
     */
    AUTHORIZATION_REQUEST,
    
    /**
     * Authorization retry after transient failure
     * 
     * Retry due to timeout or network error
     */
    AUTHORIZATION_RETRY,
    
    /**
     * Polling SCA status
     * 
     * Checking if customer completed 3DS authentication
     */
    SCA_STATUS_CHECK,
    
    /**
     * Completing authorization after successful SCA
     * 
     * Final authorization call after customer authenticated
     */
    POST_SCA_AUTHORIZATION,
    
    /**
     * Reconciliation check
     * 
     * Verifying unknown authorization state
     */
    RECONCILIATION_CHECK,
    
    /**
     * Cancellation request
     * 
     * Canceling pending authorization
     */
    CANCELLATION_REQUEST
}
