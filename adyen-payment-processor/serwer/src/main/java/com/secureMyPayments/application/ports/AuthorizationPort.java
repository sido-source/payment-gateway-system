package com.secureMyPayments.application.ports;

import com.secureMyPayments.domain.authorization.Authorization;

/**
 * Port for communicating with PSP for authorization requests
 * 
 * Hexagonal Architecture: Primary Port
 * - Application layer defines WHAT it needs
 * - Infrastructure implements HOW to do it
 * 
 * Implementations:
 * - AdyenAuthorizationAdapter (calls Adyen API)
 * - StripeAuthorizationAdapter (calls Stripe API)
 * - MockAuthorizationAdapter (for testing)
 */
public interface AuthorizationPort {
    
    /**
     * Request authorization from PSP
     * 
     * Flow:
     * 1. Adapter builds PSP-specific request
     * 2. Adapter calls PSP API
     * 3. Adapter receives PSP response
     * 4. Adapter returns PspAuthorizationResult
     * 
     * Application layer then interprets result and updates domain
     * 
     * @param request Authorization request with amount, payment method, etc.
     * @return PSP's response wrapped in canonical format
     */
    PspAuthorizationResult requestAuthorization(AuthorizationRequest request);
    
    /**
     * Complete authorization after SCA
     * 
     * Called after customer completes 3DS challenge
     * Some PSPs require explicit completion call (Stripe)
     * Others complete automatically (Adyen webhooks)
     * 
     * @param authorizationId Our authorization ID
     * @param scaResult SCA completion details
     * @return Updated authorization result
     */
    PspAuthorizationResult completeAuthorizationAfterSca(
        String authorizationId,
        ScaCompletionDetails scaResult
    );
}
