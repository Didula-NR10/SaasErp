package com.saaserp.erp.config;

import javax.sql.DataSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.boot.jpa.autoconfigure.EntityManagerFactoryDependsOnPostProcessor;

@Configuration(proxyBeanMethods = false)
public class SchemaCompatibilityConfig {
    @Bean
    static EntityManagerFactoryDependsOnPostProcessor compatibilityBeforeHibernate() {
        return new EntityManagerFactoryDependsOnPostProcessor("centralSchemaCompatibility");
    }

    @Bean
    Object centralSchemaCompatibility(DataSource source) {
        try {
            var jdbc = new JdbcTemplate(source);
            for (String schema : new String[]{"platform", "billing"}) {
                if (!Boolean.TRUE.equals(jdbc.queryForObject(
                        schema.equals("platform") ? "SELECT platform.runtime_schema_compatible(?)" : "SELECT billing.runtime_schema_compatible(?)", Boolean.class,
                        CentralMigrations.manifest(schema)))) throw new IllegalStateException();
            }
            return new Object();
        } catch (Exception failure) {
            throw new IllegalStateException("Central schema compatibility rejected");
        }
    }
}
