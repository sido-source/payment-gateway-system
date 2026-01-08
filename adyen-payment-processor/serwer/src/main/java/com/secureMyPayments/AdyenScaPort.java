package com.secureMyPayments;

import com.secureMyPayments.domain.authorization.Authorization;

public interface AdyenScaPort {

    // do we send user or full authorization object to adyen to get SCA ?
    AdyenScaResult sendUserToAdyenForSca(Authorization authorization);
}
