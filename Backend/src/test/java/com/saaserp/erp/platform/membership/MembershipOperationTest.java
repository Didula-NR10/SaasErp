package com.saaserp.erp.platform.membership;

import com.saaserp.erp.platform.membership.domain.MembershipOperation;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class MembershipOperationTest {
    @Test void onlySupportedStateTransitionsAreAccepted() {
        assertThat(MembershipOperation.SUSPEND.accepts("ACTIVE")).isTrue();
        assertThat(MembershipOperation.SUSPEND.accepts("SUSPENDED")).isFalse();
        assertThat(MembershipOperation.REACTIVATE.accepts("SUSPENDED")).isTrue();
        assertThat(MembershipOperation.REACTIVATE.accepts("REMOVED")).isFalse();
        assertThat(MembershipOperation.REMOVE.accepts("ACTIVE")).isTrue();
        assertThat(MembershipOperation.REMOVE.accepts("SUSPENDED")).isTrue();
        assertThat(MembershipOperation.REMOVE.accepts("REMOVED")).isFalse();
    }
}
