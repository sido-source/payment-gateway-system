package com.secureMyPayments;

import com.secureMyPayments.domain.authorization.Authorization;

public interface AdyenScaPolicy {
    boolean doesAuthNeedSca(Authorization authorization);
}
