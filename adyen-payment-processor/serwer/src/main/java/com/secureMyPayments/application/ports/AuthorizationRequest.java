package com.secureMyPayments.application.ports;

import com.secureMyPayments.domain.commons.Money;
import com.secureMyPayments.domain.paymentProfile.PaymentMethod;

import java.util.Map;

/**
 * Request to authorize payment
 * 
 * This is PSP-INDEPENDENT request format
 * Adapters translate this to PSP-specific formats
 */
public class AuthorizationRequest {
    
    private final String authorizationId;
    private final String merchantReference;
    private final Money amount;
    private final PaymentMethod paymentMethod;
    private final String shopperEmail;
    private final BillingAddress billingAddress;
    private final String returnUrl;
    private final BrowserInfo browserInfo;
    private final String shopperIp;
    
    // Optional: For marketplace/split payments
    private final String merchantAccountId;
    
    // Optional: Additional PSP-specific data
    private final Map<String, Object> metadata;
    
    private AuthorizationRequest(Builder builder) {
        this.authorizationId = builder.authorizationId;
        this.merchantReference = builder.merchantReference;
        this.amount = builder.amount;
        this.paymentMethod = builder.paymentMethod;
        this.shopperEmail = builder.shopperEmail;
        this.billingAddress = builder.billingAddress;
        this.returnUrl = builder.returnUrl;
        this.browserInfo = builder.browserInfo;
        this.shopperIp = builder.shopperIp;
        this.merchantAccountId = builder.merchantAccountId;
        this.metadata = builder.metadata;
    }
    
    // Getters
    public String getAuthorizationId() { return authorizationId; }
    public String getMerchantReference() { return merchantReference; }
    public Money getAmount() { return amount; }
    public PaymentMethod getPaymentMethod() { return paymentMethod; }
    public String getShopperEmail() { return shopperEmail; }
    public BillingAddress getBillingAddress() { return billingAddress; }
    public String getReturnUrl() { return returnUrl; }
    public BrowserInfo getBrowserInfo() { return browserInfo; }
    public String getShopperIp() { return shopperIp; }
    public String getMerchantAccountId() { return merchantAccountId; }
    public Map<String, Object> getMetadata() { return metadata; }
    
    public static Builder builder() {
        return new Builder();
    }
    
    public static class Builder {
        private String authorizationId;
        private String merchantReference;
        private Money amount;
        private PaymentMethod paymentMethod;
        private String shopperEmail;
        private BillingAddress billingAddress;
        private String returnUrl;
        private BrowserInfo browserInfo;
        private String shopperIp;
        private String merchantAccountId;
        private Map<String, Object> metadata;
        
        public Builder authorizationId(String authorizationId) {
            this.authorizationId = authorizationId;
            return this;
        }
        
        public Builder merchantReference(String merchantReference) {
            this.merchantReference = merchantReference;
            return this;
        }
        
        public Builder amount(Money amount) {
            this.amount = amount;
            return this;
        }
        
        public Builder paymentMethod(PaymentMethod paymentMethod) {
            this.paymentMethod = paymentMethod;
            return this;
        }
        
        public Builder shopperEmail(String shopperEmail) {
            this.shopperEmail = shopperEmail;
            return this;
        }
        
        public Builder billingAddress(BillingAddress billingAddress) {
            this.billingAddress = billingAddress;
            return this;
        }
        
        public Builder returnUrl(String returnUrl) {
            this.returnUrl = returnUrl;
            return this;
        }
        
        public Builder browserInfo(BrowserInfo browserInfo) {
            this.browserInfo = browserInfo;
            return this;
        }
        
        public Builder shopperIp(String shopperIp) {
            this.shopperIp = shopperIp;
            return this;
        }
        
        public Builder merchantAccountId(String merchantAccountId) {
            this.merchantAccountId = merchantAccountId;
            return this;
        }
        
        public Builder metadata(Map<String, Object> metadata) {
            this.metadata = metadata;
            return this;
        }
        
        public AuthorizationRequest build() {
            return new AuthorizationRequest(this);
        }
    }
    
    // Value objects for request data
    public record BillingAddress(
        String street,
        String houseNumber,
        String city,
        String postalCode,
        String country
    ) {}
    
    public record BrowserInfo(
        String userAgent,
        String acceptHeader,
        int screenWidth,
        int screenHeight,
        int colorDepth,
        String timeZoneOffset,
        String language,
        boolean javaEnabled
    ) {}
}
