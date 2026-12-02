package com.saaserp.erp.config;

import com.saaserp.erp.platform.billing.application.HostedPaymentProvider;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.*;
import java.util.Collections;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.filter.OncePerRequestFilter;

/** Applied only by the exact POST callback security chain; never a company-host bypass. */
final class PayHereCallbackBoundary extends OncePerRequestFilter {
    private final ObjectProvider<HostedPaymentProvider> providers;
    PayHereCallbackBoundary(ObjectProvider<HostedPaymentProvider> providers) { this.providers=providers; }
    @Override protected void doFilterInternal(HttpServletRequest request,HttpServletResponse response,
            FilterChain chain) throws IOException,ServletException {
        var provider=providers.getIfAvailable();
        if(provider==null) { error(response,404);return; }
        var uri=provider.notificationUri();
        var hosts=Collections.list(request.getHeaders("Host"));
        var origins=Collections.list(request.getHeaders("Origin"));
        String origin="https://"+uri.getRawAuthority();
        if(!request.isSecure() || hosts.size()!=1 || !uri.getRawAuthority().equals(hosts.getFirst())
                || origins.size()>1 || (!origins.isEmpty() && !origin.equals(origins.getFirst()))) {
            error(response,403);return;
        }
        if(request.getQueryString()!=null || request.getHeader("Cookie")!=null
                || request.getHeader("Authorization")!=null) { error(response,400);return; }
        var types=Collections.list(request.getHeaders("Content-Type"));
        if(types.size()!=1 || !types.getFirst().matches(
                "(?i)application/x-www-form-urlencoded(?:;\\s*charset=UTF-8)?")) { error(response,415);return; }
        var lengths=Collections.list(request.getHeaders("Content-Length"));
        if(lengths.size()>1 || (!lengths.isEmpty() && request.getHeader("Transfer-Encoding")!=null)) {
            error(response,400);return;
        }
        if(!lengths.isEmpty()) {
            try {
                long length=Long.parseLong(lengths.getFirst());
                if(length<0) { error(response,400);return; }
                if(length>HostedPaymentProvider.MAX_CALLBACK_BYTES) { error(response,413);return; }
            } catch(NumberFormatException invalid) { error(response,400);return; }
        }
        byte[] body=request.getInputStream().readNBytes(HostedPaymentProvider.MAX_CALLBACK_BYTES+1);
        if(body.length>HostedPaymentProvider.MAX_CALLBACK_BYTES) { error(response,413);return; }
        chain.doFilter(new HttpServletRequestWrapper(request) {
            @Override public ServletInputStream getInputStream() {
                var input=new ByteArrayInputStream(body);
                return new ServletInputStream() {
                    @Override public int read() { return input.read(); }
                    @Override public boolean isFinished() { return input.available()==0; }
                    @Override public boolean isReady() { return true; }
                    @Override public void setReadListener(ReadListener listener) {
                        throw new IllegalStateException("Asynchronous callback reads are unsupported");
                    }
                };
            }
            @Override public int getContentLength() { return body.length; }
            @Override public long getContentLengthLong() { return body.length; }
        },response);
    }
    private static void error(HttpServletResponse response,int status) throws IOException {
        response.setStatus(status);response.setContentType("application/problem+json");
        response.getWriter().write("{\"status\":"+status+",\"code\":\"invalid_payment_callback\"}");
    }
}
