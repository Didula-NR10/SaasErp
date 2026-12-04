package com.saaserp.erp.platform.membership;

import com.saaserp.erp.platform.membership.infrastructure.JdbcMembershipRepository;
import com.saaserp.erp.platform.membership.application.MembershipRepository.Invitation;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import static org.assertj.core.api.Assertions.*;

class JdbcMembershipRepositoryTest {
    @Test void searchRemainsBoundInCountAndList() { check("a' OR true --", true); }
    @Test void noSearchRetainsPendingExpiryAndCompanyPredicates() { check(null, false); }
    private void check(String search, boolean filtered) {
        var jdbc=mock(JdbcTemplate.class);
        when(jdbc.queryForObject(anyString(),eq(Long.class),any(Object[].class))).thenReturn(0L);
        when(jdbc.queryForObject(anyString(),org.mockito.ArgumentMatchers.<RowMapper<long[]>>any(),any(Object[].class))).thenReturn(new long[4]);
        when(jdbc.query(anyString(),org.mockito.ArgumentMatchers.<RowMapper<Invitation>>any(),any(Object[].class))).thenReturn(List.of());
        var company=UUID.randomUUID();
        var result=new JdbcMembershipRepository(jdbc).invitations(company,search,2,25);
        assertThat(result.items()).isEmpty();
        var sql=ArgumentCaptor.forClass(String.class);var arguments=ArgumentCaptor.forClass(Object[].class);
        verify(jdbc,times(2)).queryForObject(sql.capture(),eq(Long.class),arguments.capture());
        String count=sql.getAllValues().getFirst();
        assertThat(count).contains("company_id=?", "status='PENDING'", "clock_timestamp()<expires_at");
        assertThat(count.contains("LIKE ?")).isEqualTo(filtered);
        if(filtered) { assertThat(count).doesNotContain(search);assertThat(arguments.getAllValues().getFirst()).containsExactly(company,"%"+search.toLowerCase(java.util.Locale.ROOT)+"%"); }
        else assertThat(arguments.getAllValues().getFirst()).containsExactly(company);
        var listing=ArgumentCaptor.forClass(String.class);var listArgs=ArgumentCaptor.forClass(Object[].class);
        verify(jdbc).query(listing.capture(),org.mockito.ArgumentMatchers.<RowMapper<Invitation>>any(),listArgs.capture());
        assertThat(listing.getValue()).contains("company_id=?", "status='PENDING'", "clock_timestamp()<expires_at", "ORDER BY created_at DESC,id LIMIT ? OFFSET ?");
        assertThat(listing.getValue().contains("LIKE ?")).isEqualTo(filtered);
        if(filtered) assertThat(listArgs.getValue()).containsExactly(company,"%"+search.toLowerCase(java.util.Locale.ROOT)+"%",25,50);
        else assertThat(listArgs.getValue()).containsExactly(company,25,50);
    }
}
