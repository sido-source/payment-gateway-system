package com.secureMyPayments.domain.authorization;

import com.secureMyPayments.domain.paymentProfile.PaymentMethod;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * Complete Authorization Flow Examples
 * 
 * Demonstrates how PSPCommunication drives Authorization status changes.
 * 
 * KEY PRINCIPLE:
 * Authorization.status is DERIVED from PSPCommunication.status + PSP result codes
 * 
 * Flow:
 * 1. Create Authorization → CREATED
 * 2. Send to PSP → PSPCommunication.status = SENT → Authorization.status = PENDING
 * 3. Receive response → PSPCommunication.status = RECEIVED + pspResultCode → Authorization.status = AUTHORIZED/DECLINED/REQUIRES_ACTION/FAILED
 */
public class CompleteAuthorizationFlowExamples {
    
    public static void main(String[] args) {
        System.out.println("=== Complete Authorization Flow Examples ===\n");
        
        scenario1_SimpleSuccess();
        scenario2_ScaFlow();
        scenario3_NetworkFailure();
        scenario4_PayloadError();
        scenario5_BusinessDecline();
    }
    
    /**
     * Scenario 1: Simple successful authorization (no SCA)
     * 
     * Flow:
     * 1. CREATED
     * 2. Send → PENDING (PSPCommunication.SENT)
     * 3. Receive "Authorised" → AUTHORIZED (PSPCommunication.RECEIVED)
     */
    private static void scenario1_SimpleSuccess() {
        System.out.println("\n--- Scenario 1: Simple Success ---");
        
        // 1. Create authorization
        Authorization auth = Authorization.create(
            "auth_001",
            "ORDER-123",
            Instant.now().plus(30, ChronoUnit.MINUTES)
        );
        System.out.println("1. Created: " + auth.getStatus()); // CREATED
        
        // 2. Send request to PSP
        PSPCommunication comm1 = PSPCommunication.created(
            "comm_001",
            CommunicationType.AUTHORIZATION_REQUEST,
            "{\"amount\": 5000, \"currency\": \"EUR\"}"
        ).markSent();
        
        DummyPaymentMethod card = new DummyPaymentMethod("CARD", "VI");
        auth = auth.recordCommunication(comm1, card);
        System.out.println("2. Sent to PSP: " + auth.getStatus()); // PENDING
        
        // 3. Receive successful response
        PSPCommunication comm2 = PSPCommunication.received(
            "comm_002",
            CommunicationType.AUTHORIZATION_REQUEST,
            200,
            "Authorised", // PSP says authorized!
            "PSP-TXN-001",
            "{\"amount\": 5000}",
            "{\"resultCode\": \"Authorised\", \"pspReference\": \"PSP-TXN-001\"}",
            1200L
        );
        
        auth = auth.recordCommunication(comm2, card);
        System.out.println("3. Response received: " + auth.getStatus()); // AUTHORIZED
        System.out.println("   PSP Reference: " + auth.getPspReference().orElse("N/A"));
        System.out.println("   Payment Method: " + auth.getPaymentMethod().map(pm -> pm.type()).orElse("N/A"));
        System.out.println("   Communications: " + auth.getCommunications().size());
        
        System.out.println("\n✓ Authorization SUCCESSFUL");
        System.out.println("  Status progression: CREATED → PENDING → AUTHORIZED");
    }
    
