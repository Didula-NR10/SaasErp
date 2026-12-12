package com.saaserp.erp;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication(excludeName = "org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration")
public class ErpApplication {

	public static void main(String[] args) {
		try {
            String mode = System.getenv("HICH_EXECUTION_MODE");
            if (mode == null || mode.isBlank() || args.length != 0) throw new IllegalArgumentException();
            switch (mode) {
                case "web" -> {
                    for (String key : System.getenv().keySet()) {
                        if (key.contains("MIGRATION") || key.contains("PROVISION") || key.equals("PGPASSWORD") || key.equals("REDIS_PASSWORD")
                                || key.contains("REDIS_CONTROL") || key.startsWith("HICH_REDIS_"))
                            throw new IllegalArgumentException();
                    }
                    SpringApplication.run(ErpApplication.class);
                }
                case "central-migrate" -> com.saaserp.erp.config.CentralMigrations.run(
                        System.getenv("MIGRATION_DATABASE"), System.getenv());
                case "provision" -> throw new IllegalStateException();
                default -> throw new IllegalArgumentException();
            }
        } catch (Exception failure) {
            System.err.println("Execution rejected or failed; privileged diagnostics suppressed");
            System.exit(1);
        }
	}

}
