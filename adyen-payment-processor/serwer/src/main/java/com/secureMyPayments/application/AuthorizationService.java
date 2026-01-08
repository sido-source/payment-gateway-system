package com.secureMyPayments.application;

import com.secureMyPayments.application.ports.*;
import com.secureMyPayments.domain.authorization.*;
import com.secureMyPayments.domain.authorization.acl.CanonicalPspResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * Authorization Service - Orchestrates authorization flow
 * 
 * RESPONSIBILITIES:
 * 1. Coordinate between domain, ports, and repositories
 * 2. Interpret PSP results and call appropriate domain methods
 * 3. Manage authorization lifecycle
 * 4. Handle SCA flow orchestration
 * 
 * DOES NOT:
 * - Know PSP-specific details (adapters handle that)
 * - Implement business rules (domain handles that)
 * - Handle HTTP (infrastructure handles that)
 */
public class AuthorizationService {
    
    private static final Logger log = LoggerFactory.getLogger(AuthorizationService.class);
    
    private final AuthorizationPort authorizationPort;
    private final AuthorizationRepository authorizationRepository;
    
    public AuthorizationService(
            AuthorizationPort authorizationPort,
            AuthorizationRepository authorizationRepository) {
        this.authorizationPort = authorizationPort;
        this.authorizationRepository = authorizationRepository;
    }
    
    /**
     * Initiate new authorization
     * 
     * FLOW:
     * 1. Create domain Authorization (CREATED state)
     * 2. Mark as PENDING
     * 3. Call PSP via port
     * 4. Record communication
     * 5. Interpret result and update domain
     * 6. Save
     */
    public AuthorizationResult initiateAuthorization(AuthorizationRequest request) {
        log.info("Initiating authorization: {}", request.getAuthorizationId());
        
        try {
            // 1. Create domain object
            Authorization authorization = Authorization.create(
                request.getAuthorizationId(),
                request.getMerchantReference(),
                Instant.now().plus(30, ChronoUnit.MINUTES), // 30 min expiry
                request.getPaymentMethod()
            );
            
            // 2. Mark as pending (about to call PSP)
            authorization = authorization.markPending();
            authorizationRepository.save(authorization);
            
            // 3. Call PSP via adapter
            PspAuthorizationResult pspResult = authorizationPort.requestAuthorization(request);
            
            // 4. Record PSP communication for audit
            PSPCommunication communication = buildCommunication(pspResult);
            authorization = authorization.recordCommunication(communication);
            
            // 5. Interpret result and update domain
            authorization = interpretAndApplyResult(authorization, pspResult);
            
            // 6. Save final state
            authorizationRepository.save(authorization);
            
            log.info("Authorization completed with status: {}", authorization.getStatus());
            
            return AuthorizationResult.fromDomain(authorization);
            
        } catch (Exception e) {
            log.error("Authorization failed with exception", e);
            throw new AuthorizationException("Authorization processing failed", e);
        }
    }
    
    /**
     * Handle SCA completion (webhook or redirect return)
     * 
     * FLOW:
     * 1. Load authorization
     * 2. Verify in REQUIRES_ACTION state
     * 3. Update SCA status based on result
     * 4. If succeeded, resume authorization flow
     * 5. If failed, mark authorization as failed
     */
    public AuthorizationResult handleScaCompletion(ScaCompletionDetails scaDetails) {
        log.info("Handling SCA completion for: {}, success: {}", 
            scaDetails.authorizationId(), scaDetails.success());
        
        Authorization authorization = authorizationRepository
            .findById(scaDetails.authorizationId())
            .orElseThrow(() -> new AuthorizationNotFoundException(scaDetails.authorizationId()));
        
        if (!authorization.requiresCustomerAction()) {
            log.warn("Authorization not in REQUIRES_ACTION state: {}", authorization.getStatus());
            return AuthorizationResult.fromDomain(authorization);
        }
        
        if (scaDetails.success()) {
            // SCA succeeded - update domain and resume flow
            StrongCustomerAuthentication updatedSca = authorization.getSca()
                .orElseThrow()
                .markSucceeded();
            
            authorization = authorization.updateSca(updatedSca);
            authorization = authorization.resumeAfterSca();
            
            // Call PSP to complete authorization (if needed by PSP)
            PspAuthorizationResult completionResult = authorizationPort
                .completeAuthorizationAfterSca(authorization.getAuthorizationId(), scaDetails);
            
            // Record and interpret result
            PSPCommunication communication = buildCommunication(completionResult);
            authorization = authorization.recordCommunication(communication);
            authorization = interpretAndApplyResult(authorization, completionResult);
            
        } else {
            // SCA failed
            StrongCustomerAuthentication updatedSca = authorization.getSca()
                .orElseThrow()
                .markFailed();
            
            authorization = authorization.updateSca(updatedSca);
            
            AuthorizationFailure failure = AuthorizationFailure.scaFailed(scaDetails.failureReason());
            authorization = authorization.markFailed(failure);
        }
        
        authorizationRepository.save(authorization);
        return AuthorizationResult.fromDomain(authorization);
    }
    
    // ============================================
    // RESULT INTERPRETATION (Core Logic)
    // ============================================
    
