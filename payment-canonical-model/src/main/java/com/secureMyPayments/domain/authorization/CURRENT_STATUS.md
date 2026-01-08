# Authorization Domain - Final Structure

## 📂 Current Files

```
authorization/
├── 🎯 DOMAIN_MODEL_FINAL.md          ← ⭐ START HERE! Complete domain overview
│
├── Domain Classes (Pure Business Logic):
│   ├── Authorization.java             ✅ FINAL - Main aggregate, pure state transitions
│   ├── StrongCustomerAuthentication.java ✅ FINAL - SCA value object, pure transitions
│   ├── PSPCommunication.java         ✅ Audit log only
│   ├── AuthorizationFailure.java     ✅ Error details
│   ├── AuthorizationStatus.java      ✅ Business states enum
│   ├── ScaStatus.java                ✅ SCA states enum
│   ├── ScaMethod.java                ✅ SCA methods enum
│   ├── CommunicationStatus.java      ✅ Technical states enum
│   ├── CommunicationType.java        ✅ Communication types enum
│   └── FailureCategory.java          ✅ Error categories enum
│
├── ACL Layer (Anti-Corruption Layer):
│   └── acl/
│       └── CanonicalPspResult.java   ✅ FINAL - PSP-independent result mapping
│
└── Documentation:
    ├── PSEUDO_CODE_LAYERED.md        📖 Complete examples with all layers
    ├── LAYERED_ARCHITECTURE.md       📖 Architecture explanation
    ├── STATE_DIAGRAMS.md             📊 State transitions
    ├── QUICK_REFERENCE.md            📋 Quick lookup
    ├── FINAL_SUMMARY.md              📝 Summary
    └── README.md                     📚 Original docs
```

---

## ✅ What's Ready

### Domain Layer (100% Pure)

All domain classes now contain ZERO PSP-specific knowledge:

1. **Authorization** - Pure state transitions
   - No PSP code interpretation
   - Just clean business methods
   - Guards on all transitions
   - Immutable

2. **StrongCustomerAuthentication** - Pure SCA lifecycle
   - No webhook parsing
   - Just clean state transitions
   - Immutable value object

3. **Supporting Classes** - All clean
   - Enums with clear semantics
   - Value objects
   - No infrastructure concerns

### ACL Layer

**CanonicalPspResult** - Bridge between PSP and domain
- Maps PSP codes to canonical results
- Helps adapters know which domain method to call
- PSP-independent

---

## 🚀 What You'll Build Next (Application Layer)

### Adapters (Your Next Prompt)

You mentioned you'll create these next:

```java
// PSP-specific adapters
AdyenAuthorizationAdapter
  - mapAdyenCode() → CanonicalPspResult
  - extractScaDetails() → StrongCustomerAuthentication
  - buildFailure() → AuthorizationFailure
  - handleAdyenResponse() → calls domain methods

StripeAuthorizationAdapter (future)
  - Same pattern, different PSP codes
  
AdyenScaAdapter
  - handleScaWebhook()
  - Parse Adyen SCA notifications
  - Call sca.markSucceeded() / sca.markFailed()
```

### Services (Orchestration)

```java
AuthorizationService
  - initiateAuthorization()
  - Uses adapters to interpret PSP responses
  - Calls domain methods
  - Coordinates flow

ScaService
  - handleScaResult()
  - Manages SCA lifecycle
  - Schedules expiry checks
```

---

## 🎯 Domain Methods Reference

### Authorization Commands

```java
// Creation
Authorization.create(id, ref, expires) → CREATED

// Lifecycle
auth.markPending() → PENDING
auth.markAuthorized(pm, pspRef) → AUTHORIZED
auth.markDeclined(failure) → DECLINED
auth.markFailed(failure) → FAILED
auth.markExpired() → EXPIRED
auth.cancel(reason) → CANCELED

// SCA flow
auth.requireSca(sca) → REQUIRES_ACTION
auth.updateSca(updatedSca) → REQUIRES_ACTION (stays)
auth.resumeAfterSca() → PENDING

// Audit
auth.recordCommunication(comm) → (no status change)
```

### SCA Commands

