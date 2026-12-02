package com.saaserp.erp.platform.billing;

import com.saaserp.erp.platform.billing.domain.BillingMoney;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class BillingMoneyTest {
    @Test
    void minorUnitsUseExactTwoDecimalLkrSemantics() {
        BillingMoney money = BillingMoney.fromMinorUnits(12345, "LKR");

        assertThat(money.amount()).isEqualByComparingTo(new BigDecimal("123.45"));
        assertThat(money.amount().scale()).isEqualTo(2);
        assertThat(money.currency()).isEqualTo("LKR");
    }

    @Test
    void zeroNegativeUnsupportedCurrencyAndUnrepresentableAmountsAreRejected() {
        assertThatIllegalArgumentException()
            .isThrownBy(() -> BillingMoney.fromMinorUnits(0, "LKR"));
        assertThatIllegalArgumentException()
            .isThrownBy(() -> BillingMoney.fromMinorUnits(-1, "LKR"));
        assertThatIllegalArgumentException()
            .isThrownBy(() -> BillingMoney.fromMinorUnits(100, "USD"));
        assertThatIllegalArgumentException()
            .isThrownBy(() -> BillingMoney.fromMinorUnits(
                BillingMoney.SCHEMA_MAX_MINOR_UNITS + 1, "LKR"));
    }

    @Test
    void excessFractionalScaleIsRejected() {
        assertThatIllegalArgumentException()
            .isThrownBy(() -> new BillingMoney(new BigDecimal("1.001"), "LKR"));
    }
}
