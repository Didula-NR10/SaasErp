package com.saaserp.erp.platform.tenancy.infrastructure;

import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CoreSqlSourceTest {
    @Test void controlSqlAndInstallerHaveBalancedPostgresQuoting()throws Exception {
        for(String file:new String[]{"src/main/resources/db/core-control/V2__independent_core_upgrades.sql","../infrastructure/postgres/21_configure_erp_core.sql","../infrastructure/postgres/erp_core_upgrade_capabilities.sql","../infrastructure/postgres/22_relocate_core_preparation_fence.sql","../infrastructure/postgres/23_stabilize_core_native_acceptance.sql","../infrastructure/postgres/24_qualify_core_pending_upgrade.sql","../infrastructure/postgres/tests/25_correct_core_acceptance_fixture.sql"}) {
            String text=Files.readString(Path.of(file),StandardCharsets.UTF_8).replaceAll("(?m)^\\\\[^\\r\\n]*","");
            assertFalse(org.postgresql.core.Parser.parseJdbcSql(text,true,false,true,false,false).isEmpty());
        }
    }
}