```java
// Creation
StrongCustomerAuthentication.notRequired() → NOT_REQUIRED
StrongCustomerAuthentication.issueChallenge(...) → CHALLENGE_ISSUED

// Lifecycle
sca.markAuthenticating() → CUSTOMER_AUTHENTICATING
sca.markSucceeded() → SUCCEEDED
sca.markFailed() → FAILED
sca.markExpired() → EXPIRED
```

---

## 📖 Key Documents

### Must Read (In Order)

1. **DOMAIN_MODEL_FINAL.md** ⭐
   - Complete overview of final domain
   - All methods explained
   - Example adapter usage
   - Testing guide

2. **PSEUDO_CODE_LAYERED.md** 💻
   - Complete code examples
   - Shows exactly how adapters use domain
   - All four layers

3. **LAYERED_ARCHITECTURE.md** 🏛️
   - Why layers matter
   - What each layer does
   - State management

4. **STATE_DIAGRAMS.md** 📊
   - Visual state machines
   - Transition rules
   - Complete flow examples

---

## 💡 Key Principles

### Domain is DUMB (Good!)

```
Domain says: "I can transition from PENDING to AUTHORIZED if you give me PaymentMethod and PSP reference"

Application says: "Adyen returned 'Authorised' code, that means success, here's the data"

Domain says: "OK, done. New state: AUTHORIZED"
```

### Adapters are SMART

```
Adapter receives: Adyen response with code "ChallengeShopper"
Adapter maps: "ChallengeShopper" → CanonicalPspResult.SCA_REQUIRED
Adapter extracts: challengeUrl, challengeId, expiresAt from Adyen structure
Adapter creates: StrongCustomerAuthentication.issueChallenge(...)
Adapter calls: authorization.requireSca(sca)
Domain executes: PENDING → REQUIRES_ACTION
```

---

## ✨ Benefits of This Design

1. **Testable**
   - Domain tests: No mocks, pure business logic
   - Adapter tests: Mock HTTP, test interpretation
   - Service tests: Mock adapters, test orchestration

2. **PSP-Independent**
   - Add Stripe: Just new adapter
   - Domain unchanged
   - Tests unchanged

3. **Clear Responsibilities**
   - Domain: State transitions
   - Adapter: Interpretation
   - Service: Orchestration
   - Infrastructure: HTTP

4. **Maintainable**
   - Small, focused classes
   - Clear boundaries
   - Easy to understand

---

## 🧪 Example Test

```java
@Test
void shouldRequireScaFromPendingState() {
    // Given - Pure domain objects
    Authorization auth = Authorization.create("auth_123", "ORDER-456", expires)
        .markPending();
    
    StrongCustomerAuthentication sca = StrongCustomerAuthentication.issueChallenge(
        ScaMethod.THREE_DS_V2,
        "https://3ds.bank.com/challenge",
        "challenge_123",
        Instant.now().plus(15, ChronoUnit.MINUTES)
    );
    
    // When - Pure domain method
    auth = auth.requireSca(sca);
    
    // Then - Simple assertions
    assertEquals(AuthorizationStatus.REQUIRES_ACTION, auth.getStatus());
    assertTrue(auth.getSca().isPresent());
    assertEquals(ScaStatus.CHALLENGE_ISSUED, auth.getSca().get().getStatus());
}
```

No mocks! No infrastructure! Just pure business logic! ✨

---

## 🎓 What We Learned

### Problem
- Domain was interpreting PSP responses
- Hard to add new PSPs
- Domain knew about Adyen, Stripe specifics

### Solution  
- Domain provides pure state transitions
- Adapters interpret PSP responses
- CanonicalPspResult bridges PSP and domain

### Result
- Clean, testable domain
- Easy to add PSPs
- Clear separation of concerns

---

## 🚦 Next Steps

**You are here:** ✅ Domain is ready

**Next:** Create adapters (Application layer)
- Map PSP codes to CanonicalPspResult
- Extract PSP-specific data
- Call domain methods

**Then:** Create services (Orchestration)
- Coordinate authorization flow
- Handle SCA lifecycle
- Schedule tasks

**Finally:** Create infrastructure
- HTTP clients
- Request/response mappers
- Webhook handlers

---

The domain foundation is solid! Time to build the adapters! 🏗️
