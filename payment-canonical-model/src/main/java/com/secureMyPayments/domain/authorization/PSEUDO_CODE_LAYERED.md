# Pseudo-Code: Layered Authorization Flow

## Complete Example with All Layers

### Layer 1: Domain (Pure Business Logic)

```java
// ============================================
// DOMAIN LAYER - No PSP Knowledge!
// ============================================

package com.secureMyPayments.domain.authorization;

/**
 * Authorization - Pure business entity
 * 
 * NO PSP-SPECIFIC KNOWLEDGE!
 * Just clean state transitions with business rules
 */
public class Authorization {
    private final String authorizationId;
    private final String merchantReference;
    private final AuthorizationStatus status;
    private final PaymentMethod paymentMethod;
    private final StrongCustomerAuthentication sca;
    private final AuthorizationFailure failure;
    private final String pspReference;
    private final List<PSPCommunication> communications;
    
    // Factory
    public static Authorization create(String id, String merchantRef, Instant expires) {
        return new Authorization(
            id,
            merchantRef,
            AuthorizationStatus.CREATED, // Initial state
            null, null, null, null,
            new ArrayList<>(),
            Instant.now(), Instant.now(), expires
        );
    }
    
    // ✅ Domain method: Pure state transition
    public Authorization markPending() {
        if (status != AuthorizationStatus.CREATED) {
            throw new IllegalStateException("Can only mark pending from CREATED");
        }
        return new Authorization(..., AuthorizationStatus.PENDING, ...);
    }
    
    // ✅ Domain method: Require SCA
    public Authorization requireSca(StrongCustomerAuthentication sca) {
        if (status != AuthorizationStatus.PENDING) {
            throw new IllegalStateException("Can only require SCA from PENDING");
        }
        return new Authorization(
            ...,
            AuthorizationStatus.REQUIRES_ACTION,
            ...,
            sca,
            ...
        );
    }
    
    // ✅ Domain method: Mark authorized
    public Authorization markAuthorized(PaymentMethod pm, String pspRef) {
        if (status == AuthorizationStatus.AUTHORIZED) {
            throw new IllegalStateException("Already authorized");
        }
        if (pm == null) {
            throw new IllegalArgumentException("Payment method required");
        }
        if (pspRef == null) {
            throw new IllegalArgumentException("PSP reference required");
        }
        
        return new Authorization(
            ...,
            AuthorizationStatus.AUTHORIZED,
            pm,    // Capture successful payment method
            ...,
            null,  // Clear failure
            pspRef,
            ...
        );
    }
    
    // ✅ Domain method: Mark declined
    public Authorization markDeclined(AuthorizationFailure failure) {
        if (failure == null || failure.getCategory() != FailureCategory.BUSINESS_DECLINE) {
            throw new IllegalArgumentException("Decline requires business decline failure");
        }
        return new Authorization(
            ...,
            AuthorizationStatus.DECLINED,
            ...,
            failure,
            ...
        );
    }
    
    // ✅ Domain method: Mark failed
    public Authorization markFailed(AuthorizationFailure failure) {
        if (failure == null) {
            throw new IllegalArgumentException("Failure details required");
        }
        return new Authorization(
            ...,
            AuthorizationStatus.FAILED,
            ...,
            failure,
            ...
        );
    }
    
    // ✅ Domain method: Update SCA
    public Authorization updateSca(StrongCustomerAuthentication updatedSca) {
        if (this.sca == null) {
            throw new IllegalStateException("No SCA to update");
        }
        return new Authorization(..., updatedSca, ...);
    }
    
    // ✅ Domain method: Record communication (for audit)
    public Authorization recordCommunication(PSPCommunication comm) {
        List<PSPCommunication> updated = new ArrayList<>(this.communications);
        updated.add(comm);
        return new Authorization(..., updated, ...);
    }
    
    // Query methods
    public boolean isAuthorized() { return status == AuthorizationStatus.AUTHORIZED; }
    public boolean requiresCustomerAction() { return status == AuthorizationStatus.REQUIRES_ACTION; }
    // ... other getters
}

/**
 * StrongCustomerAuthentication - Pure SCA entity
 */
public class StrongCustomerAuthentication {
    private final ScaStatus status;
    private final ScaMethod method;
    private final String challengeUrl;
    private final String challengeId;
    private final Instant issuedAt;
    private final Instant expiresAt;
    
    // ✅ Domain method: Issue challenge
    public static StrongCustomerAuthentication issueChallenge(
            ScaMethod method,
            String challengeUrl,
            String challengeId,
            Instant expiresAt) {
        
        Objects.requireNonNull(method, "SCA method required");
        Objects.requireNonNull(challengeUrl, "Challenge URL required");
        
        return new StrongCustomerAuthentication(
            ScaStatus.CHALLENGE_ISSUED,
            method,
            challengeUrl,
            challengeId,
            Instant.now(),
            expiresAt
        );
    }
    
    // ✅ Domain method: Mark authenticating
    public StrongCustomerAuthentication markAuthenticating() {
        if (status != ScaStatus.CHALLENGE_ISSUED) {
            throw new IllegalStateException("Can only mark authenticating from CHALLENGE_ISSUED");
        }
        return new StrongCustomerAuthentication(
            ScaStatus.CUSTOMER_AUTHENTICATING,
            ...
        );
    }
    
    // ✅ Domain method: Mark succeeded
    public StrongCustomerAuthentication markSucceeded() {
        if (status != ScaStatus.CHALLENGE_ISSUED && 
            status != ScaStatus.CUSTOMER_AUTHENTICATING) {
            throw new IllegalStateException("Invalid state for SCA success");
        }
        return new StrongCustomerAuthentication(
            ScaStatus.SUCCEEDED,
            ...
        );
    }
    
    // ✅ Domain method: Mark failed
    public StrongCustomerAuthentication markFailed() {
        return new StrongCustomerAuthentication(
            ScaStatus.FAILED,
            ...
        );
    }
    
    // ✅ Domain method: Mark expired
    public StrongCustomerAuthentication markExpired() {
        return new StrongCustomerAuthentication(
            ScaStatus.EXPIRED,
            ...
        );
    }
}

/**
 * PSPCommunication - Technical audit log
 */
public class PSPCommunication {
    private final String communicationId;
    private final CommunicationType type;
    private final CommunicationStatus status;
    private final Instant timestamp;
    private final Integer httpStatus;
    private final String pspResultCode;  // Raw PSP code (not interpreted!)
    private final String pspErrorCode;
    private final String pspErrorMessage;
    private final String pspTransactionId;
    
    // Factory methods for infrastructure to call
    public static PSPCommunication sent(...) { ... }
    public static PSPCommunication received(...) { ... }
    public static PSPCommunication failed(...) { ... }
    public static PSPCommunication error(...) { ... }
}
```

