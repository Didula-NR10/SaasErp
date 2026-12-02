package com.saaserp.erp.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "app.billing.simulator.enabled", havingValue = "true")
@EnableScheduling
public class BillingSimulatorConfiguration { }
