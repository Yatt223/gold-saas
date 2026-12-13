package com.goldsaas.gold_saas.transfer;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

final class TransferRules {
    private TransferRules() {}

    /** États dans lesquels le bureau destinataire voit le transfert. */
    static final Set<TransferStatus> DESTINATION_VISIBLE = Collections.unmodifiableSet(EnumSet.of(
            TransferStatus.TRANSMITTED, TransferStatus.IN_CONTROL, TransferStatus.READY_TO_PAY,
            TransferStatus.PARTIALLY_PAID, TransferStatus.COMPLETED, TransferStatus.BLOCKED_COMPLIANCE));

    /** États dans lesquels un blocage de conformité est possible. */
    static final Set<TransferStatus> HOLDABLE = Collections.unmodifiableSet(EnumSet.of(
            TransferStatus.TRANSMITTED, TransferStatus.IN_CONTROL, TransferStatus.READY_TO_PAY,
            TransferStatus.PARTIALLY_PAID));
}