---

### Layer 2: Application (Interpretation & Orchestration)

```java
// ============================================
// APPLICATION LAYER - PSP Interpretation
// ============================================

package com.secureMyPayments.application.authorization;

/**
 * AuthorizationService - Orchestrates authorization flow
 * 
 * ✅ Interprets PSP responses
 * ✅ Calls domain methods
 * ✅ Coordinates between domain and infrastructure
 */
@Service
public class AuthorizationService {
    
    private final AuthorizationRepository authorizationRepository;
    private final AdyenAuthorizationAdapter adyenAdapter;
    private final ScaService scaService;
    private final EventPublisher eventPublisher;
    
    /**
     * Initiate authorization
     */
    @Transactional
    public Authorization initiateAuthorization(
            String merchantReference,
            MonetaryAmount amount,
            PaymentMethod paymentMethod) {
        
        // 1. Create domain entity
        Authorization authorization = Authorization.create(
            UUID.randomUUID().toString(),
            merchantReference,
            Instant.now().plus(30, ChronoUnit.MINUTES)
        );
        
        authorization = authorizationRepository.save(authorization);
        
        // 2. Send to PSP (async or sync)
        sendToPsp(authorization, amount, paymentMethod);
        
        return authorization;
    }
    
    /**
     * Send authorization to PSP
     */
    private void sendToPsp(
            Authorization authorization,
            MonetaryAmount amount,
            PaymentMethod paymentMethod) {
        
        // ✅ Application calls infrastructure
        AdyenAuthorizationResult result = adyenAdapter.authorize(
            authorization.getAuthorizationId(),
            amount,
            paymentMethod
        );
        
        // Record communication for audit
        authorization = authorization.recordCommunication(result.communication);
        
        // ✅ Application interprets result
        handleAuthorizationResult(authorization, result, paymentMethod);
    }
    
    /**
     * Handle PSP authorization result
     * 
     * ✅ THIS IS WHERE INTERPRETATION HAPPENS!
     */
    private void handleAuthorizationResult(
            Authorization authorization,
            AdyenAuthorizationResult result,
            PaymentMethod paymentMethod) {
        
        PSPCommunication comm = result.communication;
        
        // Mark as pending (request sent)
        if (comm.getStatus() == CommunicationStatus.SENT) {
            authorization = authorization.markPending();
            authorizationRepository.save(authorization);
            return;
        }
        
        // Handle response
        if (comm.getStatus() == CommunicationStatus.RECEIVED) {
            String pspResultCode = comm.getPspResultCode().orElse(null);
            
            // ✅ Application interprets PSP-specific codes
            switch (pspResultCode) {
                case "Authorised":
                    // ✅ Call domain with clean data
                    authorization = authorization.markAuthorized(
                        paymentMethod,
                        comm.getPspTransactionId().orElse(null)
                    );
                    authorizationRepository.save(authorization);
                    eventPublisher.publish(new AuthorizationSuccessEvent(authorization));
                    break;
                    
                case "ChallengeShopper":
                case "RedirectShopper":
                    // ✅ Extract SCA details from PSP response
                    StrongCustomerAuthentication sca = extractScaFromResult(result);
                    
                    // ✅ Call domain
                    authorization = authorization.requireSca(sca);
                    authorizationRepository.save(authorization);
                    eventPublisher.publish(new ScaRequiredEvent(authorization));
                    break;
                    
                case "Refused":
                    // ✅ Map PSP error to domain failure
                    AuthorizationFailure failure = mapToBusinessDecline(result);
                    
                    // ✅ Call domain
                    authorization = authorization.markDeclined(failure);
                    authorizationRepository.save(authorization);
                    eventPublisher.publish(new AuthorizationDeclinedEvent(authorization));
                    break;
                    
                case "Error":
                    // ✅ Map PSP error to domain failure
                    failure = mapToPspError(result);
                    authorization = authorization.markFailed(failure);
                    authorizationRepository.save(authorization);
                    break;
                    
                default:
                    // Unknown PSP result
                    failure = AuthorizationFailure.technicalFailure(
                        FailureCategory.PSP_ERROR,
                        "Unknown PSP result: " + pspResultCode,
                        pspResultCode
                    );
                    authorization = authorization.markFailed(failure);
                    authorizationRepository.save(authorization);
            }
        }
        
        // Handle network failure
        if (comm.getStatus() == CommunicationStatus.FAILED) {
            AuthorizationFailure failure = AuthorizationFailure.networkError(
                comm.getPspErrorMessage().orElse("Network communication failed"),
                comm.getPspErrorCode().orElse(null)
            );
            authorization = authorization.markFailed(failure);
            authorizationRepository.save(authorization);
        }
        
        // Handle payload error
        if (comm.getStatus() == CommunicationStatus.ERROR) {
            AuthorizationFailure failure = AuthorizationFailure.invalidData(
                comm.getPspErrorMessage().orElse("Invalid request data"),
                comm.getPspErrorCode().orElse(null)
            );
            authorization = authorization.markFailed(failure);
            authorizationRepository.save(authorization);
        }
    }
    
    /**
     * ✅ Application extracts SCA details from PSP response
     */
    private StrongCustomerAuthentication extractScaFromResult(AdyenAuthorizationResult result) {
        // Parse Adyen-specific response structure
        String challengeUrl = result.rawResponse.getAction().getUrl();
        String challengeId = result.rawResponse.getAction().getData().get("token");
        Instant expiresAt = Instant.now().plus(15, ChronoUnit.MINUTES);
        
        return StrongCustomerAuthentication.issueChallenge(
            ScaMethod.THREE_DS_V2,
            challengeUrl,
            challengeId,
            expiresAt
        );
    }
    
    /**
     * ✅ Application maps PSP error to domain failure
     */
    private AuthorizationFailure mapToBusinessDecline(AdyenAuthorizationResult result) {
        String refusalReason = result.rawResponse.getRefusalReason();
        String refusalCode = result.rawResponse.getRefusalReasonCode();
        
        return AuthorizationFailure.businessDecline(
            refusalReason != null ? refusalReason : "Payment declined",
            refusalCode
        );
    }
    
    private AuthorizationFailure mapToPspError(AdyenAuthorizationResult result) {
        return AuthorizationFailure.technicalFailure(
            FailureCategory.PSP_ERROR,
            result.rawResponse.getErrorMessage(),
            result.rawResponse.getErrorCode()
        );
    }
}

/**
 * ScaService - Manages SCA flow
 * 
 * ✅ Interprets SCA results
 * ✅ Calls domain SCA methods
 */
@Service
public class ScaService {
    
    private final AuthorizationRepository authorizationRepository;
    private final AuthorizationService authorizationService;
    private final AdyenScaAdapter adyenScaAdapter;
    
    /**
     * Customer clicked 3DS link
     */
    public void customerStartedAuthentication(String authorizationId) {
        Authorization authorization = authorizationRepository.findById(authorizationId);
        
        // ✅ Call domain
        StrongCustomerAuthentication sca = authorization.getSca()
            .orElseThrow()
            .markAuthenticating();
        
        authorization = authorization.updateSca(sca);
        authorizationRepository.save(authorization);
    }
    
    /**
     * Handle SCA result (from webhook or polling)
     */
    public void handleScaResult(String authorizationId, AdyenScaNotification notification) {
        Authorization authorization = authorizationRepository.findById(authorizationId);
        
        // ✅ Application interprets PSP notification
        boolean scaSuccess = "AUTHORISATION".equals(notification.getEventCode()) &&
                            notification.isSuccess();
        
        StrongCustomerAuthentication sca = authorization.getSca().orElseThrow();
        
        if (scaSuccess) {
            // ✅ Call domain: SCA succeeded
            sca = sca.markSucceeded();
            authorization = authorization.updateSca(sca);
            authorizationRepository.save(authorization);
            
            // ✅ Continue authorization flow after SCA
            continueAfterSca(authorization);
        } else {
            // ✅ Call domain: SCA failed
            sca = sca.markFailed();
            authorization = authorization.updateSca(sca);
            
            // ✅ Fail entire authorization
            AuthorizationFailure failure = AuthorizationFailure.technicalFailure(
                FailureCategory.SCA_FAILED,
                "Customer failed 3DS authentication: " + notification.getRefusalReason(),
                notification.getRefusalReasonCode()
            );
            authorization = authorization.markFailed(failure);
            authorizationRepository.save(authorization);
        }
    }
    
    /**
     * Continue authorization after successful SCA
     */
    private void continueAfterSca(Authorization authorization) {
        // Send final authorization request to PSP
        AdyenAuthorizationResult result = adyenScaAdapter.completeAuthorization(
            authorization.getAuthorizationId(),
            authorization.getSca().get().getChallengeId()
        );
        
        // Handle like normal authorization
        authorizationService.handleAuthorizationResult(authorization, result, paymentMethod);
    }
    
    /**
     * Check for expired SCA challenges (scheduled job)
     */
    @Scheduled(fixedDelay = 60000) // Every minute
    public void checkExpiredScaChallenges() {
        List<Authorization> requiresAction = authorizationRepository
            .findByStatus(AuthorizationStatus.REQUIRES_ACTION);
        
        for (Authorization auth : requiresAction) {
            StrongCustomerAuthentication sca = auth.getSca().orElse(null);
            if (sca != null && sca.getExpiresAt().isBefore(Instant.now())) {
                // ✅ Call domain: SCA expired
                sca = sca.markExpired();
                auth = auth.updateSca(sca);
                
                // ✅ Fail authorization
                AuthorizationFailure failure = AuthorizationFailure.expired();
                auth = auth.markFailed(failure);
                authorizationRepository.save(auth);
            }
        }
    }
}
```

