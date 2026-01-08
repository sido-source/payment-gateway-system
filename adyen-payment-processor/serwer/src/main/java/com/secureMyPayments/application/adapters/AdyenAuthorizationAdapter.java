package com.secureMyPayments.application.adapters;

import com.adyen.model.checkout.*;
import com.adyen.service.checkout.PaymentsApi;
import com.adyen.service.exception.ApiException;
import com.secureMyPayments.application.ports.*;
import com.secureMyPayments.domain.authorization.ScaMethod;
import com.secureMyPayments.domain.authorization.acl.CanonicalPspResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

/**
 * Adyen Authorization Adapter
 * 
 * RESPONSIBILITIES:
 * 1. Translate canonical AuthorizationRequest to Adyen PaymentRequest
 * 2. Call Adyen Payments API
 * 3. Translate Adyen PaymentResponse to canonical PspAuthorizationResult
 * 4. Handle Adyen-specific error codes and SCA formats
 * 
 * This adapter contains ALL Adyen-specific knowledge
 * Domain and application layers remain PSP-agnostic
 */
public class AdyenAuthorizationAdapter implements AuthorizationPort {
    
    private static final Logger log = LoggerFactory.getLogger(AdyenAuthorizationAdapter.class);
    
    private final PaymentsApi paymentsApi;
    private final String merchantAccount;
    
    public AdyenAuthorizationAdapter(PaymentsApi paymentsApi, String merchantAccount) {
        this.paymentsApi = Objects.requireNonNull(paymentsApi);
        this.merchantAccount = Objects.requireNonNull(merchantAccount);
    }
    
    @Override
    public PspAuthorizationResult requestAuthorization(AuthorizationRequest request) {
        try {
            // 1. Build Adyen request
            PaymentRequest adyenRequest = buildAdyenRequest(request);
            
            log.info("Sending authorization request to Adyen for: {}", request.getAuthorizationId());
            
            // 2. Call Adyen API
            long startTime = System.currentTimeMillis();
            PaymentResponse adyenResponse = paymentsApi.payments(adyenRequest);
            long duration = System.currentTimeMillis() - startTime;
            
            log.info("Received Adyen response in {}ms: resultCode={}, pspRef={}", 
                duration, adyenResponse.getResultCode(), adyenResponse.getPspReference());
            
            // 3. Translate response to canonical format
            return translateAdyenResponse(adyenResponse);
            
        } catch (ApiException e) {
            log.error("Adyen API error: HTTP {}, error={}", e.getStatusCode(), e.getError(), e);
            return handleAdyenApiException(e);
        } catch (IOException e) {
            log.error("Network error calling Adyen", e);
            return PspAuthorizationResult.networkError(
                new PspAuthorizationResult.ErrorDetails(
                    "NETWORK_ERROR",
                    e.getMessage(),
                    "INFRASTRUCTURE"
                ),
                null
            );
        }
    }
    
    @Override
    public PspAuthorizationResult completeAuthorizationAfterSca(
            String authorizationId, 
            ScaCompletionDetails scaResult) {
        // For Adyen, SCA completion is handled via webhooks
        // This method would be used for Stripe or other PSPs that require explicit completion
        // For now, return processing result
        log.info("SCA completion for authorization: {}, success: {}", 
            authorizationId, scaResult.success());
        
        if (scaResult.success()) {
            // In real implementation, you might query Adyen for final status
            return PspAuthorizationResult.success(
                authorizationId, // placeholder
                "3DS_COMPLETED",
                "SCA completed successfully"
            );
        } else {
            return PspAuthorizationResult.declined(
                "3DS_FAILED",
                new PspAuthorizationResult.ErrorDetails(
                    "3DS_AUTHENTICATION_FAILED",
                    scaResult.failureReason(),
                    "BUSINESS_DECLINE"
                ),
                "SCA failed"
            );
        }
    }
    
    // ============================================
    // ADYEN REQUEST BUILDING (Canonical → Adyen)
    // ============================================
    
