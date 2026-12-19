package ma.ensiasd.evalia.exam;

import jakarta.enterprise.context.ApplicationScoped;
import ma.ensiasd.evalia.auth.DatabaseConfig;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.sql.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@ApplicationScoped
public class ExamRepository {

    public ExamRepository() {
        DatabaseConfig.initDatabase();
    }

    /** Résultat d'une tentative de mise à jour d'examen. */
    public enum UpdateStatus { UPDATED, NOT_FOUND, LOCKED_BY_ATTEMPTS }

    private static final String CODE_ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
    private static final int CODE_LENGTH = 6;
    private static final SecureRandom CODE_RANDOM = new SecureRandom();
    private static final DateTimeFormatter OPENS_AT_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm");

    /** Colonnes d'examen + participants calculés (alias de table obligatoire : "e"). */
    private static final String EXAM_SELECT = """
            e.id, e.title, e.description, e.teacher_id, e.teacher_name, e.created_at,
            e.closes_at, e.publish_at, e.max_attempts, e.shuffle_options, e.auto_submit,
            e.subject, e.status, e.access_code, e.access_enabled, e.duration_minutes, e.opens_at,
            e.language, e.mode, e.targets, e.reveal_results, e.randomize_questions, e.access_mode,
            
            (SELECT COUNT(DISTINCT a.student_id) FROM exam_attempts a WHERE a.exam_id = e.id) AS participants
            """;

    // ------------------------------------------------------------------
    // Parcours étudiant (contrats inchangés)
    // ------------------------------------------------------------------

    // Empty targets are legacy exams open to all students.
    private static final String AUDIENCE = """
            (COALESCE(cardinality(e.targets), 0) = 0 OR EXISTS (
                SELECT 1 FROM teacher_programs m WHERE m.teacher_id = e.teacher_id
                  AND m.student_id = ? AND m.program_id = ANY(e.targets)))
            """;

    public boolean progress(Long id, Long student, String session, int correct, double score, String answers) {
        String sql = """
            UPDATE exam_sessions s SET saved_correct=?, saved_score=?, saved_answers=? FROM exams e
            WHERE s.exam_id=e.id AND e.id=? AND s.student_id=? AND s.session_id::text=?
              AND NOT s.completed AND (s.deadline IS NULL OR s.deadline > clock_timestamp())
              AND e.auto_submit AND e.archived_at IS NULL AND e.access_enabled AND e.status='published'
              AND %s
            """.formatted(AUDIENCE);
        try (Connection c = DatabaseConfig.getConnection(); PreparedStatement p = c.prepareStatement(sql)) {
            p.setInt(1, correct);
            p.setDouble(2, score);
            p.setString(3, answers);
            p.setLong(4, id);
            p.setLong(5, student);
            p.setString(6, session);
            p.setLong(7, student);
            return p.executeUpdate() == 1;
        } catch (SQLException ex) { throw new IllegalStateException(ex); }
    }

    public static void finishExpired() throws SQLException {
        String sql = """
            WITH locked AS (
              SELECT id FROM exams WHERE auto_submit AND EXISTS (
                SELECT 1 FROM exam_sessions WHERE exam_id=exams.id AND NOT completed AND deadline<=now()
              ) FOR UPDATE SKIP LOCKED
            ), due AS (
              UPDATE exam_sessions s SET completed=true FROM exams e
              WHERE e.id IN (SELECT id FROM locked) AND s.exam_id=e.id AND e.auto_submit AND NOT s.completed AND s.deadline <= now()
                AND e.archived_at IS NULL AND e.access_enabled AND e.status='published' AND %s
              RETURNING s.*
            )
            INSERT INTO exam_attempts(exam_id,student_id,correct_count,total_questions,score)
            SELECT exam_id,student_id,saved_correct,
                (SELECT count(*) FROM exam_questions q WHERE q.exam_id=due.exam_id), saved_score FROM due
            """.formatted(AUDIENCE.replace("?", "s.student_id"));
        try (Connection c = DatabaseConfig.getConnection(); java.sql.Statement stmt = c.createStatement()) {
            stmt.executeUpdate(sql);
        }
    }