    /**
     * Interpret PSP result and apply to domain
     * 
     * This is where we bridge PSP responses to domain methods
     * Uses CanonicalPspResult to make PSP-independent decisions
     */
    private Authorization interpretAndApplyResult(
            Authorization authorization, 
            PspAuthorizationResult pspResult) {
        
        CanonicalPspResult canonical = pspResult.getCanonicalResult();
        log.debug("Interpreting canonical result: {} for auth: {}", 
            canonical, authorization.getAuthorizationId());
        
        return switch (canonical) {
            case AUTHORIZED -> applyAuthorized(authorization, pspResult);
            case DECLINED -> applyDeclined(authorization, pspResult);
            case SCA_REQUIRED -> applyScaRequired(authorization, pspResult);
            case NETWORK_ERROR -> applyNetworkError(authorization, pspResult);
            case PROCESSING_ERROR -> applyProcessingError(authorization, pspResult);
            case INVALID_REQUEST -> applyInvalidRequest(authorization, pspResult);
        };
    }
    
    private Authorization applyAuthorized(Authorization auth, PspAuthorizationResult result) {
        String pspRef = result.getPspReference()
            .orElseThrow(() -> new IllegalStateException("PSP reference required for authorization"));
        
        return auth.markAuthorized(auth.getPaymentMethod().orElseThrow(), pspRef);
    }
    
    private Authorization applyDeclined(Authorization auth, PspAuthorizationResult result) {
        PspAuthorizationResult.ErrorDetails error = result.getErrorDetails()
            .orElseThrow(() -> new IllegalStateException("Error details required for decline"));
        
        AuthorizationFailure failure = AuthorizationFailure.declined(
            error.errorCode(),
            error.errorMessage()
        );
        
        return auth.markDeclined(failure);
    }
    
    private Authorization applyScaRequired(Authorization auth, PspAuthorizationResult result) {
        PspAuthorizationResult.ScaDetails scaDetails = result.getScaDetails()
            .orElseThrow(() -> new IllegalStateException("SCA details required"));
        
        ScaMethod scaMethod = ScaMethod.valueOf(scaDetails.scaMethod());
        
        StrongCustomerAuthentication sca = StrongCustomerAuthentication.issueChallenge(
            scaMethod,
            scaDetails.challengeUrl(),
            scaDetails.challengeId(),
            scaDetails.expiresAt()
        );
        
        return auth.requireSca(sca);
    }
    
    private Authorization applyNetworkError(Authorization auth, PspAuthorizationResult result) {
        PspAuthorizationResult.ErrorDetails error = result.getErrorDetails()
            .orElse(new PspAuthorizationResult.ErrorDetails("NETWORK_ERROR", "Unknown", "INFRASTRUCTURE"));
        
        AuthorizationFailure failure = AuthorizationFailure.networkError(error.errorMessage());
        return auth.markFailed(failure);
    }
    
    private Authorization applyProcessingError(Authorization auth, PspAuthorizationResult result) {
        PspAuthorizationResult.ErrorDetails error = result.getErrorDetails()
            .orElse(new PspAuthorizationResult.ErrorDetails("PROCESSING_ERROR", "Unknown", "PSP_ERROR"));
        
        AuthorizationFailure failure = AuthorizationFailure.pspError(
            error.errorCode(),
            error.errorMessage()
        );
        return auth.markFailed(failure);
    }
    
    private Authorization applyInvalidRequest(Authorization auth, PspAuthorizationResult result) {
        PspAuthorizationResult.ErrorDetails error = result.getErrorDetails()
            .orElse(new PspAuthorizationResult.ErrorDetails("INVALID_REQUEST", "Unknown", "VALIDATION"));
        
        AuthorizationFailure failure = AuthorizationFailure.validationError(error.errorMessage());
        return auth.markFailed(failure);
    }
    
    // ============================================
    // HELPERS
    // ============================================
    
    private PSPCommunication buildCommunication(PspAuthorizationResult result) {
        // Build communication record for audit trail
        String commId = java.util.UUID.randomUUID().toString();
        
        PSPCommunication comm = PSPCommunication.created(
            commId,
            CommunicationType.AUTHORIZATION_REQUEST,
            "Request sent"
        );
        
        comm = comm.markSent();
        
        if (result.isError()) {
            if (result.isRetryable()) {
                return PSPCommunication.failed(
                    commId,
                    CommunicationType.AUTHORIZATION_REQUEST,
                    result.getErrorDetails().map(e -> e.errorMessage()).orElse("Unknown error"),
                    "Request",
                    0L
                );
            } else {
                return PSPCommunication.error(
                    commId,
                    CommunicationType.AUTHORIZATION_REQUEST,
                    500,
                    result.getPspRawCode(),
                    result.getErrorDetails().map(e -> e.errorMessage()).orElse("Unknown error"),
                    "Request",
                    result.getRawResponse(),
                    0L
                );
            }
        }
        
        return PSPCommunication.received(
            commId,
            CommunicationType.AUTHORIZATION_REQUEST,
            200,
            result.getPspRawCode(),
            result.getPspReference().orElse(null),
            "Request",
            result.getRawResponse(),
            0L
        );
    }
}
