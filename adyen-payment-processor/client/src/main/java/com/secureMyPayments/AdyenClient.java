package com.secureMyPayments;

import com.secureMyPayments.domain.authorization.Authorization;

public class AdyenClient implements AdyenScaPort {

    @Override
    public AdyenScaResult sendUserToAdyenForSca(Authorization authorization) {
        return null;
    }
}
