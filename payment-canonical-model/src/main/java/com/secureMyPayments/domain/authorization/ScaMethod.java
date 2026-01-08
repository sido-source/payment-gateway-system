package com.secureMyPayments.domain.authorization;

/**
 * ScaMethod - Authentication Method/Protocol
 * 
 * Identifies which authentication protocol is being used.
 */
public enum ScaMethod {
    
    /**
     * 3D Secure version 1.0
     * 
     * Older protocol with full browser redirect
     * More friction for customer
     */
    THREE_DS_V1("3DS1", "3D Secure 1.0"),
    
    /**
     * 3D Secure version 2.0
     * 
     * Modern protocol with:
     * - Frictionless flow when possible
     * - In-app authentication
     * - Better mobile support
     */
    THREE_DS_V2("3DS2", "3D Secure 2.0"),
    
    /**
     * Biometric authentication
     * 
     * Fingerprint, Face ID, etc.
     */
    BIOMETRIC("BIOMETRIC", "Biometric"),
    
    /**
     * SMS one-time password
     */
    SMS_OTP("SMS_OTP", "SMS OTP"),
    
    /**
     * Mobile banking app push notification
     */
    MOBILE_PUSH("MOBILE_PUSH", "Mobile Push");
    
    private final String code;
    private final String displayName;
    
    ScaMethod(String code, String displayName) {
        this.code = code;
        this.displayName = displayName;
    }
    
    public String getCode() {
        return code;
    }
    
    public String getDisplayName() {
        return displayName;
    }
    
    @Override
    public String toString() {
        return displayName;
    }
}