    public boolean allowed(Long examId, Long studentId) {
        String sql = "SELECT 1 FROM exams e WHERE e.id = ? AND e.archived_at IS NULL AND " + AUDIENCE;
        try (Connection conn = DatabaseConfig.getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, examId);
            ps.setLong(2, studentId);
            try (ResultSet rs = ps.executeQuery()) { return rs.next(); }
        } catch (SQLException ex) { throw new IllegalStateException("Accès non vérifiable", ex); }
    }

    public boolean assign(Long teacherId, String email, String program) {
        String sql = program.isEmpty() ? """
            DELETE FROM teacher_programs WHERE teacher_id = ? AND student_id IN
                (SELECT id FROM evalia_users WHERE lower(email) = ? AND role = 'STUDENT')
            """ : """
            INSERT INTO teacher_programs(teacher_id,student_id,program_id)
            SELECT ?, id, ? FROM evalia_users WHERE lower(email) = ? AND role = 'STUDENT'
            ON CONFLICT (teacher_id,student_id) DO UPDATE SET program_id = excluded.program_id
            """;
        try (Connection conn = DatabaseConfig.getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, teacherId);
            if (!program.isEmpty()) ps.setString(2, program);
            ps.setString(program.isEmpty() ? 2 : 3, email);
            return ps.executeUpdate() == 1;
        } catch (SQLException ex) { throw new IllegalStateException("Affectation impossible", ex); }
    }

    public List<java.util.Map<String,String>> programs(Long teacherId) {
        String sql = """
            SELECT u.email, m.program_id FROM teacher_programs m JOIN evalia_users u ON u.id=m.student_id
            WHERE m.teacher_id=? ORDER BY u.email
            """;
        List<java.util.Map<String,String>> rows = new ArrayList<>();
        try (Connection conn = DatabaseConfig.getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, teacherId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) rows.add(java.util.Map.of("email",rs.getString(1),"program",rs.getString(2)));
            }
            return rows;
        } catch (SQLException ex) { throw new IllegalStateException("Lecture impossible", ex); }
    }

    public java.util.Map<String,Object> statistics(Long teacherId) {
        String sql = """
            WITH owned AS (SELECT * FROM exams WHERE teacher_id = ?),
                 copies AS (SELECT a.* FROM exam_attempts a JOIN owned e ON e.id = a.exam_id)
            SELECT count(*) FILTER (WHERE archived_at IS NULL),
                   count(*) FILTER (WHERE archived_at IS NULL AND status='published' AND access_enabled
                     AND (opens_at IS NULL OR opens_at <= now() AT TIME ZONE 'Africa/Casablanca')
               AND (closes_at IS NULL OR closes_at > clock_timestamp() AT TIME ZONE 'Africa/Casablanca')),
                   (SELECT count(DISTINCT student_id) FROM copies),
                   (SELECT round(avg(score)/5,1) FROM copies),
                   (SELECT count(*) FROM copies)
            FROM owned
            """;
        try (Connection conn = DatabaseConfig.getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, teacherId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return java.util.Map.of("exams",rs.getLong(1),"active",rs.getLong(2),"students",rs.getLong(3),
                    "average",java.util.Objects.toString(rs.getBigDecimal(4),"—"),"copies",rs.getLong(5));
            }
        } catch (SQLException ex) { throw new IllegalStateException("Statistiques indisponibles", ex); }
    }

    public List<ExamSummary> findAvailableExams(Long studentId) {
        List<ExamSummary> exams = new ArrayList<>();
        String sql = """
            SELECT e.id, e.title, e.description, e.teacher_name, e.created_at,
                   e.subject, e.status, e.duration_minutes, e.opens_at, e.language,
                   e.access_enabled,
                   (SELECT COUNT(*) FROM exam_questions q WHERE q.exam_id = e.id) AS question_count,
                   (SELECT COUNT(DISTINCT a.student_id) FROM exam_attempts a WHERE a.exam_id = e.id) AS participants
            FROM exams e
            WHERE e.status = 'published'
              AND e.access_enabled = TRUE AND e.archived_at IS NULL AND e.access_mode = 'direct'
              AND (e.opens_at IS NULL OR e.opens_at <= CURRENT_TIMESTAMP AT TIME ZONE 'Africa/Casablanca')
               AND (closes_at IS NULL OR closes_at > clock_timestamp() AT TIME ZONE 'Africa/Casablanca')
              AND %s
              AND (e.max_attempts IS NULL OR e.max_attempts >
                   (SELECT count(*) FROM exam_attempts a WHERE a.exam_id=e.id AND a.student_id=?))
            ORDER BY e.id DESC
            """.formatted(AUDIENCE);
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, studentId);
            ps.setLong(2, studentId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    exams.add(new ExamSummary(
                        rs.getLong("id"),
                        rs.getString("title"),
                        rs.getString("description"),
                        rs.getString("teacher_name"),
                        rs.getString("created_at"),
                        rs.getInt("question_count"),
                        rs.getString("subject"),
                        rs.getString("status"),
                        getNullableInteger(rs, "duration_minutes"),
                        formatOpensAt(rs.getTimestamp("opens_at")),
                        rs.getString("language"),
                        getNullableBoolean(rs, "access_enabled"),
                        rs.getInt("participants")
                    ));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Erreur lors du chargement des examens disponibles: " + e.getMessage(), e);
        }
        return exams;
    }

    // The exam row serializes starts with changes to questions and access rules.
    public static final class AttemptLimitReached extends RuntimeException {}

    public Optional<Exam> start(Long id, Long studentId, String code) {
        String lock = "SELECT " + EXAM_SELECT + """
             FROM exams e WHERE e.id = ? AND e.archived_at IS NULL AND e.access_enabled
               AND e.status = 'published'
               AND (e.opens_at IS NULL OR e.opens_at <= CURRENT_TIMESTAMP AT TIME ZONE 'Africa/Casablanca')
               AND (closes_at IS NULL OR closes_at > clock_timestamp() AT TIME ZONE 'Africa/Casablanca')
               AND ((e.access_mode = 'direct' AND ? = '') OR (e.access_mode = 'code' AND e.access_code = ?))
               AND %s
             FOR UPDATE
            """.formatted(AUDIENCE);
        String session = """
            INSERT INTO exam_sessions(exam_id, student_id, session_id, deadline)
            VALUES (?, ?, ?, LEAST(clock_timestamp() + ? * INTERVAL '1 minute', CAST(? AS timestamp) AT TIME ZONE 'Africa/Casablanca'))
            ON CONFLICT (exam_id, student_id) DO UPDATE SET
              session_id = CASE WHEN exam_sessions.completed THEN excluded.session_id ELSE exam_sessions.session_id END,
              deadline = CASE WHEN exam_sessions.completed THEN excluded.deadline ELSE exam_sessions.deadline END,
              saved_answers = CASE WHEN exam_sessions.completed THEN NULL ELSE exam_sessions.saved_answers END,
              saved_score = CASE WHEN exam_sessions.completed THEN 0 ELSE exam_sessions.saved_score END,
              saved_correct = CASE WHEN exam_sessions.completed THEN 0 ELSE exam_sessions.saved_correct END,
              completed = false
            RETURNING session_id, saved_answers, CEIL(EXTRACT(EPOCH FROM (deadline - clock_timestamp()))) AS remaining
            """;
        try (Connection conn = DatabaseConfig.getConnection()) {
            conn.setAutoCommit(false);
            try (PreparedStatement ps = conn.prepareStatement(lock);
                 PreparedStatement begin = conn.prepareStatement(session)) {
                ps.setLong(1, id);
                ps.setString(2, code);
                ps.setString(3, code);
                ps.setLong(4, studentId);
                Exam exam;
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) {
                        conn.rollback();
                        return Optional.empty();
                    }
                    exam = mapExam(rs);
                }
                if (exam.getMaxAttempts() != null) {
                    try (PreparedStatement count = conn.prepareStatement(
                            "SELECT count(*) FROM exam_attempts WHERE exam_id=? AND student_id=?")) {
                        count.setLong(1, id);
                        count.setLong(2, studentId);
                        try (ResultSet rs = count.executeQuery()) {
                            rs.next();
                            if (rs.getInt(1) >= exam.getMaxAttempts()) {
                                throw new AttemptLimitReached();
                            }
                        }
                    }
                }
                begin.setTimestamp(5, toTimestamp(parseOpensAt(exam.getClosesAt())));
                begin.setLong(1, id);
                begin.setLong(2, studentId);
                begin.setObject(3, java.util.UUID.randomUUID());
                setNullableInteger(begin, 4, exam.getDurationMinutes());
                try (ResultSet rs = begin.executeQuery()) {
                    rs.next();
                    exam.setSessionId(rs.getString("session_id"));
                    exam.setSavedAnswers(rs.getString("saved_answers"));
                    long seconds = rs.getLong("remaining");
                    if (!rs.wasNull()) exam.setRemainingSeconds(seconds);
                }
                loadQuestionsForExam(conn, exam);
                conn.commit();
                return Optional.of(exam);
            } catch (SQLException | RuntimeException ex) {
                conn.rollback();
                throw ex;
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("Ouverture impossible", ex);
        }
    }

    public ExamAttemptDTO createAttempt(
            String sessionId,
            Long examId,
            Long studentId,
            String studentName,
            String studentEmail,
            int correctCount,
            int totalQuestions,
            double score,
            String examTitle) {
        String sql = """
            WITH eligible AS (
              SELECT id FROM exams e WHERE id = ? AND archived_at IS NULL AND access_enabled AND %s
                AND status = 'published' AND (opens_at IS NULL OR opens_at <= CURRENT_TIMESTAMP AT TIME ZONE 'Africa/Casablanca')
               AND (closes_at IS NULL OR closes_at > clock_timestamp() AT TIME ZONE 'Africa/Casablanca')
              FOR UPDATE
            ), accepted AS (
              UPDATE exam_sessions SET completed = TRUE
              WHERE exam_id IN (SELECT id FROM eligible) AND student_id = ? AND session_id::text = ?
                AND NOT completed AND (deadline IS NULL OR deadline > clock_timestamp())
              RETURNING exam_id, student_id
            )
            INSERT INTO exam_attempts (exam_id, student_id, correct_count, total_questions, score)
            SELECT exam_id, student_id, ?, ?, ? FROM accepted
            RETURNING id, submitted_at
            """.formatted(AUDIENCE);
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, examId);
            ps.setLong(2, studentId);
            ps.setLong(3, studentId);
            ps.setString(4, sessionId);
            ps.setInt(5, correctCount);
            ps.setInt(6, totalQuestions);
            ps.setBigDecimal(7, BigDecimal.valueOf(score));
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return new ExamAttemptDTO(
                        rs.getLong("id"),
                        examId,
                        examTitle,
                        studentName,
                        studentEmail,
                        correctCount,
                        totalQuestions,
                        score,
                        rs.getString("submitted_at")
                    );
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Erreur lors de l'enregistrement de la note: " + e.getMessage(), e);
        }
        return null;
    }

    public List<ExamAttemptDTO> findStudentAttempts(Long studentId) {
        String sql = """
            SELECT a.id, a.exam_id, e.title AS exam_title, u.name AS student_name, u.email AS student_email,
                   a.correct_count, a.total_questions, a.score, a.submitted_at, (e.reveal_results AND (e.publish_at IS NULL OR e.publish_at <= clock_timestamp() AT TIME ZONE 'Africa/Casablanca')) AS reveal_results
            FROM exam_attempts a
            JOIN exams e ON e.id = a.exam_id
            JOIN evalia_users u ON u.id = a.student_id
            WHERE a.student_id = ?
            ORDER BY a.submitted_at DESC, a.id DESC
            """;
        return findAttempts(sql, studentId, true);
    }

    public List<ExamAttemptDTO> findTeacherGrades(Long teacherId) {
        String sql = """
            SELECT a.id, a.exam_id, e.title AS exam_title, u.name AS student_name, u.email AS student_email,
                   a.correct_count, a.total_questions, a.score, a.submitted_at, (e.reveal_results AND (e.publish_at IS NULL OR e.publish_at <= clock_timestamp() AT TIME ZONE 'Africa/Casablanca')) AS reveal_results
            FROM exam_attempts a
            JOIN exams e ON e.id = a.exam_id
            JOIN evalia_users u ON u.id = a.student_id
            WHERE e.teacher_id = ?
            ORDER BY a.submitted_at DESC, a.id DESC
            """;
        return findAttempts(sql, teacherId, false);
    }

    private List<ExamAttemptDTO> findAttempts(String sql, Long ownerId, boolean student) {
        List<ExamAttemptDTO> attempts = new ArrayList<>();
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, ownerId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    ExamAttemptDTO attempt = new ExamAttemptDTO(
                        rs.getLong("id"),
                        rs.getLong("exam_id"),
                        rs.getString("exam_title"),
                        rs.getString("student_name"),
                        rs.getString("student_email"),
                        rs.getInt("correct_count"),
                        rs.getInt("total_questions"),
                        rs.getDouble("score"),
                        rs.getString("submitted_at")
                    );
                    attempts.add(student && !rs.getBoolean("reveal_results") ? attempt.hidden() : attempt);
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Erreur lors du chargement des notes: " + e.getMessage(), e);
        }
        return attempts;
    }

    public List<TeacherStudentDTO> findTeacherStudents(Long teacherId) {
        List<TeacherStudentDTO> students = new ArrayList<>();
        String sql = """
            SELECT u.id, u.name, u.email,
                   COUNT(a.id) AS attempt_count,
                   COUNT(DISTINCT a.exam_id) AS exams_taken,
                   COALESCE(AVG(a.score), 0) AS average_score
            FROM evalia_users u
            JOIN exams e ON e.teacher_id = ?
            JOIN exam_attempts a ON a.exam_id = e.id AND a.student_id = u.id
            WHERE u.role = 'STUDENT'
            GROUP BY u.id, u.name, u.email
            ORDER BY u.name, u.id
            """;
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, teacherId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    students.add(new TeacherStudentDTO(
                        rs.getLong("id"),
                        rs.getString("name"),
                        rs.getString("email"),
                        rs.getLong("attempt_count"),
                        rs.getLong("exams_taken"),
                        rs.getDouble("average_score")
                    ));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Erreur lors du chargement des étudiants: " + e.getMessage(), e);
        }
        return students;
    }

    // ------------------------------------------------------------------
    // Espace enseignant
    // ------------------------------------------------------------------

    public Exam createExam(Exam exam) {
        String examSql = """
            INSERT INTO exams (title, description, teacher_id, teacher_name, subject, status, access_code,
                               access_enabled, duration_minutes, opens_at, language, mode, targets,
                               reveal_results, randomize_questions, access_mode)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            RETURNING id, created_at
            """;

        try (Connection conn = DatabaseConfig.getConnection()) {
            conn.setAutoCommit(false);
            try {
                String status = normalizeStatus(exam.getStatus(), "published");
                String accessCode = !"direct".equals(exam.getAccessMode()) && "published".equals(status)
                        ? generateUniqueAccessCode(conn) : null;
                boolean accessEnabled = exam.getAccessEnabled() == null || exam.getAccessEnabled();
                boolean revealResults = exam.getRevealResults() == null || exam.getRevealResults();
                boolean randomizeQuestions = exam.getRandomizeQuestions() != null && exam.getRandomizeQuestions();
                List<String> targets = normalizeTargets(exam.getTargets());

                try (PreparedStatement psExam = conn.prepareStatement(examSql)) {
                    psExam.setString(1, exam.getTitle());
                    psExam.setString(2, exam.getDescription());
                    psExam.setLong(3, exam.getTeacherId());
                    psExam.setString(4, exam.getTeacherName());
                    psExam.setString(5, exam.getSubject());
                    psExam.setString(6, status);
                    psExam.setString(7, accessCode);
                    psExam.setBoolean(8, accessEnabled);
                    setNullableInteger(psExam, 9, exam.getDurationMinutes());
                    psExam.setTimestamp(10, toTimestamp(parseOpensAt(exam.getOpensAt())));
                    psExam.setString(11, normalizeLanguage(exam.getLanguage()));
                    psExam.setString(12, normalizeMode(exam.getMode()));
                    setTextArray(conn, psExam, 13, targets);
                    psExam.setBoolean(14, revealResults);
                    psExam.setBoolean(15, randomizeQuestions);
                    psExam.setString(16, "direct".equals(exam.getAccessMode()) ? "direct" : "code");
                    try (ResultSet rs = psExam.executeQuery()) {
                        if (rs.next()) {
                            exam.setId(rs.getLong("id"));
                            exam.setCreatedAt(rs.getString("created_at"));
                        }
                    }
                }

                saveSettings(conn, exam);
                insertQuestions(conn, exam);

                // Refléter l'état réellement persisté dans la réponse.
                exam.setAccessMode("direct".equals(exam.getAccessMode()) ? "direct" : "code");
                exam.setStatus(status);
                exam.setAccessCode(accessCode);
                exam.setAccessEnabled(accessEnabled);
                exam.setRevealResults(revealResults);
                exam.setRandomizeQuestions(randomizeQuestions);
                exam.setLanguage(normalizeLanguage(exam.getLanguage()));
                exam.setMode(normalizeMode(exam.getMode()));
                exam.setTargets(targets);
                exam.setParticipants(0);

                conn.commit();
                return exam;
            } catch (Exception e) {
                conn.rollback();
                throw new RuntimeException("Erreur lors de la création de l'examen: " + e.getMessage(), e);
            } finally {
                conn.setAutoCommit(true);
            }
        } catch (SQLException e) {
            throw new RuntimeException("Erreur de connexion base de données: " + e.getMessage(), e);
        }
    }

    /**
     * Met à jour un examen existant.
     * <p>
     * Le contrôle d'intégrité est effectué dans la même transaction que l'écriture :
     * la ligne d'examen est verrouillée ({@code FOR UPDATE}) puis l'existence d'au moins
     * une tentative est vérifiée. Si une tentative existe, aucune modification n'est
     * appliquée et {@link UpdateStatus#LOCKED_BY_ATTEMPTS} est renvoyé.
     */
    public UpdateStatus updateExam(Exam exam) {
        if (exam == null || exam.getId() == null) {
            return UpdateStatus.NOT_FOUND;
        }

        String lockSql = "SELECT status, access_code FROM exams WHERE archived_at IS NULL AND id = ? AND teacher_id = ? FOR UPDATE";
        String attemptsSql = "SELECT 1 FROM exam_attempts WHERE exam_id = ? UNION ALL SELECT 1 FROM exam_sessions WHERE exam_id = ? AND NOT completed AND (deadline IS NULL OR deadline > now() OR (SELECT auto_submit FROM exams WHERE id=exam_id)) LIMIT 1";
        String updateSql = """
            UPDATE exams SET title = ?, description = ?, subject = ?, status = ?, access_code = ?,
                             duration_minutes = ?, opens_at = ?, language = ?, mode = ?, targets = ?,
                             reveal_results = ?, randomize_questions = ?, access_mode = ?,
                             access_enabled = CASE WHEN status = 'draft' AND ? = 'published'
                                                   THEN TRUE ELSE access_enabled END
            WHERE archived_at IS NULL AND id = ? AND teacher_id = ?
            """;

        try (Connection conn = DatabaseConfig.getConnection()) {
            conn.setAutoCommit(false);
            try {
                String existingStatus;
                String existingCode;
                try (PreparedStatement ps = conn.prepareStatement(lockSql)) {
                    ps.setLong(1, exam.getId());
                    ps.setLong(2, exam.getTeacherId());
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            conn.rollback();
                            return UpdateStatus.NOT_FOUND;
                        }
                        existingStatus = rs.getString("status");
                        existingCode = rs.getString("access_code");
                    }
                }

                try (PreparedStatement ps = conn.prepareStatement(attemptsSql)) {
                    ps.setLong(2, exam.getId());
                    ps.setLong(1, exam.getId());
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) {
                            conn.rollback();
                            return UpdateStatus.LOCKED_BY_ATTEMPTS;
                        }
                    }
                }

                String status = normalizeStatus(exam.getStatus(), existingStatus);
                String accessCode = existingCode;
                if ("direct".equals(exam.getAccessMode())) {
                    accessCode = null;
                } else if (accessCode == null && "published".equals(status)) {
                    accessCode = generateUniqueAccessCode(conn);
                }
                boolean revealResults = exam.getRevealResults() == null || exam.getRevealResults();
                boolean randomizeQuestions = exam.getRandomizeQuestions() != null && exam.getRandomizeQuestions();
                List<String> targets = normalizeTargets(exam.getTargets());

                try (PreparedStatement ps = conn.prepareStatement(updateSql)) {
                    ps.setString(1, exam.getTitle());
                    ps.setString(2, exam.getDescription());
                    ps.setString(3, exam.getSubject());
                    ps.setString(4, status);
                    ps.setString(5, accessCode);
                    setNullableInteger(ps, 6, exam.getDurationMinutes());
                    ps.setTimestamp(7, toTimestamp(parseOpensAt(exam.getOpensAt())));
                    ps.setString(8, normalizeLanguage(exam.getLanguage()));
                    ps.setString(9, normalizeMode(exam.getMode()));
                    setTextArray(conn, ps, 10, targets);
                    ps.setBoolean(11, revealResults);
                    ps.setBoolean(12, randomizeQuestions);
                    ps.setString(13, "direct".equals(exam.getAccessMode()) ? "direct" : "code");
                    ps.setString(14, status);
                    ps.setLong(15, exam.getId());
                    ps.setLong(16, exam.getTeacherId());
                    ps.executeUpdate();
                }

                // Remplacement complet des questions (les options suivent en cascade).
                try (PreparedStatement ps = conn.prepareStatement("DELETE FROM exam_questions WHERE exam_id = ?")) {
                    ps.setLong(1, exam.getId());
                    ps.executeUpdate();
                }
                saveSettings(conn, exam);
                insertQuestions(conn, exam);

                exam.setStatus(status);
                exam.setAccessCode(accessCode);
                exam.setRevealResults(revealResults);
                exam.setRandomizeQuestions(randomizeQuestions);
                exam.setLanguage(normalizeLanguage(exam.getLanguage()));
                exam.setMode(normalizeMode(exam.getMode()));
                exam.setTargets(targets);

                conn.commit();
                return UpdateStatus.UPDATED;
            } catch (Exception e) {
                conn.rollback();
                throw new RuntimeException("Erreur lors de la mise à jour de l'examen: " + e.getMessage(), e);
            } finally {
                conn.setAutoCommit(true);
            }
        } catch (SQLException e) {
            throw new RuntimeException("Erreur de connexion base de données: " + e.getMessage(), e);
        }
    }

    /**
     * Régénère le code d'accès d'un examen possédé par cet enseignant.
     * Retourne un {@code Optional} vide si l'examen n'existe pas ou n'appartient pas à l'enseignant.
     */
    public Optional<String> regenerateAccessCode(Long examId, Long teacherId) {
        String lockSql = "SELECT id FROM exams WHERE archived_at IS NULL AND access_mode='code' AND status='published' AND id = ? AND teacher_id = ? FOR UPDATE";
        String updateSql = "UPDATE exams SET access_code = ? WHERE id = ?";
        try (Connection conn = DatabaseConfig.getConnection()) {
            conn.setAutoCommit(false);
            try {
                try (PreparedStatement ps = conn.prepareStatement(lockSql)) {
                    ps.setLong(1, examId);
                    ps.setLong(2, teacherId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            conn.rollback();
                            return Optional.empty();
                        }
                    }
                }
                String code = generateUniqueAccessCode(conn);
                try (PreparedStatement ps = conn.prepareStatement(updateSql)) {
                    ps.setString(1, code);
                    ps.setLong(2, examId);
                    ps.executeUpdate();
                }
                conn.commit();
                return Optional.of(code);
            } catch (Exception e) {
                conn.rollback();
                throw new RuntimeException("Erreur lors de la régénération du code d'accès: " + e.getMessage(), e);
            } finally {
                conn.setAutoCommit(true);
            }
        } catch (SQLException e) {
            throw new RuntimeException("Erreur de connexion base de données: " + e.getMessage(), e);
        }
    }

    /** Active ou désactive l'accès à un examen. Retourne false si l'examen n'est pas trouvé/possédé. */
    public boolean setAccessEnabled(Long examId, Long teacherId, boolean enabled) {
        String sql = "UPDATE exams SET access_enabled = ? WHERE archived_at IS NULL AND id = ? AND teacher_id = ?";
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setBoolean(1, enabled);
            ps.setLong(2, examId);
            ps.setLong(3, teacherId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new RuntimeException("Erreur lors de la mise à jour de l'accès à l'examen: " + e.getMessage(), e);
        }
    }

    public List<Exam> findByTeacherId(Long teacherId) {
        List<Exam> exams = new ArrayList<>();
        String sql = "SELECT " + EXAM_SELECT + " FROM exams e WHERE e.archived_at IS NULL AND e.teacher_id = ? ORDER BY e.id DESC";
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, teacherId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Exam exam = mapExam(rs);
                    loadQuestionsForExam(conn, exam);
                    exams.add(exam);
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Erreur lors de la récupération des examens: " + e.getMessage(), e);
        }
        return exams;
    }

    public Optional<Exam> findById(Long examId) {
        String sql = "SELECT " + EXAM_SELECT + " FROM exams e WHERE e.archived_at IS NULL AND e.id = ?";
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, examId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    Exam exam = mapExam(rs);
                    loadQuestionsForExam(conn, exam);
                    return Optional.of(exam);
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Erreur lors de la recherche de l'examen: " + e.getMessage(), e);
        }
        return Optional.empty();
    }

    /** Recherche un examen publié par son code d'accès (espace étudiant). */
    public Optional<Exam> findByAccessCode(String code) {
        if (code == null || code.isBlank()) return Optional.empty();
        String sql = "SELECT " + EXAM_SELECT + " FROM exams e WHERE e.archived_at IS NULL AND e.access_mode = 'code' AND UPPER(e.access_code) = UPPER(?) AND e.status = 'published'";
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, code.trim());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    Exam exam = mapExam(rs);
                    loadQuestionsForExam(conn, exam);
                    return Optional.of(exam);
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Erreur lors de la recherche par code: " + e.getMessage(), e);
        }
        return Optional.empty();
    }

    public boolean deleteExam(Long examId, Long teacherId) {
        String sql = "UPDATE exams SET archived_at = CURRENT_TIMESTAMP, access_enabled = FALSE WHERE archived_at IS NULL AND id = ? AND teacher_id = ?";
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, examId);
            ps.setLong(2, teacherId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new RuntimeException("Erreur lors de la suppression de l'examen: " + e.getMessage(), e);
        }
    }

    // ------------------------------------------------------------------
    // Helpers internes
    // ------------------------------------------------------------------

    private void saveSettings(Connection conn, Exam exam) throws SQLException {
        try (PreparedStatement settings = conn.prepareStatement(
                "UPDATE exams SET closes_at=?, publish_at=?, max_attempts=?, shuffle_options=?, auto_submit=? WHERE id=?")) {
            settings.setTimestamp(1, toTimestamp(parseOpensAt(exam.getClosesAt())));
            settings.setTimestamp(2, toTimestamp(parseOpensAt(exam.getPublishAt())));
            setNullableInteger(settings, 3, exam.getMaxAttempts());
            settings.setBoolean(4, exam.getShuffleOptions());
            settings.setBoolean(5, exam.getAutoSubmit());
            settings.setLong(6, exam.getId());
            settings.executeUpdate();
        }
    }

    private void insertQuestions(Connection conn, Exam exam) throws SQLException {
        String questionSql = """
            INSERT INTO exam_questions (exam_id, question, question_type, explanation, order_index, points)
            VALUES (?, ?, ?, ?, ?, ?)
            RETURNING id
            """;
        String optionSql = "INSERT INTO question_options (question_id, option_text, is_correct, order_index) VALUES (?, ?, ?, ?)";

        for (int qIdx = 0; qIdx < exam.getQuestions().size(); qIdx++) {
            ExamQuestion q = exam.getQuestions().get(qIdx);
            q.setExamId(exam.getId());
            String qType = "MULTIPLE".equalsIgnoreCase(q.getQuestionType()) ? "MULTIPLE" : "SINGLE";
            double points = q.getPoints() > 0 ? q.getPoints() : 1.0;
            q.setPoints(points);

            try (PreparedStatement psQ = conn.prepareStatement(questionSql)) {
                psQ.setLong(1, exam.getId());
                psQ.setString(2, q.getQuestion());
                psQ.setString(3, qType);
                psQ.setString(4, q.getExplanation());
                psQ.setInt(5, qIdx);
                psQ.setBigDecimal(6, BigDecimal.valueOf(points));
                try (ResultSet rsQ = psQ.executeQuery()) {
                    if (rsQ.next()) {
                        q.setId(rsQ.getLong("id"));
                    }
                }
            }

            for (int oIdx = 0; oIdx < q.getOptions().size(); oIdx++) {
                QuestionOption opt = q.getOptions().get(oIdx);
                try (PreparedStatement psOpt = conn.prepareStatement(optionSql)) {
                    psOpt.setLong(1, q.getId());
                    psOpt.setString(2, opt.getOptionText());
                    psOpt.setBoolean(3, opt.isCorrect());
                    psOpt.setInt(4, oIdx);
                    psOpt.executeUpdate();
                }
            }
        }
    }

    private Exam mapExam(ResultSet rs) throws SQLException {
        Exam exam = new Exam();
        exam.setId(rs.getLong("id"));
        exam.setTitle(rs.getString("title"));
        exam.setDescription(rs.getString("description"));
        exam.setTeacherId(rs.getLong("teacher_id"));
        exam.setTeacherName(rs.getString("teacher_name"));
        exam.setCreatedAt(rs.getString("created_at"));
        exam.setSubject(rs.getString("subject"));
        exam.setStatus(rs.getString("status"));
        exam.setAccessCode(rs.getString("access_code"));
        exam.setAccessEnabled(getNullableBoolean(rs, "access_enabled"));
        exam.setDurationMinutes(getNullableInteger(rs, "duration_minutes"));
        exam.setOpensAt(formatOpensAt(rs.getTimestamp("opens_at")));
        exam.setClosesAt(formatOpensAt(rs.getTimestamp("closes_at")));
        exam.setPublishAt(formatOpensAt(rs.getTimestamp("publish_at")));
        exam.setMaxAttempts((Integer) rs.getObject("max_attempts"));
        exam.setShuffleOptions(rs.getBoolean("shuffle_options"));
        exam.setAutoSubmit(rs.getBoolean("auto_submit"));
        exam.setLanguage(rs.getString("language"));
        exam.setMode(rs.getString("mode"));
        exam.setTargets(readTargets(rs));
        exam.setRevealResults(getNullableBoolean(rs, "reveal_results"));
        exam.setRandomizeQuestions(getNullableBoolean(rs, "randomize_questions"));
        exam.setParticipants(rs.getInt("participants"));
        exam.setAccessMode(rs.getString("access_mode") != null ? rs.getString("access_mode") : "code");
        return exam;
    }

    private void loadQuestionsForExam(Connection conn, Exam exam) throws SQLException {
        String qSql = "SELECT id, exam_id, question, question_type, explanation, order_index, points FROM exam_questions WHERE exam_id = ? ORDER BY order_index ASC";
        String optSql = "SELECT id, question_id, option_text, is_correct, order_index FROM question_options WHERE question_id = ? ORDER BY order_index ASC";

        try (PreparedStatement psQ = conn.prepareStatement(qSql)) {
            psQ.setLong(1, exam.getId());
            try (ResultSet rsQ = psQ.executeQuery()) {
                while (rsQ.next()) {
                    ExamQuestion q = new ExamQuestion();
                    q.setId(rsQ.getLong("id"));
                    q.setExamId(rsQ.getLong("exam_id"));
                    q.setQuestion(rsQ.getString("question"));
                    q.setQuestionType(rsQ.getString("question_type"));
                    q.setExplanation(rsQ.getString("explanation"));
                    q.setOrderIndex(rsQ.getInt("order_index"));
                    double points = rsQ.getDouble("points");
                    q.setPoints(rsQ.wasNull() ? 1.0 : points);

                    try (PreparedStatement psOpt = conn.prepareStatement(optSql)) {
                        psOpt.setLong(1, q.getId());
                        try (ResultSet rsOpt = psOpt.executeQuery()) {
                            while (rsOpt.next()) {
                                QuestionOption opt = new QuestionOption(
                                    rsOpt.getLong("id"),
                                    rsOpt.getString("option_text"),
                                    rsOpt.getBoolean("is_correct"),
                                    rsOpt.getInt("order_index")
                                );
                                q.getOptions().add(opt);
                            }
                        }
                    }
                    exam.getQuestions().add(q);
                }
            }
        }
    }

    private String generateUniqueAccessCode(Connection conn) throws SQLException {
        for (int attempt = 0; attempt < 12; attempt++) {
            StringBuilder sb = new StringBuilder(CODE_LENGTH);
            for (int i = 0; i < CODE_LENGTH; i++) {
                sb.append(CODE_ALPHABET.charAt(CODE_RANDOM.nextInt(CODE_ALPHABET.length())));
            }
            String candidate = sb.toString();
            try (PreparedStatement ps = conn.prepareStatement("SELECT 1 FROM exams WHERE access_code = ?")) {
                ps.setString(1, candidate);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) {
                        return candidate;
                    }
                }
            }
        }
        throw new SQLException("Impossible de générer un code d'accès unique");
    }

    private static String normalizeStatus(String status, String fallback) {
        if (status == null || status.isBlank()) {
            return fallback;
        }
        String value = status.trim().toLowerCase();
        return switch (value) {
            case "draft", "published", "finished" -> value;
            default -> fallback;
        };
    }

    private static String normalizeLanguage(String language) {
        if (language == null || language.isBlank()) {
            return "fr";
        }
        String value = language.trim().toLowerCase();
        return "en".equals(value) ? "en" : "fr";
    }

    private static String normalizeMode(String mode) {
        if (mode == null || mode.isBlank()) {
            return "manual";
        }
        String value = mode.trim().toLowerCase();
        return "ai".equals(value) ? "ai" : "manual";
    }

    private static List<String> normalizeTargets(List<String> targets) {
        if (targets == null) {
            return null;
        }
        List<String> cleaned = new ArrayList<>();
        for (String target : targets) {
            if (target != null && !target.isBlank()) {
                cleaned.add(target.trim());
            }
        }
        return cleaned.isEmpty() ? null : cleaned;
    }

    private static LocalDateTime parseOpensAt(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String v = value.trim();
        String[] patterns = {
            "yyyy-MM-dd'T'HH:mm:ss", "yyyy-MM-dd'T'HH:mm", "yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd HH:mm"
        };
        for (String pattern : patterns) {
            try {
                return LocalDateTime.parse(v, DateTimeFormatter.ofPattern(pattern));
            } catch (Exception ignored) {
                // essayer le format suivant
            }
        }
        try {
            return LocalDate.parse(v, DateTimeFormatter.ofPattern("yyyy-MM-dd")).atStartOfDay();
        } catch (Exception ignored) {
            return null;
        }
    }

    private static Timestamp toTimestamp(LocalDateTime value) {
        return value == null ? null : Timestamp.valueOf(value);
    }

    private static String formatOpensAt(Timestamp value) {
        return value == null ? null : value.toLocalDateTime().format(OPENS_AT_FORMAT);
    }

    private static void setNullableInteger(PreparedStatement ps, int index, Integer value) throws SQLException {
        if (value == null) {
            ps.setNull(index, Types.INTEGER);
        } else {
            ps.setInt(index, value);
        }
    }

    private static Integer getNullableInteger(ResultSet rs, String column) throws SQLException {
        int value = rs.getInt(column);
        return rs.wasNull() ? null : value;
    }

    private static Boolean getNullableBoolean(ResultSet rs, String column) throws SQLException {
        boolean value = rs.getBoolean(column);
        return rs.wasNull() ? null : value;
    }

    private static void setTextArray(Connection conn, PreparedStatement ps, int index, List<String> values) throws SQLException {
        if (values == null) {
            ps.setNull(index, Types.ARRAY);
        } else {
            ps.setArray(index, conn.createArrayOf("text", values.toArray()));
        }
    }

    private static List<String> readTargets(ResultSet rs) throws SQLException {
        Array array = rs.getArray("targets");
        if (array == null) {
            return null;
        }
        try {
            Object raw = array.getArray();
            if (raw instanceof String[] values) {
                return new ArrayList<>(List.of(values));
            }
            return null;
        } finally {
            array.free();
        }
    }
}
