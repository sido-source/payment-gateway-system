# Authorization Domain - Complete Flow Model

## Overview

This model implements authorization as a **status derivation** system where:
- **PSPCommunication** captures technical PSP interactions
- **Authorization** derives its business status from PSPCommunication results
- **PaymentMethod** is captured when authorization succeeds

## Core Principle

```
PSPCommunication.status + PSP result codes → Authorization.status
```

Authorization status is **DERIVED**, not manually set!

## Complete Flow

### 1. Initial Authorization

```java
// Create authorization
Authorization auth = Authorization.create(
    "auth_123",
    "ORDER-456",
    Instant.now().plus(30, ChronoUnit.MINUTES)
);
// Status: CREATED
```

### 2. Send to PSP

```java
// Create communication (not sent yet)
PSPCommunication comm = PSPCommunication.created(
    "comm_001",
    CommunicationType.AUTHORIZATION_REQUEST,
    rawRequest
);

// Mark as sent
comm = comm.markSent();

// Record communication → Authorization derives PENDING status
PaymentMethod card = ...;
auth = auth.recordCommunication(comm, card);
// Status: PENDING (derived from PSPCommunication.SENT)
```

### 3. Receive PSP Response

#### Success Case

```java
PSPCommunication response = PSPCommunication.received(
    "comm_002",
    CommunicationType.AUTHORIZATION_REQUEST,
    200,                // HTTP 200
    "Authorised",       // PSP says success!
    "PSP-TXN-001",      // PSP transaction ID
    rawRequest,
    rawResponse,
    1200L               // 1.2 seconds
);

auth = auth.recordCommunication(response, card);
// Status: AUTHORIZED (derived from PSPResultCode="Authorised")
// PaymentMethod: card (saved as successful payment method)
// PSP Reference: "PSP-TXN-001"
```

#### SCA Required Case

```java
PSPCommunication response = PSPCommunication.received(
    "comm_003",
    CommunicationType.AUTHORIZATION_REQUEST,
    200,
    "ChallengeShopper", // PSP requires 3DS!
    "3DS-CHALLENGE-ID",
    rawRequest,
    rawResponse,
    1500L
);

auth = auth.recordCommunication(response, card);
// Status: REQUIRES_ACTION (derived from PSPResultCode="ChallengeShopper")
// SCA: StrongCustomerAuthentication with challenge URL

// Get challenge URL
String challengeUrl = auth.getSca()
    .flatMap(sca -> sca.getChallengeUrl())
    .orElseThrow();
// Redirect customer to challengeUrl
```

#### Decline Case

```java
PSPCommunication response = PSPCommunication.receivedWithError(
    "comm_004",
    CommunicationType.AUTHORIZATION_REQUEST,
    200,
    "Refused",          // PSP declined
    "INSUFFICIENT_FUNDS",
    "Insufficient funds on card",
    rawRequest,
    rawResponse,
    1100L
);

auth = auth.recordCommunication(response, card);
// Status: DECLINED (derived from PSPResultCode="Refused")
// Failure: AuthorizationFailure with category BUSINESS_DECLINE
```

#### Network Failure Case

```java
PSPCommunication failure = PSPCommunication.failed(
    "comm_005",
    CommunicationType.AUTHORIZATION_REQUEST,
    "Connection timeout after 30 seconds",
    rawRequest,
    30000L
);

auth = auth.recordCommunication(failure, card);
// Status: FAILED (derived from CommunicationStatus.FAILED)
// Failure: AuthorizationFailure with category NETWORK_ERROR
// Retryable: true
```

#### Payload Error Case

```java
PSPCommunication error = PSPCommunication.error(
    "comm_006",
    CommunicationType.AUTHORIZATION_REQUEST,
    400,                // HTTP 400
    "INVALID_REQUEST",
    "Amount must be a number",
    rawRequest,
    rawResponse,
    100L
);

auth = auth.recordCommunication(error, card);
// Status: FAILED (derived from CommunicationStatus.ERROR)
// Failure: AuthorizationFailure with category INVALID_DATA
// Retryable: false
```

## Status Derivation Rules

### PSPCommunication.status → Authorization.status

| Communication Status | PSP Result Code | Authorization Status | Notes |
|---------------------|-----------------|---------------------|-------|
| `SENT` | - | `PENDING` | Waiting for PSP response |
| `RECEIVED` | `"Authorised"` | `AUTHORIZED` | Success! |
| `RECEIVED` | `"ChallengeShopper"` | `REQUIRES_ACTION` | 3DS needed |
| `RECEIVED` | `"Refused"` | `DECLINED` | Bank declined |
| `RECEIVED` | (no result) | `FAILED` | Ambiguous response |
| `FAILED` | - | `FAILED` | Network error (retryable) |
| `ERROR` | - | `FAILED` | Payload error (not retryable) |

## Complete SCA/3DS Flow

