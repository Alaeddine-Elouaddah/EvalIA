package ma.ensiasd.evalia.exam;

import jakarta.ejb.*;

@Singleton
@Startup
public class ExamExpiry {
    @jakarta.annotation.PostConstruct
    public void initialize() {
        ma.ensiasd.evalia.auth.DatabaseConfig.initDatabase();
    }

    @Schedule(hour="*", minute="*", second="*/5", persistent=false)
    @TransactionAttribute(TransactionAttributeType.NOT_SUPPORTED)
    public void check() throws java.sql.SQLException {
        ExamRepository.finishExpired();
    }
}
