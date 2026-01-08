package com.secureMyPayments.domain.authorization;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * PSPCommunication - Single Interaction with Payment Service Provider
 * 
 * Represents ONE technical interaction with PSP:
 * - One HTTP request sent
 * - One HTTP response received (or network failure)
 * - Complete audit trail for debugging
 * 
 * CommunicationStatus Flow:
 * 1. CREATED → Initial state before sending
 * 2. SENT → Request sent to PSP, waiting for response
 * 3. RECEIVED → Response received from PSP (could be success, decline, or requires action)
 * 4. FAILED → Infrastructure failure (network timeout, connection error) - RETRYABLE
 * 5. ERROR → Business/payload error (invalid data, malformed request) - NOT retryable
 * 
 * The Authorization aggregate uses this communication to derive its own status:
 * - PSPCommunication.status = SENT → Authorization.status = PENDING
 * - PSPCommunication.status = RECEIVED + pspResultCode = "Authorised" → Authorization.status = AUTHORIZED
 * - PSPCommunication.status = RECEIVED + pspResultCode = "Refused" → Authorization.status = DECLINED
 * - PSPCommunication.status = RECEIVED + pspResultCode = "ChallengeShopper" → Authorization.status = REQUIRES_ACTION
 * - PSPCommunication.status = FAILED → Authorization.status = FAILED (retryable)
 * - PSPCommunication.status = ERROR → Authorization.status = FAILED (not retryable)
 */
public class PSPCommunication {
    
    private final String communicationId;
    private final CommunicationType type;
    private final CommunicationStatus status;
    private final Instant timestamp;
    
    // HTTP details
    private final Integer httpStatus;
    private final Long durationMs;
    
    // PSP response details
    private final String pspResultCode;        // e.g., "Authorised", "Refused", "ChallengeShopper"
    private final String pspErrorCode;         // e.g., "INSUFFICIENT_FUNDS", "3DS_CANCELED"
    private final String pspErrorMessage;      // Human-readable error
    private final String pspTransactionId;     // PSP's reference for this authorization
    
    // Raw data for debugging (optional - can be stored separately)
    private final String rawRequest;
    private final String rawResponse;
    
    private PSPCommunication(
            String communicationId,
            CommunicationType type,
            CommunicationStatus status,
            Instant timestamp,
            Integer httpStatus,
            Long durationMs,
            String pspResultCode,
            String pspErrorCode,
            String pspErrorMessage,
            String pspTransactionId,
            String rawRequest,
            String rawResponse) {
        this.communicationId = Objects.requireNonNull(communicationId, "Communication ID cannot be null");
        this.type = Objects.requireNonNull(type, "Communication type cannot be null");
        this.status = Objects.requireNonNull(status, "Communication status cannot be null");
        this.timestamp = Objects.requireNonNull(timestamp, "Timestamp cannot be null");
        this.httpStatus = httpStatus;
        this.durationMs = durationMs;
        this.pspResultCode = pspResultCode;
        this.pspErrorCode = pspErrorCode;
        this.pspErrorMessage = pspErrorMessage;
        this.pspTransactionId = pspTransactionId;
        this.rawRequest = rawRequest;
        this.rawResponse = rawResponse;
    }
    
    // ========================
    // Factory Methods
    // ========================
    
    /**
     * Create communication in CREATED state (before sending)
     */
    public static PSPCommunication created(
            String communicationId,
            CommunicationType type,
            String rawRequest) {
        return new PSPCommunication(
            communicationId,
            type,
            CommunicationStatus.CREATED,
            Instant.now(),
            null, // no HTTP yet
            null, // no duration yet
            null, // no PSP result yet
            null, // no error
            null, // no error message
            null, // no transaction ID yet
            rawRequest,
            null // no response yet
        );
    }
    
    /**
     * Mark as SENT (request sent to PSP, awaiting response)
     */
    public PSPCommunication markSent() {
        return new PSPCommunication(
            this.communicationId,
            this.type,
            CommunicationStatus.SENT,
            this.timestamp,
            this.httpStatus,
            this.durationMs,
            this.pspResultCode,
            this.pspErrorCode,
            this.pspErrorMessage,
            this.pspTransactionId,
            this.rawRequest,
            this.rawResponse
        );
    }
    
    /**
     * Mark as RECEIVED with successful response
     * 
     * Use when PSP returns 200 OK with result code
     * Result code determines authorization outcome:
     * - "Authorised" → success
     * - "Refused" → declined
     * - "ChallengeShopper" → requires SCA
     */
    public static PSPCommunication received(
            String communicationId,
            CommunicationType type,
            int httpStatus,
            String pspResultCode,
            String pspTransactionId,
            String rawRequest,
            String rawResponse,
            long durationMs) {
        return new PSPCommunication(
            communicationId,
            type,
            CommunicationStatus.RECEIVED,
            Instant.now(),
            httpStatus,
            durationMs,
            pspResultCode,
            null, // no error for successful receipt
            null, // no error message
            pspTransactionId,
            rawRequest,
            rawResponse
        );
    }
    
