# Quick Reference: Who Changes What Status

## Visual Layer Diagram

```
┌───────────────────────────────────────────────────────────────┐
│                    PRESENTATION LAYER                          │
│  AuthorizationController, WebhookController                    │
│  - Receives HTTP requests                                      │
│  - Delegates to application services                           │
└─────────────────────────┬─────────────────────────────────────┘
                          │
                          ▼
┌───────────────────────────────────────────────────────────────┐
│                    APPLICATION LAYER                           │
│  AuthorizationService, ScaService, AdyenAdapter                │
│                                                                 │
│  ✅ INTERPRETS PSP responses                                   │
│  ✅ CALLS domain methods                                       │
│  ✅ CHANGES AuthorizationStatus by calling domain              │
│  ✅ CHANGES ScaStatus by calling domain                        │
│                                                                 │
│  if ("Authorised".equals(pspCode)) {                           │
│      domain.markAuthorized(pm, ref);  ← Calls domain          │
│  }                                                              │
└─────────────────────────┬─────────────────────────────────────┘
                          │
                          ▼
┌───────────────────────────────────────────────────────────────┐
│                      DOMAIN LAYER                              │
│  Authorization, StrongCustomerAuthentication                   │
│                                                                 │
│  ❌ NO interpretation                                          │
│  ✅ Pure state transitions                                     │
│  ✅ Business rule enforcement                                  │
│                                                                 │
│  public Authorization markAuthorized(pm, ref) {                │
│      if (status != PENDING) throw ...;                         │
│      return new Authorization(..., AUTHORIZED, pm, ref);       │
│  }                                                              │
└─────────────────────────┬─────────────────────────────────────┘
                          │
                          ▼
┌───────────────────────────────────────────────────────────────┐
│                  INFRASTRUCTURE LAYER                          │
│  AdyenClient, PSPCommunication                                 │
│                                                                 │
│  ✅ HTTP communication                                         │
│  ✅ CREATES PSPCommunication                                   │
│  ✅ SETS CommunicationStatus                                   │
│                                                                 │
│  try {                                                          │
│      response = http.post(...);                                │
│      return PSPCommunication.received(...);  ← Sets RECEIVED  │
│  } catch (Timeout e) {                                         │
│      return PSPCommunication.failed(...);    ← Sets FAILED    │
│  }                                                              │
└───────────────────────────────────────────────────────────────┘
```

---

## Status Change Matrix

| Status Type | Who Changes It | How | Example |
|-------------|---------------|-----|---------|
| **CommunicationStatus** | Infrastructure | HTTP result | `PSPCommunication.received(...)` |
| **ScaStatus** | Application (ScaService) | Interprets PSP webhook | `sca.markSucceeded()` after webhook |
| **AuthorizationStatus** | Application (AuthService) | Interprets PSP + calls domain | `auth.markAuthorized(...)` |

---

## Status Flow Example

### Scenario: Simple Authorization (No SCA)

```
Step 1: Create
───────────────
Who: Application (AuthorizationService)
Code: Authorization.create(...)
Result: AuthorizationStatus = CREATED

Step 2: Send to PSP
───────────────
Who: Infrastructure (AdyenClient)
Code: httpClient.post(...) → response received
Result: CommunicationStatus = SENT → RECEIVED

Who: Application (AuthorizationService)
Code: if (comm.status == SENT) { auth.markPending() }
Result: AuthorizationStatus = PENDING

Step 3: Interpret Response
───────────────
Who: Application (AuthorizationService)
Code: if ("Authorised".equals(pspCode)) { auth.markAuthorized(pm, ref) }
Result: AuthorizationStatus = AUTHORIZED
        PaymentMethod = captured
```

### Scenario: Authorization with SCA

```
Steps 1-2: Same as above
───────────────
AuthorizationStatus = PENDING
CommunicationStatus = RECEIVED (with code "ChallengeShopper")

Step 3: Require SCA
───────────────
Who: Application (AuthorizationService)
Code: 
  - if ("ChallengeShopper".equals(pspCode)) {
  - sca = extractSca(response)  // Application extracts
  - auth.requireSca(sca)         // Domain executes
  }
Result: 
  - AuthorizationStatus = REQUIRES_ACTION
  - ScaStatus = CHALLENGE_ISSUED

Step 4: Customer Authenticates
───────────────
Who: Application (ScaService)
Code: scaService.customerStarted(authId)
      sca.markAuthenticating()  // Domain executes
Result: ScaStatus = CUSTOMER_AUTHENTICATING

Step 5: SCA Success
───────────────
Who: Infrastructure (WebhookController)
Code: Receives webhook from PSP

Who: Application (ScaService)
Code: 
  - if (webhook.success) {
  - sca.markSucceeded()           // Domain executes
  - authService.continueAfterSca()
  }
Result: 
  - ScaStatus = SUCCEEDED
  - AuthorizationStatus = PENDING (back to pending!)
  - New PSP request sent

Step 6: Final Authorization
───────────────
Who: Infrastructure (AdyenClient)
Code: response received with "Authorised"
Result: CommunicationStatus = RECEIVED

Who: Application (AuthorizationService)
Code: if ("Authorised".equals(pspCode)) { auth.markAuthorized(pm, ref) }
Result: 
  - AuthorizationStatus = AUTHORIZED
  - PaymentMethod = captured
```

