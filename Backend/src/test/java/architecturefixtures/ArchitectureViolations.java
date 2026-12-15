package architecturefixtures;

/** Deliberate violations outside the application's component/entity scan. */
public final class ArchitectureViolations {
    private ArchitectureViolations() { }
    @org.springframework.web.bind.annotation.RestController
    public static class BadController { javax.sql.DataSource source; }
    @jakarta.persistence.Entity
    public static class BadEntity { @jakarta.persistence.Id long id; }
}
