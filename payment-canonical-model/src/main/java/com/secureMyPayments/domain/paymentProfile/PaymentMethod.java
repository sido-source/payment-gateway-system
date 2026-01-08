package com.secureMyPayments.domain.paymentProfile;

import com.secureMyPayments.domain.psp.PspType;

public interface PaymentMethod {

    boolean isInstant();
    PspType supportedBy();
    //String country();
    String subType(); // MX, VI, AMEX, nounce, code
    String typeOfMethod();  // Paypal, CARD, BLIK
}
