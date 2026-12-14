package com.saaserp.erp.platform.identity.application;

/** Server-owned publication truth; external headers never establish this mapping. */
@FunctionalInterface
public interface PublishedTenantHosts { boolean approved(String hostname); }