    /**
     * Scenario 2: Authorization with SCA/3DS
     * 
     * Flow:
     * 1. CREATED
     * 2. Send → PENDING
     * 3. Receive "ChallengeShopper" → REQUIRES_ACTION
     * 4. Customer completes 3DS
     * 5. Send again → PENDING
     * 6. Receive "Authorised" → AUTHORIZED
     */
    private static void scenario2_ScaFlow() {
        System.out.println("\n--- Scenario 2: SCA/3DS Flow ---");
        
        // 1. Create authorization
        Authorization auth = Authorization.create(
            "auth_002",
            "ORDER-456",
            Instant.now().plus(30, ChronoUnit.MINUTES)
        );
        System.out.println("1. Created: " + auth.getStatus());
        
        // 2. Send to PSP
        DummyPaymentMethod card = new DummyPaymentMethod("CARD", "VI");
        PSPCommunication comm1 = PSPCommunication.created(
            "comm_003",
            CommunicationType.AUTHORIZATION_REQUEST,
            "{\"amount\": 15000}"
        ).markSent();
        
        auth = auth.recordCommunication(comm1, card);
        System.out.println("2. Sent to PSP: " + auth.getStatus()); // PENDING
        
        // 3. Receive SCA required
        PSPCommunication comm2 = PSPCommunication.received(
            "comm_004",
            CommunicationType.AUTHORIZATION_REQUEST,
            200,
            "ChallengeShopper", // PSP requires 3DS!
            "3DS-CHALLENGE-123",
            "{\"amount\": 15000}",
            "{\"resultCode\": \"ChallengeShopper\", \"action\": {\"url\": \"https://3ds.adyen.com/...\"}}",
            1500L
        );
        
        auth = auth.recordCommunication(comm2, card);
        System.out.println("3. SCA Required: " + auth.getStatus()); // REQUIRES_ACTION
        System.out.println("   Challenge URL: " + auth.getSca().flatMap(sca -> sca.getChallengeUrl()).orElse("N/A"));
        
        // 4. Customer redirected to 3DS page...
        auth = auth.markScaInProgress();
        System.out.println("4. Customer authenticating: SCA status = " + 
            auth.getSca().map(sca -> sca.getStatus()).orElse(null)); // IN_PROGRESS
        
        // 5. Customer completed 3DS, send final authorization
        PSPCommunication comm3 = PSPCommunication.created(
            "comm_005",
            CommunicationType.POST_SCA_AUTHORIZATION,
            "{\"scaCompleted\": true}"
        ).markSent();
        
        auth = auth.recordCommunication(comm3, card);
        System.out.println("5. Post-SCA auth sent: " + auth.getStatus()); // PENDING
        
        // 6. Final authorization response
        PSPCommunication comm4 = PSPCommunication.received(
            "comm_006",
            CommunicationType.POST_SCA_AUTHORIZATION,
            200,
            "Authorised",
            "PSP-TXN-002",
            "{}",
            "{\"resultCode\": \"Authorised\", \"pspReference\": \"PSP-TXN-002\"}",
            800L
        );
        
        auth = auth.recordCommunication(comm4, card);
        System.out.println("6. Final authorization: " + auth.getStatus()); // AUTHORIZED
        System.out.println("   SCA completed successfully: " + auth.getSca().map(sca -> sca.isSuccessful()).orElse(false));
        
        System.out.println("\n✓ Authorization SUCCESSFUL (with SCA)");
        System.out.println("  Status progression: CREATED → PENDING → REQUIRES_ACTION → PENDING → AUTHORIZED");
    }
    
    /**
     * Scenario 3: Network failure (retryable)
     * 
     * Flow:
     * 1. CREATED
     * 2. Send → PENDING
     * 3. Network timeout → FAILED (PSPCommunication.FAILED)
     */
    private static void scenario3_NetworkFailure() {
        System.out.println("\n--- Scenario 3: Network Failure (Retryable) ---");
        
        Authorization auth = Authorization.create(
            "auth_003",
            "ORDER-789",
            Instant.now().plus(30, ChronoUnit.MINUTES)
        );
        System.out.println("1. Created: " + auth.getStatus());
        
        // Send to PSP
        DummyPaymentMethod card = new DummyPaymentMethod("CARD", "MC");
        PSPCommunication comm1 = PSPCommunication.created(
            "comm_007",
            CommunicationType.AUTHORIZATION_REQUEST,
            "{\"amount\": 10000}"
        ).markSent();
        
        auth = auth.recordCommunication(comm1, card);
        System.out.println("2. Sent to PSP: " + auth.getStatus());
        
        // Network timeout
        PSPCommunication comm2 = PSPCommunication.failed(
            "comm_008",
            CommunicationType.AUTHORIZATION_REQUEST,
            "Connection timeout after 30 seconds",
            "{\"amount\": 10000}",
            30000L
        );
        
        auth = auth.recordCommunication(comm2, card);
        System.out.println("3. Network failure: " + auth.getStatus()); // FAILED
        
        AuthorizationFailure failure = auth.getFailure().get();
        System.out.println("   Failure category: " + failure.getCategory()); // NETWORK_ERROR
        System.out.println("   Retryable: " + failure.isRetryable()); // true
        System.out.println("   Reason: " + failure.getReason());
        
        System.out.println("\n✗ Authorization FAILED (network error, retryable)");
        System.out.println("  Status progression: CREATED → PENDING → FAILED");
    }
    