    /**
     * Mark as RECEIVED with error details
     * 
     * Use when PSP returns 200 OK but with error result
     * (e.g., Adyen returns 200 but resultCode = "Error")
     */
    public static PSPCommunication receivedWithError(
            String communicationId,
            CommunicationType type,
            int httpStatus,
            String pspResultCode,
            String pspErrorCode,
            String pspErrorMessage,
            String rawRequest,
            String rawResponse,
            long durationMs) {
        return new PSPCommunication(
            communicationId,
            type,
            CommunicationStatus.RECEIVED,
            Instant.now(),
            httpStatus,
            durationMs,
            pspResultCode,
            pspErrorCode,
            pspErrorMessage,
            null, // no transaction ID on error
            rawRequest,
            rawResponse
        );
    }
    
    /**
     * Mark as FAILED (network/infrastructure error)
     * 
     * Use for:
     * - Connection timeout
     * - Network unreachable
     * - DNS failure
     * - Socket errors
     * 
     * These are RETRYABLE errors
     */
    public static PSPCommunication failed(
            String communicationId,
            CommunicationType type,
            String errorMessage,
            String rawRequest,
            long durationMs) {
        return new PSPCommunication(
            communicationId,
            type,
            CommunicationStatus.FAILED,
            Instant.now(),
            null, // no HTTP status
            durationMs,
            null, // no PSP result
            "NETWORK_ERROR",
            errorMessage,
            null, // no transaction ID
            rawRequest,
            null // no response received
        );
    }
    
    /**
     * Mark as ERROR (business/payload error)
     * 
     * Use for:
     * - Invalid request format
     * - Missing required fields
     * - Invalid values
     * - HTTP 4xx errors
     * 
     * These are NOT retryable without fixing the request
     */
    public static PSPCommunication error(
            String communicationId,
            CommunicationType type,
            int httpStatus,
            String pspErrorCode,
            String pspErrorMessage,
            String rawRequest,
            String rawResponse,
            long durationMs) {
        return new PSPCommunication(
            communicationId,
            type,
            CommunicationStatus.ERROR,
            Instant.now(),
            httpStatus,
            durationMs,
            null, // no result code on error
            pspErrorCode,
            pspErrorMessage,
            null, // no transaction ID
            rawRequest,
            rawResponse
        );
    }
    
    // ========================
    // Query Methods
    // ========================
    
    public boolean wasSuccessful() {
        return status == CommunicationStatus.RECEIVED && 
               pspErrorCode == null;
    }
    
    public boolean wasNetworkError() {
        return status == CommunicationStatus.FAILED;
    }
    
    public boolean wasPayloadError() {
        return status == CommunicationStatus.ERROR;
    }
    
    public boolean isRetryable() {
        return status == CommunicationStatus.FAILED; // network errors are retryable
    }
    
    public boolean requiresAction() {
        // Check if PSP result indicates customer action needed
        return status == CommunicationStatus.RECEIVED &&
               (isScaRequiredResult(pspResultCode));
    }
    
    private boolean isScaRequiredResult(String result) {
        if (result == null) return false;
        return "ChallengeShopper".equalsIgnoreCase(result) ||
               "RedirectShopper".equalsIgnoreCase(result) ||
               "IdentifyShopper".equalsIgnoreCase(result) ||
               "requires_action".equalsIgnoreCase(result);
    }
    
    // ========================
    // Getters
    // ========================
    
    public String getCommunicationId() {
        return communicationId;
    }
    
    public CommunicationType getType() {
        return type;
    }
    
    public CommunicationStatus getStatus() {
        return status;
    }
    
    public Instant getTimestamp() {
        return timestamp;
    }
    
    public Optional<Integer> getHttpStatus() {
        return Optional.ofNullable(httpStatus);
    }
    
    public Optional<Long> getDurationMs() {
        return Optional.ofNullable(durationMs);
    }
    
    public Optional<String> getPspResultCode() {
        return Optional.ofNullable(pspResultCode);
    }
    
    public Optional<String> getPspErrorCode() {
        return Optional.ofNullable(pspErrorCode);
    }
    
    public Optional<String> getPspErrorMessage() {
        return Optional.ofNullable(pspErrorMessage);
    }
    
    public Optional<String> getPspTransactionId() {
        return Optional.ofNullable(pspTransactionId);
    }
    
    public Optional<String> getRawRequest() {
        return Optional.ofNullable(rawRequest);
    }
    
    public Optional<String> getRawResponse() {
        return Optional.ofNullable(rawResponse);
    }
    
    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        PSPCommunication that = (PSPCommunication) o;
        return Objects.equals(communicationId, that.communicationId);
    }
    
    @Override
    public int hashCode() {
        return Objects.hash(communicationId);
    }
    
    @Override
    public String toString() {
        return "PSPCommunication{" +
               "id='" + communicationId + '\'' +
               ", type=" + type +
               ", status=" + status +
               ", httpStatus=" + httpStatus +
               ", pspResult='" + pspResultCode + '\'' +
               ", pspError='" + pspErrorCode + '\'' +
               ", duration=" + durationMs + "ms" +
               '}';
    }
}