---

## Key Methods by Layer

### Infrastructure Layer

```java
// AdyenClient
PSPCommunication authorize(AuthorizationRequest request) {
    try {
        response = http.post(...);
        return PSPCommunication.received(...);  // ✅ Sets status
    } catch (Timeout e) {
        return PSPCommunication.failed(...);     // ✅ Sets status
    }
}
```

### Application Layer

```java
// AuthorizationService
void handleResult(Authorization auth, PSPCommunication comm, PaymentMethod pm) {
    String code = comm.getPspResultCode().orElse(null);
    
    // ✅ INTERPRETS PSP code
    if ("Authorised".equals(code)) {
        auth = auth.markAuthorized(pm, ref);  // ✅ CALLS domain
    } else if ("ChallengeShopper".equals(code)) {
        ScaChallenge sca = extractSca(comm);   // ✅ INTERPRETS response
        auth = auth.requireSca(sca);           // ✅ CALLS domain
    } else if ("Refused".equals(code)) {
        Failure f = mapDecline(comm);          // ✅ INTERPRETS error
        auth = auth.markDeclined(f);           // ✅ CALLS domain
    }
}

// ScaService
void handleWebhook(String authId, Webhook webhook) {
    Authorization auth = repo.findById(authId);
    
    // ✅ INTERPRETS webhook
    if (webhook.isSuccess()) {
        StrongCustomerAuthentication sca = auth.getSca().get();
        sca = sca.markSucceeded();  // ✅ CALLS domain
        auth = auth.updateSca(sca); // ✅ CALLS domain
    }
}
```

### Domain Layer

```java
// Authorization
public Authorization markAuthorized(PaymentMethod pm, String pspRef) {
    // ✅ VALIDATES state transition
    if (this.status != AuthorizationStatus.PENDING) {
        throw new IllegalStateException("Can only authorize from PENDING");
    }
    
    // ✅ ENFORCES invariants
    Objects.requireNonNull(pm, "Payment method required");
    Objects.requireNonNull(pspRef, "PSP reference required");
    
    // ✅ RETURNS new instance
    return new Authorization(
        ...,
        AuthorizationStatus.AUTHORIZED,  // ✅ PURE state change
        pm,
        null,  // clear failure
        pspRef,
        ...
    );
}

// StrongCustomerAuthentication
public StrongCustomerAuthentication markSucceeded() {
    // ✅ VALIDATES state transition
    if (this.status != ScaStatus.CHALLENGE_ISSUED && 
        this.status != ScaStatus.CUSTOMER_AUTHENTICATING) {
        throw new IllegalStateException("Invalid state for SCA success");
    }
    
    // ✅ RETURNS new instance
    return new StrongCustomerAuthentication(
        ScaStatus.SUCCEEDED,  // ✅ PURE state change
        this.method,
        this.challengeUrl,
        ...
    );
}
```

---

## The Golden Rule

```
┌─────────────────────────────────────────────────────────┐
│  Infrastructure OBSERVES (HTTP, timeouts, errors)       │
│        ↓                                                 │
│  Application INTERPRETS (PSP codes → domain actions)    │
│        ↓                                                 │
│  Domain EXECUTES (state transitions, invariants)        │
└─────────────────────────────────────────────────────────┘
```

**Infrastructure says:** "PSP returned HTTP 200 with code 'Authorised'"
**Application says:** "'Authorised' means success, call domain.markAuthorized()"
**Domain says:** "OK, transitioning from PENDING to AUTHORIZED"

---

## Common Mistake to Avoid

### ❌ WRONG: Domain Interprets PSP

```java
// Domain layer (Authorization.java)
public Authorization handlePspResponse(PSPCommunication comm) {
    if ("Authorised".equals(comm.getPspResultCode())) {  // ❌ Domain knows PSP!
        this.status = AuthorizationStatus.AUTHORIZED;
    }
}
```

### ✅ CORRECT: Application Interprets, Domain Executes

```java
// Application layer (AuthorizationService.java)
public void handleResult(Authorization auth, PSPCommunication comm) {
    if ("Authorised".equals(comm.getPspResultCode())) {  // ✅ Application interprets
        auth = auth.markAuthorized(pm, ref);              // ✅ Domain executes
    }
}

// Domain layer (Authorization.java)
public Authorization markAuthorized(PaymentMethod pm, String ref) {
    // ✅ Pure state transition, no interpretation
    return new Authorization(..., AuthorizationStatus.AUTHORIZED, pm, ref, ...);
}
```

---

This architecture keeps domain pure, makes testing easy, and allows supporting multiple PSPs without changing domain logic! 🎉