---

### Layer 3: Infrastructure (PSP Communication)

```java
// ============================================
// INFRASTRUCTURE LAYER - PSP HTTP Communication
// ============================================

package com.secureMyPayments.infrastructure.adyen;

/**
 * AdyenAuthorizationAdapter - Talks to Adyen API
 * 
 * ✅ HTTP communication
 * ✅ Creates PSPCommunication with status
 * ❌ NO interpretation (that's application layer!)
 */
@Component
public class AdyenAuthorizationAdapter {
    
    private final AdyenHttpClient httpClient;
    private final AdyenRequestMapper requestMapper;
    
    /**
     * Send authorization to Adyen
     */
    public AdyenAuthorizationResult authorize(
            String authorizationId,
            MonetaryAmount amount,
            PaymentMethod paymentMethod) {
        
        String commId = UUID.randomUUID().toString();
        
        // 1. Build Adyen request
        AdyenPaymentRequest request = requestMapper.buildAuthorizationRequest(
            authorizationId,
            amount,
            paymentMethod
        );
        
        String rawRequest = toJson(request);
        
        // 2. Create communication (not sent yet)
        PSPCommunication comm = PSPCommunication.created(
            commId,
            CommunicationType.AUTHORIZATION_REQUEST,
            rawRequest
        );
        
        try {
            // 3. Mark as sent
            comm = PSPCommunication.sent(
                commId,
                CommunicationType.AUTHORIZATION_REQUEST,
                rawRequest
            );
            
            // 4. Send HTTP request
            long startTime = System.currentTimeMillis();
            AdyenPaymentResponse response = httpClient.post("/payments", request);
            long duration = System.currentTimeMillis() - startTime;
            
            String rawResponse = toJson(response);
            
            // 5. Mark as received
            comm = PSPCommunication.received(
                commId,
                CommunicationType.AUTHORIZATION_REQUEST,
                200,
                response.getResultCode(),      // Raw code: "Authorised", "ChallengeShopper", etc.
                response.getPspReference(),
                rawRequest,
                rawResponse,
                duration
            );
            
            return new AdyenAuthorizationResult(comm, response);
            
        } catch (SocketTimeoutException e) {
            // ✅ Infrastructure sets FAILED status
            comm = PSPCommunication.failed(
                commId,
                CommunicationType.AUTHORIZATION_REQUEST,
                "Connection timeout: " + e.getMessage(),
                rawRequest,
                30000L
            );
            return new AdyenAuthorizationResult(comm, null);
            
        } catch (HttpClientErrorException e) {
            // ✅ Infrastructure sets ERROR status
            comm = PSPCommunication.error(
                commId,
                CommunicationType.AUTHORIZATION_REQUEST,
                e.getStatusCode().value(),
                "HTTP_" + e.getStatusCode(),
                e.getResponseBodyAsString(),
                rawRequest,
                e.getResponseBodyAsString(),
                0L
            );
            return new AdyenAuthorizationResult(comm, null);
        }
    }
}

/**
 * Result object from infrastructure
 */
public class AdyenAuthorizationResult {
    public final PSPCommunication communication;  // ✅ With CommunicationStatus set
    public final AdyenPaymentResponse rawResponse; // ✅ Raw PSP response (not interpreted!)
    
    public AdyenAuthorizationResult(PSPCommunication comm, AdyenPaymentResponse response) {
        this.communication = comm;
        this.rawResponse = response;
    }
}

/**
 * Adyen HTTP client
 */
@Component
public class AdyenHttpClient {
    private final RestTemplate restTemplate;
    private final String baseUrl;
    private final String apiKey;
    
    public AdyenPaymentResponse post(String endpoint, AdyenPaymentRequest request) {
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-API-Key", apiKey);
        headers.setContentType(MediaType.APPLICATION_JSON);
        
        HttpEntity<AdyenPaymentRequest> entity = new HttpEntity<>(request, headers);
        
        ResponseEntity<AdyenPaymentResponse> response = restTemplate.exchange(
            baseUrl + endpoint,
            HttpMethod.POST,
            entity,
            AdyenPaymentResponse.class
        );
        
        return response.getBody();
    }
}
```

