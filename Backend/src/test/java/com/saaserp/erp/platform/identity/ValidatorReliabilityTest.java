package com.saaserp.erp.platform.identity;

import com.saaserp.erp.platform.identity.domain.AccountIdentity;
import com.saaserp.erp.platform.identity.infrastructure.HostPolicy;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class ValidatorReliabilityTest {
    private static final String EMAIL = "[a-z0-9.!#$%&'*+/=?^_`{|}~-]{1,64}@[a-z0-9](?:[a-z0-9-]*[a-z0-9])?(?:\\.[a-z0-9](?:[a-z0-9-]*[a-z0-9])?)+";
    private boolean oldEmail(String input) {
        String s = input.strip().toLowerCase(java.util.Locale.ROOT);
        return s.length() <= 254 && !s.startsWith(".") && !s.contains("..") && !s.contains(".@") && s.matches(EMAIL);
    }
    @Test void accountGrammarMatchesOriginal() {
        var random = new java.util.Random(14);
        for (int n = 0; n < 10000; n++) {
            var s = new StringBuilder();
            for (int i = random.nextInt(50); i > 0; i--) s.append("ab12@.-_+ é".charAt(random.nextInt(11)));
            String value = s.toString();
            if (oldEmail(value)) assertThat(new AccountIdentity(value).value()).isEqualTo(value.strip().toLowerCase(java.util.Locale.ROOT));
            else assertThatIllegalArgumentException().isThrownBy(() -> new AccountIdentity(value));
        }
        for (String s : new String[]{" A+B@Example.COM ","a@b--c.d","a@"+"a.".repeat(125)+"aa","a@"+"a.".repeat(125)+"aaa","a".repeat(64)+"@a.b","a".repeat(65)+"@a.b"}) {
            if(oldEmail(s)) assertThatCode(()->new AccountIdentity(s)).doesNotThrowAnyException();
            else assertThatIllegalArgumentException().isThrownBy(()->new AccountIdentity(s));
        }
    }
    @Test void hostnameGrammarMatchesOriginalAndLongHostsDoNotOverflow() {
        var random = new java.util.Random(15);
        for (int n = 0; n < 3000; n++) {
            var s = new StringBuilder();
            for(int i=random.nextInt(24);i>0;i--) s.append("ab19.-".charAt(random.nextInt(6)));
            String host=s.toString(), origin="https://"+host;
            java.net.URI uri;
            try { uri=java.net.URI.create(origin); }
            catch (IllegalArgumentException invalid) {
                assertThatIllegalArgumentException().isThrownBy(()->new HostPolicy(origin));
                continue;
            }
            boolean expected=uri.getHost()!=null && uri.getPort()==-1 && uri.getRawUserInfo()==null && uri.getRawQuery()==null && uri.getRawFragment()==null && uri.getRawPath().isEmpty() && origin.equals("https://"+uri.getHost()) && host.matches("[a-z0-9]+(?:[.-][a-z0-9]+)*");
            if(expected) assertThatCode(()->new HostPolicy(origin)).doesNotThrowAnyException();
            else assertThatIllegalArgumentException().isThrownBy(()->new HostPolicy(origin));
        }
        assertThatCode(()->new HostPolicy("https://"+"a.".repeat(12000)+"a")).doesNotThrowAnyException();
        for(String invalid:new String[]{"http://a.test","https://A.test","https://a.test/","https://a.test:443","https://user@a.test","https://a.test?q=x","https://a.test#x"})
            assertThatIllegalArgumentException().isThrownBy(()->new HostPolicy(invalid));
    }
}
