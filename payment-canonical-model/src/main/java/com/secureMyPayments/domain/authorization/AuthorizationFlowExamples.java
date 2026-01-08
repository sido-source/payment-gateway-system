package com.secureMyPayments.domain.authorization;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * AuthorizationFlowExamples - Real-World Scenarios
 * 
 * Demonstrates how the simplified authorization model handles:
 * 1. Simple successful authorization
 * 2. SCA/3DS required flow
 * 3. SCA failure - showing error visibility
 * 4. Network timeout with retry
 * 5. Business decline
 * 
 * KEY: Error Visibility
 * =====================
 * Business view: authorization.getStatus()  
 *   - PENDING, REQUIRES_ACTION, AUTHORIZED, DECLINED, FAILED
 * 
 * Developer view: authorization.getFailure()
 *   - Category: NETWORK_ERROR, SCA_FAILED, BUSINESS_DECLINE, etc.
 *   - Reason: "Customer canceled 3DS authentication"
 *   - PSP code: "3DS_CANCELED"
 *   - User message: "Authentication failed. Please try again."
 * 
 * Technical view: authorization.getLastCommunication()
 *   - HTTP status: 200
 *   - PSP result code: "ChallengeShopper"
 *   - Duration: 1500ms
 */
public class AuthorizationFlowExamples {
    
    public static void main(String[] args) {
        System.out.println("=== Authorization Flow Examples ===\n");
        
        scenario1_SimpleSuccess();
        scenario2_ScaFlow();
        scenario3_ScaFailure(); // KEY: Error visibility
        scenario4_NetworkTimeout();
        scenario5_BusinessDecline();
    }
    
    /**
     * Scenario 1: Simple successful authorization (no SCA required)
     */
    private static void scenario1_SimpleSuccess() {
        System.out.println("\n--- Scenario 1: Simple Success (No SCA) ---");
        
        // Create authorization
        Authorization auth = Authorization.createPending(
            "auth_001",
            "ORDER-123",
            Instant.now().plus(30, ChronoUnit.MINUTES)
        );
        System.out.println("Created: " + auth.getStatus());
        
        // PSP responds with success
        PSPCommunication comm = PSPCommunication.success(
            "comm_001",
            CommunicationType.AUTHORIZATION_REQUEST,
            200,
            "Authorised",
            1200L
        );
        
        auth = auth.markAuthorized("PSP-TXN-001", comm);
        
        System.out.println("✓ Status: " + auth.getStatus());
        System.out.println("✓ PSP Reference: " + auth.getPspReference().orElse("N/A"));
        System.out.println("✓ Authorized: " + auth.isAuthorized());
    }
    
    /**
     * Scenario 2: SCA/3DS required - successful flow
     */
    private static void scenario2_ScaFlow() {
        System.out.println("\n--- Scenario 2: SCA Required (Success) ---");
        
        Authorization auth = Authorization.createPending(
            "auth_002",
            "ORDER-456",
            Instant.now().plus(30, ChronoUnit.MINUTES)
        );
        
        // PSP requires 3DS
        StrongCustomerAuthentication sca = StrongCustomerAuthentication.required(
            ScaMethod.THREE_DS_V2,
            "https://3ds.adyen.com/challenge/xyz",
            "3ds_challenge_123",
            Instant.now().plus(15, ChronoUnit.MINUTES)
        );
        
        PSPCommunication comm1 = PSPCommunication.success(
            "comm_002",
            CommunicationType.AUTHORIZATION_REQUEST,
            200,
            "ChallengeShopper",
            1500L
        );
        
        auth = auth.requireAction(sca, comm1);
        
        System.out.println("Status: " + auth.getStatus());
        System.out.println("Requires action: " + auth.requiresCustomerAction());
        System.out.println("Challenge URL: " + auth.getSca().get().getChallengeUrl().orElse("N/A"));
        System.out.println("[Customer redirected to 3DS page...]");
        
        // Customer completes 3DS
        auth = auth.markScaInProgress();
        System.out.println("SCA status: " + auth.getSca().get().getStatus());
        
        auth = auth.completeScaSuccessfully();
        System.out.println("SCA completed, continuing authorization...");
        
        // Final authorization after SCA
        PSPCommunication comm2 = PSPCommunication.success(
            "comm_003",
            CommunicationType.POST_SCA_AUTHORIZATION,
            200,
            "Authorised",
            800L
        );
        
        auth = auth.markAuthorized("PSP-TXN-002", comm2);
        
        System.out.println("✓ Final status: " + auth.getStatus());
        System.out.println("✓ SCA successful: " + auth.getSca().get().isSuccessful());
    }
    