---

### Layer 4: Presentation (API/Controller)

```java
// ============================================
// PRESENTATION LAYER - HTTP API
// ============================================

package com.secureMyPayments.api;

@RestController
@RequestMapping("/api/v1/authorizations")
public class AuthorizationController {
    
    private final AuthorizationService authorizationService;
    private final ScaService scaService;
    
    /**
     * Initiate payment authorization
     */
    @PostMapping
    public ResponseEntity<AuthorizationResponse> initiateAuthorization(
            @RequestBody AuthorizationRequest request) {
        
        Authorization authorization = authorizationService.initiateAuthorization(
            request.getMerchantReference(),
            request.getAmount(),
            request.getPaymentMethod()
        );
        
        return ResponseEntity.ok(toResponse(authorization));
    }
    
    /**
     * Get authorization status
     */
    @GetMapping("/{authorizationId}")
    public ResponseEntity<AuthorizationResponse> getAuthorization(
            @PathVariable String authorizationId) {
        
        Authorization authorization = authorizationService.getAuthorization(authorizationId);
        return ResponseEntity.ok(toResponse(authorization));
    }
    
    /**
     * Handle Adyen webhook
     */
    @PostMapping("/webhooks/adyen")
    public ResponseEntity<Void> handleAdyenWebhook(
            @RequestBody AdyenWebhookNotification notification) {
        
        if ("AUTHORISATION".equals(notification.getEventCode())) {
            scaService.handleScaResult(
                notification.getMerchantReference(),
                notification
            );
        }
        
        return ResponseEntity.ok().build();
    }
    
    private AuthorizationResponse toResponse(Authorization auth) {
        AuthorizationResponse response = new AuthorizationResponse();
        response.setAuthorizationId(auth.getAuthorizationId());
        response.setStatus(auth.getStatus().name());
        
        // Include SCA challenge URL if needed
        if (auth.requiresCustomerAction()) {
            auth.getSca().ifPresent(sca -> {
                response.setScaChallengeUrl(sca.getChallengeUrl().orElse(null));
                response.setScaExpiresAt(sca.getExpiresAt().orElse(null));
            });
        }
        
        // Include failure details if failed
        if (auth.isFailed() || auth.isDeclined()) {
            auth.getFailure().ifPresent(failure -> {
                response.setFailureReason(failure.getUserMessage());
                response.setRetryable(failure.isRetryable());
            });
        }
        
        return response;
    }
}
```

---

## Summary: Who Does What

| Layer | Responsibility | Example |
|-------|---------------|---------|
| **Domain** | State transitions, business rules | `authorization.markAuthorized(pm, ref)` |
| **Application** | Interpret PSP responses, orchestrate | `if ("Authorised".equals(code)) { domain.markAuthorized() }` |
| **Infrastructure** | HTTP communication, set CommunicationStatus | `PSPCommunication.received(..., "Authorised", ...)` |
| **Presentation** | HTTP API, request/response mapping | `POST /authorizations` |

**Key Insight:** Domain is DUMB (in a good way!) - it just provides state transition methods. Application is SMART - it interprets PSP responses and calls the right domain methods.