    private PaymentRequest buildAdyenRequest(AuthorizationRequest request) {
        PaymentRequest adyenRequest = new PaymentRequest();
        
        // Merchant account
        adyenRequest.setMerchantAccount(merchantAccount);
        
        // Reference
        adyenRequest.setReference(request.getMerchantReference());
        
        // Amount
        Amount amount = new Amount();
        amount.setCurrency(request.getAmount().getCurrency().getCurrencyCode());
        amount.setValue(request.getAmount().getAmountInMinorUnits());
        adyenRequest.setAmount(amount);
        
        // Payment method
        adyenRequest.setPaymentMethod(buildAdyenPaymentMethod(request.getPaymentMethod()));
        
        // Channel
        adyenRequest.setChannel(PaymentRequest.ChannelEnum.WEB);
        
        // Return URL for 3DS redirect
        adyenRequest.setReturnUrl(request.getReturnUrl());
        
        // Origin (for security)
        adyenRequest.setOrigin(extractOriginFromReturnUrl(request.getReturnUrl()));
        
        // Shopper details
        adyenRequest.setShopperEmail(request.getShopperEmail());
        adyenRequest.setShopperIP(request.getShopperIp());
        
        // Billing address
        if (request.getBillingAddress() != null) {
            adyenRequest.setBillingAddress(buildAdyenAddress(request.getBillingAddress()));
        }
        
        // Browser info (required for 3DS2)
        if (request.getBrowserInfo() != null) {
            adyenRequest.setBrowserInfo(buildAdyenBrowserInfo(request.getBrowserInfo()));
        }
        
        // Country code
        if (request.getBillingAddress() != null) {
            adyenRequest.setCountryCode(request.getBillingAddress().country());
        }
        
        // Authentication data - always attempt 3DS when possible
        AuthenticationData authData = new AuthenticationData();
        authData.setAttemptAuthentication(AuthenticationData.AttemptAuthenticationEnum.ALWAYS);
        adyenRequest.setAuthenticationData(authData);
        
        return adyenRequest;
    }
    
    private CheckoutPaymentMethod buildAdyenPaymentMethod(
            com.secureMyPayments.domain.paymentProfile.PaymentMethod paymentMethod) {
        // Build payment method based on type
        // For cards, you'd typically get encrypted card data from frontend
        CheckoutPaymentMethod adyenPm = new CheckoutPaymentMethod();
        adyenPm.setType(paymentMethod.subType()); // e.g., "scheme" for cards, "blik" for BLIK
        
        // Additional payment method details would come from request metadata
        // e.g., encrypted card data, BLIK code, etc.
        
        return adyenPm;
    }
    
    private Address buildAdyenAddress(AuthorizationRequest.BillingAddress address) {
        Address adyenAddress = new Address();
        adyenAddress.setStreet(address.street());
        adyenAddress.setHouseNumberOrName(address.houseNumber());
        adyenAddress.setCity(address.city());
        adyenAddress.setPostalCode(address.postalCode());
        adyenAddress.setCountry(address.country());
        return adyenAddress;
    }
    
    private BrowserInfo buildAdyenBrowserInfo(AuthorizationRequest.BrowserInfo browserInfo) {
        BrowserInfo adyenBrowserInfo = new BrowserInfo();
        adyenBrowserInfo.setUserAgent(browserInfo.userAgent());
        adyenBrowserInfo.setAcceptHeader(browserInfo.acceptHeader());
        adyenBrowserInfo.setColorDepth(browserInfo.colorDepth());
        adyenBrowserInfo.setScreenHeight(browserInfo.screenHeight());
        adyenBrowserInfo.setScreenWidth(browserInfo.screenWidth());
        adyenBrowserInfo.setTimeZoneOffset(browserInfo.timeZoneOffset());
        adyenBrowserInfo.setLanguage(browserInfo.language());
        adyenBrowserInfo.setJavaEnabled(browserInfo.javaEnabled());
        return adyenBrowserInfo;
    }
    
    private String extractOriginFromReturnUrl(String returnUrl) {
        try {
            java.net.URL url = new java.net.URL(returnUrl);
            return url.getProtocol() + "://" + url.getHost() + 
                   (url.getPort() != -1 ? ":" + url.getPort() : "");
        } catch (Exception e) {
            log.warn("Could not extract origin from returnUrl: {}", returnUrl);
            return returnUrl;
        }
    }
    
    // ============================================
    // ADYEN RESPONSE TRANSLATION (Adyen → Canonical)
    // ============================================
    
    private PspAuthorizationResult translateAdyenResponse(PaymentResponse adyenResponse) {
        String resultCode = adyenResponse.getResultCode() != null ? 
            adyenResponse.getResultCode().getValue() : "Unknown";
        
        log.debug("Translating Adyen resultCode: {}", resultCode);
        
        return switch (resultCode) {
            case "Authorised" -> handleAuthorised(adyenResponse);
            case "Refused", "Cancelled" -> handleDeclined(adyenResponse);
            case "ChallengeShopper", "RedirectShopper", "IdentifyShopper" -> handleScaRequired(adyenResponse);
            case "Pending", "Received" -> handlePending(adyenResponse);
            case "Error" -> handleError(adyenResponse);
            default -> {
                log.warn("Unknown Adyen resultCode: {}", resultCode);
                yield handleError(adyenResponse);
            }
        };
    }
    
