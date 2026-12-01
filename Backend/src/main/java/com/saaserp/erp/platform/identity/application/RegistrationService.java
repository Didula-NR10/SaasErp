package com.saaserp.erp.platform.identity.application;

import com.saaserp.erp.platform.identity.domain.AccountIdentity;
import java.util.UUID;
import java.util.function.Function;

public final class RegistrationService {
    private final IdentityRepository identities;
    private final PasswordPolicy policy;
    private final Function<String, String> encode;
    private final FactorCryptography cryptography;
    public RegistrationService(IdentityRepository identities, PasswordPolicy policy, Function<String, String> encode,
            FactorCryptography cryptography) {
        this.identities = identities; this.policy = policy; this.encode = encode; this.cryptography = cryptography;
    }
    public void register(String email, String password, String hostname) {
        AccountIdentity identity = new AccountIdentity(email);
        policy.validate(password);
        String encodedPassword = encode.apply(password);
        String token = cryptography.randomToken();
        String tokenDigest = cryptography.digest(token);
        String delivery = cryptography.seal("delivery:" + hostname + ":EMAIL_VERIFY", token);
        identities.registerCustomer(UUID.randomUUID(), identity.value(), encodedPassword, hostname, tokenDigest, delivery);
    }
}
