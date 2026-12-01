package com.saaserp.erp.platform.identity.application;

import java.time.LocalDate;

public interface PlatformAuthenticatorMetadataState {
    boolean accept(int blobNumber, LocalDate nextUpdate, String signatureDigest, String trustAnchorDigest);
}