    private PspAuthorizationResult handleAuthorised(PaymentResponse response) {
        return PspAuthorizationResult.success(
            response.getPspReference(),
            response.getResultCode().getValue(),
            response.toString()
        );
    }
    
    private PspAuthorizationResult handleDeclined(PaymentResponse response) {
        String refusalReason = response.getRefusalReason() != null ? 
            response.getRefusalReason() : "Unknown";
        String refusalReasonCode = response.getRefusalReasonCode() != null ?
            response.getRefusalReasonCode() : "UNKNOWN";
        
        return PspAuthorizationResult.declined(
            response.getResultCode().getValue(),
            new PspAuthorizationResult.ErrorDetails(
                refusalReasonCode,
                refusalReason,
                "BUSINESS_DECLINE"
            ),
            response.toString()
        );
    }
    
    private PspAuthorizationResult handleScaRequired(PaymentResponse response) {
        // Extract 3DS details from Adyen action
        ResponseAdditionalDataCommon additionalData = response.getAdditionalData();
        PaymentResponseAction action = response.getAction();
        
        if (action == null) {
            log.error("SCA required but no action provided by Adyen");
            return handleError(response);
        }
        
        // Extract challenge details
        String challengeUrl = extractChallengeUrl(action);
        String challengeId = response.getPspReference(); // Use PSP reference as challenge ID
        Instant expiresAt = Instant.now().plus(15, ChronoUnit.MINUTES); // 15 min expiry
        String scaMethod = determineScaMethod(action);
        
        PspAuthorizationResult.ScaDetails scaDetails = new PspAuthorizationResult.ScaDetails(
            challengeUrl,
            challengeId,
            scaMethod,
            expiresAt
        );
        
        return PspAuthorizationResult.requiresSca(
            scaDetails,
            response.getResultCode().getValue(),
            response.toString()
        );
    }
    
    private PspAuthorizationResult handlePending(PaymentResponse response) {
        // Pending should be handled as processing
        log.info("Authorization pending with Adyen");
        return PspAuthorizationResult.processingError(
            new PspAuthorizationResult.ErrorDetails(
                "PENDING",
                "Authorization is pending",
                "PROCESSING"
            ),
            response.getResultCode().getValue(),
            response.toString()
        );
    }
    
    private PspAuthorizationResult handleError(PaymentResponse response) {
        String message = response.getRefusalReason() != null ? 
            response.getRefusalReason() : "Unknown error";
        
        return PspAuthorizationResult.processingError(
            new PspAuthorizationResult.ErrorDetails(
                "ADYEN_ERROR",
                message,
                "PROCESSING_ERROR"
            ),
            response.getResultCode() != null ? response.getResultCode().getValue() : "ERROR",
            response.toString()
        );
    }
    
    private PspAuthorizationResult handleAdyenApiException(ApiException e) {
        if (e.getStatusCode() >= 500) {
            // Server error - retryable
            return PspAuthorizationResult.networkError(
                new PspAuthorizationResult.ErrorDetails(
                    "ADYEN_SERVER_ERROR",
                    e.getError(),
                    "INFRASTRUCTURE"
                ),
                e.getResponseBody()
            );
        } else {
            // Client error - not retryable
            return PspAuthorizationResult.processingError(
                new PspAuthorizationResult.ErrorDetails(
                    "ADYEN_CLIENT_ERROR",
                    e.getError(),
                    "INVALID_REQUEST"
                ),
                String.valueOf(e.getStatusCode()),
                e.getResponseBody()
            );
        }
    }
    
    // ============================================
    // ADYEN-SPECIFIC HELPERS
    // ============================================
    
    private String extractChallengeUrl(PaymentResponseAction action) {
        // Adyen action structure varies by type
        if (action.getUrl() != null) {
            return action.getUrl();
        }
        
        // For 3DS2 challenges, might be in different field
        // This is simplified - real implementation needs to handle all action types
        log.warn("Could not extract challenge URL from action: {}", action.getType());
        return "https://adyen.challenge.url"; // Fallback
    }
    
    private String determineScaMethod(PaymentResponseAction action) {
        if (action.getType() == null) {
            return ScaMethod.THREE_DS_V2.name();
        }
        
        return switch (action.getType()) {
            case "threeDS2" -> ScaMethod.THREE_DS_V2.name();
            case "redirect" -> ScaMethod.THREE_DS_V1.name();
            case "fingerprint" -> ScaMethod.THREE_DS_V2.name();
            default -> ScaMethod.THREE_DS_V2.name();
        };
    }
}
