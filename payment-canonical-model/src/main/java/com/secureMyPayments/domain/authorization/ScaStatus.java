package com.secureMyPayments.domain.authorization;

/**
 * ScaStatus - Strong Customer Authentication States
 * 
 * Represents the current state of the SCA/3DS authentication flow.
 */
public enum ScaStatus {
    
    /**
     * SCA not required for this transaction
     * 
     * Transaction is below SCA threshold or exemption applies
     */
    NOT_REQUIRED,
    
    /**
     * SCA challenge issued - customer must authenticate
     * 
     * Customer should be redirected to authentication page
     * Use: sca.getChallengeUrl()
     */
    REQUIRED,
    
    /**
     * Customer is currently authenticating
     * 
     * Customer is on bank's authentication page
     * Waiting for authentication result
     */
    IN_PROGRESS,
    
    /**
     * Authentication succeeded
     * 
     * Customer successfully authenticated
     * Authorization can continue
     */
    SUCCEEDED,
    
    /**
     * Authentication failed
     * 
     * Examples:
     * - Wrong password/OTP
     * - Customer canceled
     * - Too many attempts
     */
    FAILED,
    
    /**
     * Challenge expired
     * 
     * Customer did not complete authentication within time limit
     */
    EXPIRED
}
