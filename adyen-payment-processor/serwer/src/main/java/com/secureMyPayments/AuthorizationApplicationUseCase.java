package com.secureMyPayments;

import com.secureMyPayments.domain.authorization.Authorization;
import com.secureMyPayments.domain.paymentProfile.PaymentMethod;
import com.secureMyPayments.domain.psp.PspType;

import java.time.Instant;

public class AuthorizationApplicationUseCase {
    AdyenScaPolicy scaPolicy; // or maybe ScaService with Adyenpolicy, AdyenResponseTranslator, AuthRepo?
    AdyenScaPort adyenScaPort;

    public void authorize() {
        // create Authorization object - mock
        Authorization authorization = mockAuthorization();

        boolean doesAuthNeedSca = scaPolicy.doesAuthNeedSca(authorization);

        AdyenScaResult adyenScaResult;
        if (doesAuthNeedSca) {
            // perform / create a SCA
            adyenScaResult = adyenScaPort.sendUserToAdyenForSca(authorization);

            if (!adyenScaResult.isSuccess) throw new RuntimeException("3ds failed");

        }

        paymentGateway/adyenAuthorizationPort
    }


    private Authorization mockAuthorization() {
        PaymentMethod visaDebitCard = new PaymentMethod() {
            @Override
            public boolean isInstant() {
                return false;
            }

            @Override
            public PspType supportedBy() {
                return PspType.ADYEN;
            }

            @Override
            public String subType() {
                return "VI";
            }

            @Override
            public String typeOfMethod() {
                return "CARD";
            }
        };

        return Authorization.create(
                "auth-id-1",
                "adyen-pl-web",
                Instant.now().plusMillis(10*1000*60),
                visaDebitCard
        );
    }
}