    /**
     * Scenario 3: SCA FAILS - Demonstrates error visibility
     * 
     * This is KEY to your question about error visibility!
     */
    private static void scenario3_ScaFailure() {
        System.out.println("\n--- Scenario 3: SCA FAILURE (Error Visibility) ---");
        
        Authorization auth = Authorization.createPending(
            "auth_003",
            "ORDER-789",
            Instant.now().plus(30, ChronoUnit.MINUTES)
        );
        
        // PSP requires 3DS
        StrongCustomerAuthentication sca = StrongCustomerAuthentication.required(
            ScaMethod.THREE_DS_V2,
            "https://3ds.adyen.com/challenge/abc",
            "3ds_challenge_456",
            Instant.now().plus(15, ChronoUnit.MINUTES)
        );
        
        PSPCommunication comm1 = PSPCommunication.success(
            "comm_004",
            CommunicationType.AUTHORIZATION_REQUEST,
            200,
            "ChallengeShopper",
            1300L
        );
        
        auth = auth.requireAction(sca, comm1);
        System.out.println("Status: " + auth.getStatus());
        System.out.println("[Customer redirected to 3DS page...]");
        
        auth = auth.markScaInProgress();
        System.out.println("[Customer entering password...]");
        
        // Customer cancels 3DS authentication
        PSPCommunication comm2 = PSPCommunication.failure(
            "comm_005",
            CommunicationType.SCA_STATUS_CHECK,
            200,
            "Refused",
            "3DS_CANCELED",
            "Customer canceled 3DS authentication",
            900L
        );
        
        auth = auth.failSca("Customer canceled 3DS authentication", comm2);
        
        // ERROR VISIBILITY - This answers your question!
        System.out.println("\n=== ERROR VISIBILITY ===");
        
        // 1. Business view (for merchants/UI)
        System.out.println("1. BUSINESS VIEW:");
        System.out.println("   Status: " + auth.getStatus()); // FAILED
        System.out.println("   Is failed: " + auth.isFailed()); // true
        
        // 2. Developer view (for debugging/logging)
        System.out.println("\n2. DEVELOPER VIEW:");
        AuthorizationFailure failure = auth.getFailure().get();
        System.out.println("   Category: " + failure.getCategory()); // SCA_FAILED
        System.out.println("   Reason: " + failure.getReason()); // "Customer canceled..."
        System.out.println("   PSP error: " + failure.getPspErrorCode().orElse("N/A")); // "3DS_CANCELED"
        System.out.println("   Retryable: " + failure.isRetryable());
        System.out.println("   SCA related: " + failure.isScaRelated());
        
        // 3. User-facing message
        System.out.println("\n3. USER MESSAGE:");
        System.out.println("   \"" + failure.getUserMessage() + "\"");
        
        // 4. Technical audit (for support/debugging)
        System.out.println("\n4. TECHNICAL AUDIT:");
        PSPCommunication lastComm = auth.getLastCommunication().get();
        System.out.println("   Communication ID: " + lastComm.getCommunicationId());
        System.out.println("   Type: " + lastComm.getType());
        System.out.println("   HTTP status: " + lastComm.getHttpStatus().orElse(null));
        System.out.println("   PSP result: " + lastComm.getPspResultCode().orElse("N/A"));
        System.out.println("   Duration: " + lastComm.getDurationMs().orElse(0L) + "ms");
        
        // 5. SCA details still accessible
        System.out.println("\n5. SCA DETAILS:");
        StrongCustomerAuthentication failedSca = auth.getSca().get();
        System.out.println("   SCA status: " + failedSca.getStatus()); // FAILED
        System.out.println("   Method: " + failedSca.getMethod().orElse(null));
        System.out.println("   Failed: " + failedSca.hasFailed());
        
        System.out.println("\n✗ Authorization FAILED due to SCA failure");
        System.out.println("  Business sees: FAILED status");
        System.out.println("  Developer sees: Full error context");
    }
    
    /**
     * Scenario 4: Network timeout
     */
    private static void scenario4_NetworkTimeout() {
        System.out.println("\n--- Scenario 4: Network Timeout ---");
        
        Authorization auth = Authorization.createPending(
            "auth_004",
            "ORDER-999",
            Instant.now().plus(30, ChronoUnit.MINUTES)
        );
        
        // Network timeout
        PSPCommunication comm = PSPCommunication.timeout(
            "comm_006",
            CommunicationType.AUTHORIZATION_REQUEST,
            30000L
        );
        
        auth = auth.markFailed(
            FailureCategory.TIMEOUT,
            "Request timed out after 30 seconds",
            comm
        );
        
        System.out.println("Status: " + auth.getStatus()); // FAILED
        AuthorizationFailure failure = auth.getFailure().get();
        System.out.println("Category: " + failure.getCategory()); // TIMEOUT
        System.out.println("Retryable: " + failure.isRetryable()); // true
        System.out.println("User message: " + failure.getUserMessage());
        
        System.out.println("\n✗ Authorization FAILED (timeout, retryable)");
    }
    
    /**
     * Scenario 5: Business decline
     */
    private static void scenario5_BusinessDecline() {
        System.out.println("\n--- Scenario 5: Business Decline ---");
        
        Authorization auth = Authorization.createPending(
            "auth_005",
            "ORDER-111",
            Instant.now().plus(30, ChronoUnit.MINUTES)
        );
        
        // Bank declines - insufficient funds
        PSPCommunication comm = PSPCommunication.failure(
            "comm_007",
            CommunicationType.AUTHORIZATION_REQUEST,
            200,
            "Refused",
            "INSUFFICIENT_FUNDS",
            "Insufficient funds on card",
            1100L
        );
        
        auth = auth.markDeclined("Insufficient funds on card", comm);
        
        System.out.println("Status: " + auth.getStatus()); // DECLINED
        System.out.println("Is declined: " + auth.isDeclined()); // true
        
        AuthorizationFailure failure = auth.getFailure().get();
        System.out.println("Category: " + failure.getCategory()); // BUSINESS_DECLINE
        System.out.println("PSP code: " + failure.getPspErrorCode().orElse("N/A"));
        System.out.println("Retryable: " + failure.isRetryable()); // false
        System.out.println("User message: " + failure.getUserMessage());
        
        System.out.println("\n✗ Authorization DECLINED (not retryable)");
    }
}
