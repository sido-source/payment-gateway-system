package com.secureMyPayments.domain.authorization;

public enum CommunicationStatus {
    CREATED,
    SENT,
    RECEIVED,
    FAILED,  // infra failure - technical error can be retried
    ERROR // business error - cant be retried, error in structure of payload
}