```java
// 1. Initial authorization
Authorization auth = Authorization.create(...);

// 2. Send to PSP
PSPCommunication comm1 = PSPCommunication.created(...).markSent();
auth = auth.recordCommunication(comm1, card);
// Status: PENDING

// 3. PSP requires SCA
PSPCommunication scaRequired = PSPCommunication.received(
    ..., "ChallengeShopper", ...
);
auth = auth.recordCommunication(scaRequired, card);
// Status: REQUIRES_ACTION

// 4. Customer redirected to 3DS page
auth = auth.markScaInProgress();
// SCA Status: IN_PROGRESS

// 5. Customer completes 3DS (webhook/polling detects completion)

// 6. Send final authorization
PSPCommunication comm2 = PSPCommunication.created(...).markSent();
auth = auth.recordCommunication(comm2, card);
// Status: PENDING (again, waiting for final result)

// 7. Final authorization result
PSPCommunication finalResult = PSPCommunication.received(
    ..., "Authorised", "PSP-TXN-001", ...
);
auth = auth.recordCommunication(finalResult, card);
// Status: AUTHORIZED
// PaymentMethod: card (captured)
```

## Key Components

### Authorization
```java
- authorizationId: String
- merchantReference: String
- status: AuthorizationStatus (CREATED, PENDING, REQUIRES_ACTION, AUTHORIZED, DECLINED, FAILED, EXPIRED, CANCELED)
- paymentMethod: PaymentMethod (null until AUTHORIZED)
- sca: StrongCustomerAuthentication (null if not needed)
- failure: AuthorizationFailure (null if successful)
- pspReference: String (null until AUTHORIZED)
- communications: List<PSPCommunication> (complete audit trail)
- createdAt, updatedAt, expiresAt: Instant
```

### PSPCommunication
```java
- communicationId: String
- type: CommunicationType
- status: CommunicationStatus (CREATED, SENT, RECEIVED, FAILED, ERROR)
- timestamp: Instant
- httpStatus: Integer
- durationMs: Long
- pspResultCode: String ("Authorised", "Refused", "ChallengeShopper", etc.)
- pspErrorCode: String ("INSUFFICIENT_FUNDS", "NETWORK_ERROR", etc.)
- pspErrorMessage: String
- pspTransactionId: String
- rawRequest, rawResponse: String
```

### CommunicationStatus
```
CREATED  → Not yet sent
SENT     → Request sent, waiting for response
RECEIVED → Response received (could be success, decline, or requires action)
FAILED   → Infrastructure failure (network, timeout) - RETRYABLE
ERROR    → Business/payload error (invalid data) - NOT retryable
```

### AuthorizationFailure
```java
- category: FailureCategory (BUSINESS_DECLINE, NETWORK_ERROR, PSP_ERROR, TIMEOUT, SCA_FAILED, INVALID_DATA, EXPIRED, CANCELED)
- reason: String (technical details for developers)
- userMessage: String (friendly message for customers)
- pspErrorCode: String
- retryable: boolean
```

## Error Visibility

**Business View (Merchants/UI):**
```java
authorization.getStatus();  // FAILED or DECLINED
authorization.isAuthorized(); // false
```

**Developer View (Logging/Debugging):**
```java
AuthorizationFailure failure = authorization.getFailure().get();
failure.getCategory();      // NETWORK_ERROR
failure.getReason();        // "Connection timeout after 30 seconds"
failure.getPspErrorCode();  // "TIMEOUT"
failure.isRetryable();      // true
```

**User-Facing:**
```java
failure.getUserMessage();   // "Unable to process payment due to a network error. Please try again."
```

**Technical Audit:**
```java
PSPCommunication lastComm = authorization.getLastCommunication().get();
lastComm.getStatus();          // FAILED
lastComm.getHttpStatus();      // empty (network error)
lastComm.getDurationMs();      // 30000ms
lastComm.getRawRequest();      // full JSON request
```

## PaymentMethod Capture

The **successful PaymentMethod** is captured when authorization succeeds:

```java
if (authorization.isAuthorized()) {
    PaymentMethod successfulMethod = authorization.getPaymentMethod().get();
    
    // Use for future transactions
    String cardType = successfulMethod.type();     // "CARD"
    String cardBrand = successfulMethod.subType(); // "VI" (Visa)
    String country = successfulMethod.country();   // "PL"
    
    // Store for repeat payments
    saveForFutureUse(successfulMethod);
}
```

## Benefits of This Model

1. **Clear Flow**: PSPCommunication drives Authorization status
2. **Auditability**: Complete communication history
3. **Error Transparency**: Business status + technical details
4. **PaymentMethod Capture**: Only successful method is saved
5. **Retry Logic**: CommunicationStatus.FAILED vs ERROR indicates retryability
6. **Industry Aligned**: Matches Stripe, Adyen, Braintree patterns

## See Also

- `CompleteAuthorizationFlowExamples.java` - Working examples
- `PSPCommunication.java` - Technical audit log
- `AuthorizationFailure.java` - Error details
- `StrongCustomerAuthentication.java` - SCA/3DS handling
