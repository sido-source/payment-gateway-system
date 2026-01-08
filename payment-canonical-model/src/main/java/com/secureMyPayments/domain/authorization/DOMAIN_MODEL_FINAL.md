# Final Domain Model - Pure Authorization Abstraction

## Overview

This is the **final, production-ready domain model** with ZERO PSP-specific knowledge.

All domain classes now contain ONLY pure business logic. PSP interpretation is delegated to application layer adapters (which you'll create next).

---

## Domain Classes (Pure Business Logic)

### 1. Authorization.java ✅ FINAL

**Responsibilities:**
- Manage authorization lifecycle
- Enforce state transition rules
- Protect business invariants
- Capture successful payment method

**State Transition Methods:**
```java
// Lifecycle transitions
Authorization.create(id, merchantRef, expires) → CREATED
authorization.markPending() → PENDING
authorization.markAuthorized(pm, pspRef) → AUTHORIZED
authorization.markDeclined(failure) → DECLINED
authorization.markFailed(failure) → FAILED
authorization.markExpired() → EXPIRED
authorization.cancel(reason) → CANCELED

// SCA flow
authorization.requireSca(sca) → REQUIRES_ACTION
authorization.updateSca(updatedSca) → (stays REQUIRES_ACTION)
authorization.resumeAfterSca() → PENDING

// Audit trail
authorization.recordCommunication(comm) → (no status change!)
```

**Key Design Decisions:**
- ✅ No PSP code interpretation
- ✅ All transitions have guard conditions
- ✅ Immutable (returns new instance)
- ✅ Records communications for audit only
- ✅ Captures PaymentMethod only when AUTHORIZED

---

### 2. StrongCustomerAuthentication.java ✅ FINAL

**Responsibilities:**
- Manage SCA/3DS lifecycle
- Track authentication status
- Enforce SCA state transitions

**State Transition Methods:**
```java
// Factory
StrongCustomerAuthentication.notRequired() → NOT_REQUIRED
StrongCustomerAuthentication.issueChallenge(...) → CHALLENGE_ISSUED

// Transitions
sca.markAuthenticating() → CUSTOMER_AUTHENTICATING
sca.markSucceeded() → SUCCEEDED
sca.markFailed() → FAILED
sca.markExpired() → EXPIRED
```

**Key Design Decisions:**
- ✅ No PSP webhook interpretation
- ✅ Application layer calls transition methods
- ✅ Immutable value object
- ✅ Guards against invalid transitions

---

### 3. PSPCommunication.java (Already clean)

**Purpose:** Technical audit log of PSP interactions

**Set by:** Infrastructure layer
**Used by:** Domain for audit trail only
**NOT interpreted by domain!**

---

### 4. AuthorizationFailure.java (Already clean)

**Purpose:** Error details for business and developers

**Factory methods:**
```java
AuthorizationFailure.businessDecline(reason, pspCode)
AuthorizationFailure.networkError(reason, pspCode)
AuthorizationFailure.technicalFailure(category, reason, pspCode)
AuthorizationFailure.expired()
AuthorizationFailure.canceled(reason)
```

---

### 5. Supporting Enums (Already clean)

- `AuthorizationStatus` - Business states
- `ScaStatus` - Authentication states
- `ScaMethod` - Authentication methods
- `CommunicationStatus` - Technical states
- `CommunicationType` - Communication types
- `FailureCategory` - Error categories

---

## ACL Layer (Anti-Corruption Layer)

### CanonicalPspResult.java ✅ NEW

**Purpose:** Bridge between PSP-specific codes and domain

**NOT a domain enum!** This is adapter layer concept.

```java
public enum CanonicalPspResult {
    AUTHORIZED,      // → Call authorization.markAuthorized(pm, ref)
    DECLINED,        // → Call authorization.markDeclined(failure)
    SCA_REQUIRED,    // → Call authorization.requireSca(sca)
    TEMPORARY_ERROR, // → Call authorization.markFailed(retryable)
    PERMANENT_ERROR, // → Call authorization.markFailed(not retryable)
    UNKNOWN          // → Call authorization.markFailed + reconciliation
}
```

**How adapters use it:**
```java
// Adyen adapter
CanonicalPspResult result = mapAdyenCode(adyenResponse.getResultCode());

switch (result) {
    case AUTHORIZED:
        authorization = authorization.markAuthorized(paymentMethod, pspRef);
        break;
    case DECLINED:
        AuthorizationFailure failure = buildDeclineFailure(adyenResponse);
        authorization = authorization.markDeclined(failure);
        break;
    case SCA_REQUIRED:
        StrongCustomerAuthentication sca = extractScaDetails(adyenResponse);
        authorization = authorization.requireSca(sca);
        break;
    // ...
}
```

---

## Domain Methods Reference

### Authorization State Machine

```
            create()
              ↓
          ┌─────────┐
          │ CREATED │
          └────┬────┘
               │ markPending()
               ▼
          ┌─────────┐
          │ PENDING │◄─────────┐
          └────┬────┘           │
               │                │
    ┌──────────┼──────────┐    │ resumeAfterSca()
    │          │          │    │
    ▼          ▼          ▼    │
markAuthorized  markDeclined  requireSca
    │          │          │    │
    ▼          ▼          ▼    │
┌──────────┐ ┌─────────┐ ┌────────────┐
│AUTHORIZED│ │DECLINED │ │REQUIRES_   │
│          │ │         │ │ACTION      │
└──────────┘ └─────────┘ └────┬───────┘
                              │
                              │ updateSca()
                              └─────────┘
                                (stays in state)

From any non-terminal:
    markFailed() → FAILED
    markExpired() → EXPIRED
    cancel() → CANCELED
```

### SCA State Machine

```
  issueChallenge()
       ↓
┌──────────────┐
│CHALLENGE_    │
│ISSUED        │
└──────┬───────┘
       │ markAuthenticating()
       ▼
┌──────────────┐
│CUSTOMER_     │
│AUTHENTICATING│
└──────┬───────┘
       │
   ┌───┼───┐
   │   │   │
markSucceeded  markFailed  markExpired
   │   │   │
   ▼   ▼   ▼
[SUCCEEDED] [FAILED] [EXPIRED]
```

---

## What Domain Does NOT Do

### ❌ Domain does NOT:

1. **Interpret PSP response codes**
   ```java
   // ❌ WRONG (was in old version)
   if ("Authorised".equals(pspCode)) {
       this.status = AUTHORIZED;
   }
   ```

2. **Parse HTTP responses**
   ```java
   // ❌ WRONG
   if (httpStatus == 200) { ... }
   ```

3. **Decide retry logic**
   ```java
   // ❌ WRONG
   if (networkError && retryCount < 3) { ... }
   ```

4. **Extract PSP-specific data**
   ```java
   // ❌ WRONG
   String threeDSUrl = adyenResponse.getAction().getUrl();
   ```

5. **Make PSP-specific decisions**
   ```java
   // ❌ WRONG
   if (psp == PSP.ADYEN) { ... }
   ```

---

## What Adapters Will Do (Your Next Step)

### ✅ Adapters will:

1. **Map PSP codes to CanonicalPspResult**
   ```java
   // Adyen adapter
   private CanonicalPspResult mapAdyenCode(String code) {
       return switch (code) {
           case "Authorised" -> CanonicalPspResult.AUTHORIZED;
           case "Refused" -> CanonicalPspResult.DECLINED;
           case "ChallengeShopper" -> CanonicalPspResult.SCA_REQUIRED;
           // ...
       };
   }
   ```

2. **Extract SCA details from PSP responses**
   ```java
   private StrongCustomerAuthentication extractScaDetails(AdyenResponse resp) {
       String url = resp.getAction().getUrl();
       String challengeId = resp.getAction().getData().get("token");
       Instant expires = Instant.now().plus(15, ChronoUnit.MINUTES);
       
       return StrongCustomerAuthentication.issueChallenge(
           ScaMethod.THREE_DS_V2,
           url,
           challengeId,
           expires
       );
   }
   ```

3. **Build failure objects**
   ```java
   private AuthorizationFailure buildDeclineFailure(AdyenResponse resp) {
       return AuthorizationFailure.businessDecline(
           resp.getRefusalReason(),
           resp.getRefusalReasonCode()
       );
   }
   ```

4. **Call domain methods**
   ```java
   authorization = authorization.markAuthorized(paymentMethod, pspRef);
   authorization = authorization.requireSca(sca);
   authorization = authorization.markDeclined(failure);
   ```

---

## Example: How Adapter Uses Domain

```java
// APPLICATION LAYER - AdyenAuthorizationAdapter

public void handleAdyenResponse(
        Authorization authorization,
        AdyenPaymentResponse adyenResponse,
        PaymentMethod paymentMethod) {
    
    // 1. Map PSP code to canonical result (ACL)
    CanonicalPspResult result = mapAdyenCode(adyenResponse.getResultCode());
    
    // 2. Handle based on canonical result
    switch (result) {
        case AUTHORIZED:
            // Extract PSP reference
            String pspRef = adyenResponse.getPspReference();
            
            // Call domain method
            authorization = authorization.markAuthorized(paymentMethod, pspRef);
            break;
            
        case DECLINED:
            // Build failure object
            AuthorizationFailure failure = AuthorizationFailure.businessDecline(
                adyenResponse.getRefusalReason(),
                adyenResponse.getRefusalReasonCode()
            );
            
            // Call domain method
            authorization = authorization.markDeclined(failure);
            break;
            
        case SCA_REQUIRED:
            // Extract SCA details from Adyen-specific structure
            String challengeUrl = adyenResponse.getAction().getUrl();
            String challengeId = adyenResponse.getAction().getPaymentData();
            Instant expiresAt = Instant.now().plus(15, ChronoUnit.MINUTES);
            
            // Create SCA object
            StrongCustomerAuthentication sca = StrongCustomerAuthentication.issueChallenge(
                ScaMethod.THREE_DS_V2,
                challengeUrl,
                challengeId,
                expiresAt
            );
            
            // Call domain method
            authorization = authorization.requireSca(sca);
            break;
            
        case TEMPORARY_ERROR:
            AuthorizationFailure tempError = AuthorizationFailure.networkError(
                adyenResponse.getErrorMessage(),
                adyenResponse.getErrorCode()
            );
            authorization = authorization.markFailed(tempError);
            break;
            
        case PERMANENT_ERROR:
            AuthorizationFailure permError = AuthorizationFailure.technicalFailure(
                FailureCategory.PSP_ERROR,
                adyenResponse.getErrorMessage(),
                adyenResponse.getErrorCode()
            );
            authorization = authorization.markFailed(permError);
            break;
    }
    
    // 3. Save updated authorization
    authorizationRepository.save(authorization);
}

// ACL mapping
private CanonicalPspResult mapAdyenCode(String code) {
    return switch (code) {
        case "Authorised" -> CanonicalPspResult.AUTHORIZED;
        case "Refused" -> CanonicalPspResult.DECLINED;
        case "ChallengeShopper", "RedirectShopper", "IdentifyShopper" -> 
            CanonicalPspResult.SCA_REQUIRED;
        case "Error" -> CanonicalPspResult.PERMANENT_ERROR;
        default -> CanonicalPspResult.UNKNOWN;
    };
}
```

---

## Files Ready for Production

### Domain Layer (Pure)
1. ✅ `Authorization.java` - Main aggregate with pure state transitions
2. ✅ `StrongCustomerAuthentication.java` - SCA value object with pure transitions
3. ✅ `PSPCommunication.java` - Audit log (no interpretation)
4. ✅ `AuthorizationFailure.java` - Error details
5. ✅ `AuthorizationStatus.java` - Business states enum
6. ✅ `ScaStatus.java` - SCA states enum
7. ✅ `ScaMethod.java` - SCA methods enum
8. ✅ `CommunicationStatus.java` - Technical states enum
9. ✅ `CommunicationType.java` - Communication types enum
10. ✅ `FailureCategory.java` - Error categories enum

### ACL Layer (Bridge)
11. ✅ `acl/CanonicalPspResult.java` - PSP-independent result classification

---

## Next Steps (For You)

1. **Create Application Layer Adapters:**
   - `AdyenAuthorizationAdapter.java`
   - `StripeAuthorizationAdapter.java` (future)
   - `AdyenScaAdapter.java`

2. **Create Application Services:**
   - `AuthorizationService.java` (orchestration)
   - `ScaService.java` (SCA flow management)

3. **Create Infrastructure:**
   - `AdyenClient.java` (HTTP communication)
   - `AdyenRequestMapper.java`
   - `AdyenResponseParser.java`

The domain is now **100% pure, testable, and PSP-independent**! 🎉

---

## Testing the Domain

```java
@Test
void shouldTransitionFromCreatedToPending() {
    // Given
    Authorization auth = Authorization.create("auth_123", "ORDER-456", expires);
    assertEquals(AuthorizationStatus.CREATED, auth.getStatus());
    
    // When
    auth = auth.markPending();
    
    // Then
    assertEquals(AuthorizationStatus.PENDING, auth.getStatus());
}

@Test
void shouldNotAllowAuthorizingFromCreated() {
    // Given
    Authorization auth = Authorization.create("auth_123", "ORDER-456", expires);
    
    // When/Then
    assertThrows(IllegalStateException.class, () -> {
        auth.markAuthorized(paymentMethod, "PSP-REF");
    });
}

@Test
void shouldCapturePaymentMethodWhenAuthorized() {
    // Given
    Authorization auth = Authorization.create("auth_123", "ORDER-456", expires)
        .markPending();
    
    // When
    auth = auth.markAuthorized(paymentMethod, "PSP-REF");
    
    // Then
    assertTrue(auth.isAuthorized());
    assertTrue(auth.getPaymentMethod().isPresent());
    assertEquals(paymentMethod, auth.getPaymentMethod().get());
    assertEquals("PSP-REF", auth.getPspReference().get());
}
```

Domain tests are SIMPLE - no mocks, no infrastructure, just pure business logic! ✨