    /**
     * Scenario 4: Payload/validation error (not retryable)
     * 
     * Flow:
     * 1. CREATED
     * 2. Send → PENDING
     * 3. Invalid data → FAILED (PSPCommunication.ERROR)
     */
    private static void scenario4_PayloadError() {
        System.out.println("\n--- Scenario 4: Payload Error (Not Retryable) ---");
        
        Authorization auth = Authorization.create(
            "auth_004",
            "ORDER-999",
            Instant.now().plus(30, ChronoUnit.MINUTES)
        );
        
        // Send invalid request
        DummyPaymentMethod card = new DummyPaymentMethod("CARD", "AMEX");
        PSPCommunication comm1 = PSPCommunication.created(
            "comm_009",
            CommunicationType.AUTHORIZATION_REQUEST,
            "{\"amount\": \"invalid\"}" // Invalid amount format!
        ).markSent();
        
        auth = auth.recordCommunication(comm1, card);
        System.out.println("1. Sent to PSP: " + auth.getStatus());
        
        // PSP returns validation error
        PSPCommunication comm2 = PSPCommunication.error(
            "comm_010",
            CommunicationType.AUTHORIZATION_REQUEST,
            400,
            "INVALID_REQUEST",
            "Amount must be a number",
            "{\"amount\": \"invalid\"}",
            "{\"error\": \"Invalid request\", \"code\": \"INVALID_REQUEST\"}",
            100L
        );
        
        auth = auth.recordCommunication(comm2, card);
        System.out.println("2. Payload error: " + auth.getStatus()); // FAILED
        
        AuthorizationFailure failure = auth.getFailure().get();
        System.out.println("   Failure category: " + failure.getCategory()); // INVALID_DATA
        System.out.println("   Retryable: " + failure.isRetryable()); // false
        System.out.println("   Reason: " + failure.getReason());
        
        System.out.println("\n✗ Authorization FAILED (payload error, not retryable)");
    }
    
    /**
     * Scenario 5: Business decline
     * 
     * Flow:
     * 1. CREATED
     * 2. Send → PENDING
     * 3. Receive "Refused" → DECLINED
     */
    private static void scenario5_BusinessDecline() {
        System.out.println("\n--- Scenario 5: Business Decline ---");
        
        Authorization auth = Authorization.create(
            "auth_005",
            "ORDER-111",
            Instant.now().plus(30, ChronoUnit.MINUTES)
        );
        
        // Send to PSP
        DummyPaymentMethod card = new DummyPaymentMethod("CARD", "VI");
        PSPCommunication comm1 = PSPCommunication.created(
            "comm_011",
            CommunicationType.AUTHORIZATION_REQUEST,
            "{\"amount\": 100000}"
        ).markSent();
        
        auth = auth.recordCommunication(comm1, card);
        System.out.println("1. Sent to PSP: " + auth.getStatus());
        
        // Bank declines - insufficient funds
        PSPCommunication comm2 = PSPCommunication.receivedWithError(
            "comm_012",
            CommunicationType.AUTHORIZATION_REQUEST,
            200,
            "Refused",
            "INSUFFICIENT_FUNDS",
            "Insufficient funds on card",
            "{\"amount\": 100000}",
            "{\"resultCode\": \"Refused\", \"refusalReason\": \"INSUFFICIENT_FUNDS\"}",
            1100L
        );
        
        auth = auth.recordCommunication(comm2, card);
        System.out.println("2. Declined: " + auth.getStatus()); // DECLINED
        
        AuthorizationFailure failure = auth.getFailure().get();
        System.out.println("   Failure category: " + failure.getCategory()); // BUSINESS_DECLINE
        System.out.println("   Retryable: " + failure.isRetryable()); // false
        System.out.println("   PSP code: " + failure.getPspErrorCode().orElse("N/A"));
        System.out.println("   User message: " + failure.getUserMessage());
        
        System.out.println("\n✗ Authorization DECLINED");
    }
    
    // ========================
    // Dummy Payment Method for Examples
    // ========================
    
    private static class DummyPaymentMethod implements PaymentMethod {
        private final String type;
        private final String subType;
        
        public DummyPaymentMethod(String type, String subType) {
            this.type = type;
            this.subType = subType;
        }
        
        @Override
        public boolean isInstant() {
            return true;
        }
        
        @Override
        public PspType supportedBy() {
            return PspType.ADYEN;
        }
        
        @Override
        public String country() {
            return "PL";
        }
        
        @Override
        public String subType() {
            return subType;
        }
        
        @Override
        public String type() {
            return type;
        }
        
        @Override
        public String toString() {
            return type + "/" + subType;
        }
    }
    
    enum PspType {
        ADYEN, STRIPE, BRAINTREE
    }
}
