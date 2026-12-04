package com.saaserp.erp.platform.billing.infrastructure.payhere;

import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class MerchantResponseValueTest {
    @Test void responseOwnsItsBytesAndNeverPrintsCustomerData() {
        byte[] body = new byte[]{1,2,3};
        var response = new PayHereMerchantClient.Response(200,body);
        var equal = new PayHereMerchantClient.Response(200,body.clone());
        body[0] = 9; response.body()[0] = 9;
        assertThat(response).isEqualTo(equal).hasSameHashCodeAs(equal);
        assertThat(response).isNotEqualTo(new PayHereMerchantClient.Response(401,new byte[]{1,2,3}));
        assertThat(response).isNotEqualTo(new PayHereMerchantClient.Response(200,new byte[]{9}));
        assertThat(response.toString()).isEqualTo("MerchantResponse[REDACTED]");
        assertThat(response.equals("unrelated")).isFalse();
        var empty = new PayHereMerchantClient.Response(200,null);
        assertThat(empty.body()).isNull();
        assertThat(empty).isEqualTo(new PayHereMerchantClient.Response(200,null));
        assertThat(empty.hashCode()).isEqualTo(new PayHereMerchantClient.Response(200,null).hashCode());
    }
}
