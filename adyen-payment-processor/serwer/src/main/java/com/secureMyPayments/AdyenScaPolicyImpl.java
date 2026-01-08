package com.secureMyPayments;

import com.secureMyPayments.domain.authorization.Authorization;

public class AdyenScaPolicyImpl implements AdyenScaPolicy {


    @Override
    public boolean doesAuthNeedSca(Authorization authorization) {

        if (authorization.getAuthorizedMoney().amount() > 50) {
            return true;
        }

        // if given user already created many authorizations in some window time
        // like one user created max 2 auths in 5 mins


        // is user secure/trustworthy?

        return false;
    }
}
