package com.secureMyPayments.domain.authorization;

import java.util.Objects;
import java.util.Optional;

/**
 * AuthorizationFailure - Detailed Error Information
 * 
 * Provides technical error details for developers while keeping
 * business status simple in AuthorizationStatus.
 * 
 * Key principle: Separates "what happened" (status) from "why it failed" (failure)
 * 
 * Example usage:
 * <pre>
 * if (authorization.isFailed()) {
 *     AuthorizationFailure failure = authorization.getFailure().get();
 *     
 *     // Business: Show user-friendly message
 *     String userMessage = failure.getUserMessage();
 *     
 *     // Developer: Log technical details
 *     logger.error("Auth failed: {} - {} (PSP: {})",
 *         failure.getCategory(),
 *         failure.getReason(),
 *         failure.getPspErrorCode().orElse("N/A")
 *     );
 *     
 *     // Retry logic
 *     if (failure.isRetryable()) {
 *         retryAuthorization();
 *     }
 * }
 * </pre>
 */
public class AuthorizationFailure {
    
    private final FailureCategory category;
    private final String reason;
    private final String userMessage;
    private final String pspErrorCode;
    private final boolean retryable;
    
    private AuthorizationFailure(
            FailureCategory category,
            String reason,
            String userMessage,
            String pspErrorCode,
            boolean retryable) {
        this.category = Objects.requireNonNull(category, "Failure category cannot be null");
        this.reason = Objects.requireNonNull(reason, "Failure reason cannot be null");
        this.userMessage = userMessage != null ? userMessage : generateUserMessage(category);
        this.pspErrorCode = pspErrorCode;
        this.retryable = retryable;
    }
    
    // Factory methods for common failure types
    
    /**
     * Business decline (insufficient funds, fraud, etc.)
     * NOT retryable - requires different payment method
     */
    public static AuthorizationFailure businessDecline(String reason, String pspErrorCode) {
        return new AuthorizationFailure(
            FailureCategory.BUSINESS_DECLINE,
            reason,
            "Payment was declined. Please use a different payment method.",
            pspErrorCode,
            false // not retryable
        );
    }
    
    /**
     * Network error or timeout
     * RETRYABLE - transient technical issue
     */
    public static AuthorizationFailure networkError(String reason, String pspErrorCode) {
        return new AuthorizationFailure(
            FailureCategory.NETWORK_ERROR,
            reason,
            "Unable to process payment due to a network error. Please try again.",
            pspErrorCode,
            true // retryable
        );
    }
    
    /**
     * PSP system error
     * RETRYABLE - PSP temporary outage
     */
    public static AuthorizationFailure pspError(String reason, String pspErrorCode) {
        return new AuthorizationFailure(
            FailureCategory.PSP_ERROR,
            reason,
            "Payment processor is temporarily unavailable. Please try again.",
            pspErrorCode,
            true // retryable
        );
    }
    
    /**
     * SCA/3DS authentication failed
     * DEPENDS - might be retryable if customer can try again
     */
    public static AuthorizationFailure scaFailed(String reason, String pspErrorCode, boolean retryable) {
        return new AuthorizationFailure(
            FailureCategory.SCA_FAILED,
            reason,
            "Authentication failed. Please try again.",
            pspErrorCode,
            retryable
        );
    }
    
    /**
     * Invalid data sent to PSP
     * NOT retryable without fixing data
     */
    public static AuthorizationFailure invalidData(String reason, String pspErrorCode) {
        return new AuthorizationFailure(
            FailureCategory.INVALID_DATA,
            reason,
            "Payment information is invalid. Please check your payment details.",
            pspErrorCode,
            false // not retryable without changes
        );
    }
    
    /**
     * Authorization expired
     * NOT retryable - need new authorization
     */
    public static AuthorizationFailure expired() {
        return new AuthorizationFailure(
            FailureCategory.EXPIRED,
            "Authorization window expired",
            "Payment authorization has expired. Please try again.",
            null,
            false
        );
    }
    
    /**
     * Canceled by merchant or customer
     */
    public static AuthorizationFailure canceled(String reason) {
        return new AuthorizationFailure(
            FailureCategory.CANCELED,
            reason,
            "Payment was canceled.",
            null,
            false
        );
    }
    
    /**
     * Generic technical failure
     */
    public static AuthorizationFailure technicalFailure(
            FailureCategory category,
            String reason,
            String pspErrorCode) {
        boolean retryable = category == FailureCategory.NETWORK_ERROR ||
                           category == FailureCategory.PSP_ERROR ||
                           category == FailureCategory.TIMEOUT;
        
        return new AuthorizationFailure(
            category,
            reason,
            null, // will be generated
            pspErrorCode,
            retryable
        );
    }
    
    // Helper to generate user-friendly messages
    private static String generateUserMessage(FailureCategory category) {
        return switch (category) {
            case BUSINESS_DECLINE -> "Payment was declined. Please use a different payment method.";
            case NETWORK_ERROR -> "Unable to process payment due to a network error. Please try again.";
            case PSP_ERROR -> "Payment processor is temporarily unavailable. Please try again.";
            case TIMEOUT -> "Payment request timed out. Please try again.";
            case SCA_FAILED -> "Authentication failed. Please try again.";
            case INVALID_DATA -> "Payment information is invalid. Please check your payment details.";
            case EXPIRED -> "Payment authorization has expired. Please try again.";
            case CANCELED -> "Payment was canceled.";
            case UNKNOWN -> "An unexpected error occurred. Please try again.";
        };
    }
    
    // Query methods
    
    public boolean isRetryable() {
        return retryable;
    }
    
    public boolean isBusinessDecline() {
        return category == FailureCategory.BUSINESS_DECLINE;
    }
    
    public boolean isTechnicalError() {
        return category == FailureCategory.NETWORK_ERROR ||
               category == FailureCategory.PSP_ERROR ||
               category == FailureCategory.TIMEOUT ||
               category == FailureCategory.INVALID_DATA ||
               category == FailureCategory.SCA_FAILED;
    }
    
    public boolean isScaRelated() {
        return category == FailureCategory.SCA_FAILED;
    }
    
    // Getters
    
    public FailureCategory getCategory() {
        return category;
    }
    
    /**
     * Technical reason for developers/logs
     */
    public String getReason() {
        return reason;
    }
    
    /**
     * User-friendly message for customers
     */
    public String getUserMessage() {
        return userMessage;
    }
    
    /**
     * PSP-specific error code (if available)
     * Examples: "INSUFFICIENT_FUNDS", "CARD_EXPIRED", "FRAUD"
     */
    public Optional<String> getPspErrorCode() {
        return Optional.ofNullable(pspErrorCode);
    }
    
    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        AuthorizationFailure that = (AuthorizationFailure) o;
        return retryable == that.retryable &&
               category == that.category &&
               Objects.equals(reason, that.reason) &&
               Objects.equals(pspErrorCode, that.pspErrorCode);
    }
    
    @Override
    public int hashCode() {
        return Objects.hash(category, reason, pspErrorCode, retryable);
    }
    
    @Override
    public String toString() {
        return "AuthorizationFailure{" +
               "category=" + category +
               ", reason='" + reason + '\'' +
               ", pspErrorCode='" + pspErrorCode + '\'' +
               ", retryable=" + retryable +
               '}';
    }
}
