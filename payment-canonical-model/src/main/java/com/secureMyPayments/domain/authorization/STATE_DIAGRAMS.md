# State Transition Diagrams

## Complete State Relationships

### 1. CommunicationStatus (Infrastructure Layer)

```
┌─────────┐
│ CREATED │ (Communication initialized, not sent)
└────┬────┘
     │ httpClient.send()
     ▼
┌─────────┐
│  SENT   │ (HTTP request sent, waiting for response)
└────┬────┘
     │
     ├─── HTTP 200 response ─────► ┌──────────┐
     │                              │ RECEIVED │
     │                              └──────────┘
     │
     ├─── Connection timeout ─────► ┌────────┐
     │                              │ FAILED │ (Retryable)
     │                              └────────┘
     │
     └─── Validation error ───────► ┌────────┐
                                    │ ERROR  │ (Not retryable)
                                    └────────┘
```

**Changed by:** Infrastructure (HTTP client)
- `httpClient.send()` → SENT
- `response.receive()` → RECEIVED
- `timeout` → FAILED
- `validationError` → ERROR

---

### 2. ScaStatus (Application Layer - ScaService)

```
┌─────────────┐
│NOT_REQUIRED │ (No SCA needed)
└─────────────┘

         OR

┌─────────────────┐
│CHALLENGE_ISSUED │ (PSP requires 3DS)
└───────┬─────────┘
        │ Customer clicks 3DS link
        ▼
┌──────────────────────┐
│CUSTOMER_AUTHENTICATING│ (Customer on bank page)
└───────┬──────────────┘
        │
        ├─── PSP webhook: success ──► ┌───────────┐
        │                              │ SUCCEEDED │
        │                              └───────────┘
        │
        ├─── PSP webhook: failed ───► ┌────────┐
        │                              │ FAILED │
        │                              └────────┘
        │
        └─── 15 minutes pass ────────► ┌─────────┐
                                       │ EXPIRED │
                                       └─────────┘
```

**Changed by:** Application (ScaService)
- `scaService.issueChallenge()` → CHALLENGE_ISSUED (when PSP returns "ChallengeShopper")
- `scaService.customerStarted()` → CUSTOMER_AUTHENTICATING
- `scaService.handleWebhook(success)` → SUCCEEDED
- `scaService.handleWebhook(failed)` → FAILED
- `scaService.checkExpired()` → EXPIRED

---

### 3. AuthorizationStatus (Application Layer - AuthorizationService)

```
┌─────────┐
│ CREATED │ (Authorization intent created)
└────┬────┘
     │ authorizationService.sendToPsp()
     │ + CommunicationStatus = SENT
     ▼
┌─────────┐
│ PENDING │ (Sent to PSP, waiting for response)
└────┬────┘
     │ CommunicationStatus = RECEIVED
     │
     ├─── PSP: "Authorised" ────────────► ┌────────────┐
     │                                    │ AUTHORIZED │ (Terminal)
     │                                    └────────────┘
     │
     ├─── PSP: "ChallengeShopper" ──────► ┌────────────────┐
     │                                    │REQUIRES_ACTION │
     │                                    └───────┬────────┘
     │                                            │
     │         ┌──────────────────────────────────┘
     │         │ ScaStatus = SUCCEEDED
     │         │ authorizationService.continueAfterSca()
     │         ▼
     │    ┌─────────┐
     │    │ PENDING │ (Back to pending for final auth)
     │    └────┬────┘
     │         │
     │         └────► (loops back to RECEIVED handling)
     │
     ├─── PSP: "Refused" ───────────────► ┌──────────┐
     │                                    │ DECLINED │ (Terminal)
     │                                    └──────────┘
     │
     ├─── PSP: "Error" ─────────────────► ┌────────┐
     │                                    │ FAILED │ (Terminal)
     │                                    └────────┘
     │
     ├─── CommunicationStatus: FAILED ──► ┌────────┐
     │                                    │ FAILED │ (Terminal)
     │                                    └────────┘
     │
     └─── CommunicationStatus: ERROR ───► ┌────────┐
                                          │ FAILED │ (Terminal)
                                          └────────┘

From any non-terminal state:
     ├─── authorizationService.cancel() ──► ┌──────────┐
     │                                       │ CANCELED │ (Terminal)
     │                                       └──────────┘
     │
     └─── scaService.checkExpired() ───────► ┌─────────┐
                                              │ EXPIRED │ (Terminal)
                                              └─────────┘
```

**Changed by:** Application (AuthorizationService)
- `authorizationService.create()` → CREATED
- `authorizationService.sendToPsp()` + `CommunicationStatus.SENT` → PENDING
- `authorizationService.handleResult("Authorised")` → AUTHORIZED
- `authorizationService.handleResult("ChallengeShopper")` → REQUIRES_ACTION
- `authorizationService.handleResult("Refused")` → DECLINED
- `authorizationService.handleResult(FAILED)` → FAILED
- `authorizationService.cancel()` → CANCELED
- `scaService.checkExpired()` → EXPIRED

---

## State Dependencies Matrix

### How ScaStatus Affects AuthorizationStatus

