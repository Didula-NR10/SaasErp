package com.saaserp.erp.config;

import com.saaserp.erp.platform.billing.application.HostedPaymentProvider;
import com.saaserp.erp.platform.identity.application.ApiRequestQuota;
import com.saaserp.erp.platform.identity.infrastructure.ApiRequestQuotaFilter;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.NullSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.util.matcher.RequestMatcher;

@Configuration(proxyBeanMethods=false)
public class PayHereCallbackSecurityConfiguration {
    @Bean @Order(0)
    SecurityFilterChain payHereNotificationSecurity(HttpSecurity http,
            ObjectProvider<HostedPaymentProvider> providers,ApiRequestQuota quota) throws Exception {
        RequestMatcher exact=request->"POST".equals(request.getMethod())
            && HostedPaymentProvider.NOTIFY_PATH.equals(request.getRequestURI())
            && HostedPaymentProvider.NOTIFY_PATH.equals(request.getServletPath());
        http.securityMatcher(exact)
            .securityContext(c->c.securityContextRepository(new NullSecurityContextRepository()))
            .sessionManagement(s->s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .requestCache(c->c.disable())
            .csrf(c->c.ignoringRequestMatchers(exact))
            .cors(c->c.disable())
            .authorizeHttpRequests(a->a.anyRequest().permitAll())
            .addFilterBefore(new PayHereCallbackBoundary(providers),CsrfFilter.class)
            .addFilterAfter(new ApiRequestQuotaFilter(quota),PayHereCallbackBoundary.class);
        return http.build();
    }
}