| ScaStatus | AuthorizationStatus Changes | Who Does It |
|-----------|---------------------------|-------------|
| `NOT_REQUIRED` | (no effect) | - |
| `CHALLENGE_ISSUED` | PENDING → **REQUIRES_ACTION** | `AuthorizationService.handleResult()` |
| `CUSTOMER_AUTHENTICATING` | (stays REQUIRES_ACTION) | - |
| `SUCCEEDED` | REQUIRES_ACTION → **PENDING** | `AuthorizationService.continueAfterSca()` |
| `FAILED` | REQUIRES_ACTION → **FAILED** | `ScaService.handleScaResult()` |
| `EXPIRED` | REQUIRES_ACTION → **EXPIRED** | `ScaService.checkExpired()` |

### How CommunicationStatus Affects AuthorizationStatus

| CommunicationStatus | + PSP Code | AuthorizationStatus | Who Does It |
|-------------------|------------|-------------------|-------------|
| `SENT` | - | **PENDING** | `AuthorizationService.sendToPsp()` |
| `RECEIVED` | "Authorised" | **AUTHORIZED** | `AuthorizationService.handleResult()` |
| `RECEIVED` | "ChallengeShopper" | **REQUIRES_ACTION** | `AuthorizationService.handleResult()` |
| `RECEIVED` | "Refused" | **DECLINED** | `AuthorizationService.handleResult()` |
| `RECEIVED` | "Error" | **FAILED** | `AuthorizationService.handleResult()` |
| `FAILED` | - | **FAILED** | `AuthorizationService.handleResult()` |
| `ERROR` | - | **FAILED** | `AuthorizationService.handleResult()` |

---

## Complete Flow Example: Authorization with SCA

```
Timeline:
─────────────────────────────────────────────────────────────►

Step 1: Create Authorization
───────────────────────────
Authorization.status: CREATED
SCA: (none)
Communication: []

Step 2: Send to PSP
───────────────────────────
Infrastructure: PSPCommunication.status = SENT
Application: Authorization.status = PENDING
SCA: (none)
Communication: [SENT]

Step 3: PSP Requires SCA
───────────────────────────
Infrastructure: PSPCommunication.status = RECEIVED, code = "ChallengeShopper"
Application: 
  - Extracts SCA details
  - ScaService.issueChallenge() → SCA.status = CHALLENGE_ISSUED
  - Authorization.status = REQUIRES_ACTION
SCA.status: CHALLENGE_ISSUED
Communication: [SENT, RECEIVED(ChallengeShopper)]

Step 4: Customer Starts 3DS
───────────────────────────
Application: ScaService.customerStarted()
  - SCA.status = CUSTOMER_AUTHENTICATING
Authorization.status: REQUIRES_ACTION (unchanged)
SCA.status: CUSTOMER_AUTHENTICATING
Communication: [SENT, RECEIVED(ChallengeShopper)]

Step 5: Customer Completes 3DS
───────────────────────────
Infrastructure: Webhook received
Application: ScaService.handleWebhook(success)
  - SCA.status = SUCCEEDED
  - AuthorizationService.continueAfterSca()
  - Sends new request to PSP
Authorization.status: PENDING (back to pending!)
SCA.status: SUCCEEDED
Communication: [SENT, RECEIVED(ChallengeShopper), SENT]

Step 6: Final Authorization
───────────────────────────
Infrastructure: PSPCommunication.status = RECEIVED, code = "Authorised"
Application: AuthorizationService.handleResult()
  - Authorization.status = AUTHORIZED
  - PaymentMethod captured
Authorization.status: AUTHORIZED
SCA.status: SUCCEEDED
Communication: [SENT, RECEIVED(ChallengeShopper), SENT, RECEIVED(Authorised)]
```

---

## State Change Authority

### Infrastructure Can Change:
- ✅ `CommunicationStatus.SENT`
- ✅ `CommunicationStatus.RECEIVED`
- ✅ `CommunicationStatus.FAILED`
- ✅ `CommunicationStatus.ERROR`

### Application (ScaService) Can Change:
- ✅ `ScaStatus.CHALLENGE_ISSUED`
- ✅ `ScaStatus.CUSTOMER_AUTHENTICATING`
- ✅ `ScaStatus.SUCCEEDED`
- ✅ `ScaStatus.FAILED`
- ✅ `ScaStatus.EXPIRED`

### Application (AuthorizationService) Can Change:
- ✅ `AuthorizationStatus.CREATED`
- ✅ `AuthorizationStatus.PENDING`
- ✅ `AuthorizationStatus.REQUIRES_ACTION`
- ✅ `AuthorizationStatus.AUTHORIZED`
- ✅ `AuthorizationStatus.DECLINED`
- ✅ `AuthorizationStatus.FAILED`
- ✅ `AuthorizationStatus.EXPIRED`
- ✅ `AuthorizationStatus.CANCELED`

### Domain Can Change:
- ❌ **NOTHING!** Domain provides methods, application calls them

---

## Key Principles

1. **Infrastructure sets CommunicationStatus** based on HTTP results
2. **Application interprets** PSP codes and calls domain methods
3. **Domain enforces** state transition rules and invariants
4. **ScaStatus drives** REQUIRES_ACTION ↔ PENDING transitions
5. **CommunicationStatus + PSP codes drive** terminal states

This separation ensures:
- ✅ Domain stays pure (no PSP knowledge)
- ✅ Application handles interpretation
- ✅ Infrastructure handles communication
- ✅ Easy to add new PSPs (just new adapters!)
