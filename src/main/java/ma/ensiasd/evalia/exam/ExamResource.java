package ma.ensiasd.evalia.exam;

import io.jsonwebtoken.Claims;
import jakarta.inject.Inject;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import ma.ensiasd.evalia.auth.JwtUtil;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.HashSet;
import java.util.Set;

@Path("/exams")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class ExamResource {

    @Inject
    ExamRepository examRepository;

    private Claims authenticateTeacher(String authHeader) {
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            throw new NotAuthorizedException("Token d'authentification manquant");
        }
        String token = authHeader.substring(7);
        try {
            Claims claims = JwtUtil.validateToken(token);
            String role = claims.get("role", String.class);
            if (!"TEACHER".equalsIgnoreCase(role)) {
                throw new ForbiddenException("Seuls les professeurs peuvent gérer les examens");
            }
            return claims;
        } catch (ForbiddenException fe) {
            throw fe;
        } catch (Exception e) {
            throw new NotAuthorizedException("Token JWT invalide ou expiré");
        }
    }

    private Claims authenticateStudent(String authHeader) {
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            throw new NotAuthorizedException("Token d'authentification manquant");
        }
        try {
            Claims claims = JwtUtil.validateToken(authHeader.substring(7));
            if (!"STUDENT".equalsIgnoreCase(claims.get("role", String.class))) {
                throw new ForbiddenException("Seuls les étudiants peuvent passer les examens");
            }
            return claims;
        } catch (ForbiddenException fe) {
            throw fe;
        } catch (Exception e) {
            throw new NotAuthorizedException("Token JWT invalide ou expiré");
        }
    }

    @GET
    @Path("/available")
    public Response getAvailableExams(@HeaderParam(HttpHeaders.AUTHORIZATION) String authHeader) {
        Long studentId = authenticateStudent(authHeader).get("userId", Long.class);
        return Response.ok(examRepository.findAvailableExams(studentId)).build();
    }

    @GET
    @Path("/attempts/my")
    public Response getStudentAttempts(@HeaderParam(HttpHeaders.AUTHORIZATION) String authHeader) {
        Claims claims = authenticateStudent(authHeader);
        Long studentId = claims.get("userId", Long.class);
        return Response.ok(examRepository.findStudentAttempts(studentId)).build();
    }

    private static final Set<String> PROGRAMS = Set.of("prep-year-1", "prep-year-2", "eng-sbdia",
            "eng-sitcn", "eng-il", "eng-mgsi", "eng-deis", "master-data-ai", "master-cyber");

    @GET
    @Path("/statistics")
    public Response statistics(@HeaderParam(HttpHeaders.AUTHORIZATION) String auth) {
        return Response.ok(examRepository.statistics(authenticateTeacher(auth).get("userId", Long.class))).build();
    }

    @GET
    @Path("/programs")
    public Response programs(@HeaderParam(HttpHeaders.AUTHORIZATION) String auth) {
        return Response.ok(examRepository.programs(authenticateTeacher(auth).get("userId", Long.class))).build();
    }

    @PUT
    @Path("/programs")
    public Response assign(@HeaderParam(HttpHeaders.AUTHORIZATION) String auth, Map<String,String> body) {
        Long teacher = authenticateTeacher(auth).get("userId", Long.class);
        if (body == null || body.get("email") == null || body.get("program") == null)
            return badRequest("Adresse et filière requises");
        String program = body.get("program");
        if (!program.isEmpty() && !PROGRAMS.contains(program)) return badRequest("Filière inconnue");
        if (!examRepository.assign(teacher, body.get("email").strip().toLowerCase(java.util.Locale.ROOT), program))
            return notFound("Compte étudiant ou affectation introuvable");
        return programs(auth);
    }

    @GET
    @Path("/students")
    public Response getTeacherStudents(@HeaderParam(HttpHeaders.AUTHORIZATION) String authHeader) {
        Claims claims = authenticateTeacher(authHeader);
        Long teacherId = claims.get("userId", Long.class);
        return Response.ok(examRepository.findTeacherStudents(teacherId)).build();
    }

    @GET
    @Path("/grades")
    public Response getTeacherGrades(@HeaderParam(HttpHeaders.AUTHORIZATION) String authHeader) {
        Claims claims = authenticateTeacher(authHeader);
        Long teacherId = claims.get("userId", Long.class);
        return Response.ok(examRepository.findTeacherGrades(teacherId)).build();
    }

    @GET
    @Path("/{id}/student")
    public Response getExamForStudent(
            @HeaderParam(HttpHeaders.AUTHORIZATION) String authHeader,
            @PathParam("id") Long id) {
        Long studentId = authenticateStudent(authHeader).get("userId", Long.class);
        if (!examRepository.allowed(id, studentId)) return notFound("Examen indisponible");
        return examRepository.findById(id).filter(x -> "direct".equals(x.getAccessMode()))
                .map(this::preview).orElseGet(() -> notFound("Examen indisponible"));
    }

    @GET
    @Path("/join/{code}")
    public Response getExamByCode(
            @HeaderParam(HttpHeaders.AUTHORIZATION) String authHeader,
            @PathParam("code") String code) {
        Long studentId = authenticateStudent(authHeader).get("userId", Long.class);
        Optional<Exam> examOpt = examRepository.findByAccessCode(code)
                .filter(exam -> examRepository.allowed(exam.getId(), studentId));
        if (examOpt.isEmpty()) {
            return Response.status(Response.Status.NOT_FOUND)
                    .entity(Map.of("error", "Code invalide ou examen introuvable"))
                    .build();
        }
        return preview(examOpt.get());
    }

    private Response preview(Exam exam) {
        if ((exam.getClosesAt() != null && !java.time.LocalDateTime.parse(exam.getClosesAt()).isAfter(now()))
                || !Boolean.TRUE.equals(exam.getAccessEnabled()) || !"published".equals(exam.getStatus())
                || (exam.getOpensAt() != null && java.time.LocalDateTime.parse(exam.getOpensAt())
                    .isAfter(java.time.LocalDateTime.now(java.time.ZoneId.of("Africa/Casablanca"))))) {
            return Response.status(403).entity(Map.of("error", "Examen fermé ou pas encore ouvert")).build();
        }
        int count = exam.getQuestions().size();
        return Response.ok(Map.of("id", exam.getId(), "title", exam.getTitle(), "questions", List.of(),
                "questionCount", count, "durationMinutes", exam.getDurationMinutes() == null ? 0 : exam.getDurationMinutes(),
                "teacherName", java.util.Objects.toString(exam.getTeacherName(), ""),
                "language", java.util.Objects.toString(exam.getLanguage(), "fr"),
                "targets", exam.getTargets() == null ? List.of() : exam.getTargets())).build();
    }

    @POST
    @Path("/{id}/start")
    public Response start(@HeaderParam(HttpHeaders.AUTHORIZATION) String authHeader, @PathParam("id") Long id,
                          Map<String, String> body) {
        Long student = authenticateStudent(authHeader).get("userId", Long.class);
        String code = body == null ? "" : java.util.Objects.toString(body.get("code"), "").trim().toUpperCase();
        Optional<Exam> found;
        try {
            found = examRepository.start(id, student, code);
        } catch (ExamRepository.AttemptLimitReached limit) {
            return Response.status(403).entity(Map.of("error",
                    "Nombre maximal de tentatives atteint. Consultez votre historique dans Examens.")).build();
        }
        if (found.isEmpty()) return Response.status(403).entity(Map.of("error", "Examen indisponible")).build();
        Exam exam = found.get();
        if (exam.getRemainingSeconds() != null && exam.getRemainingSeconds() <= 0)
            return Response.status(410).entity(Map.of("error", "Temps écoulé")).build();
        exam.getQuestions().forEach(question -> {
            question.setExplanation(null);
            question.getOptions().forEach(option -> option.setCorrect(false));
        });
        exam.setAccessCode(null);
        orderQuestions(exam, exam.getSessionId());
        return Response.ok(exam).header("Cache-Control", "no-store").build();
    }

    private static java.time.LocalDateTime now() {
        return java.time.LocalDateTime.now(java.time.ZoneId.of("Africa/Casablanca"));
    }

    private void orderQuestions(Exam exam, String sessionId) {
        if (exam.getShuffleOptions()) {
            java.util.Random random = new java.util.Random(sessionId.hashCode() ^ 0x57AC);
            for (ExamQuestion q : exam.getQuestions()) java.util.Collections.shuffle(q.getOptions(), random);
        }
        if (Boolean.TRUE.equals(exam.getRandomizeQuestions()))
            java.util.Collections.shuffle(exam.getQuestions(), new java.util.Random(sessionId.hashCode()));
    }

    @POST
    @Path("/{id}/attempts")
    public Response submitAttempt(
            @HeaderParam(HttpHeaders.AUTHORIZATION) String authHeader,
            @PathParam("id") Long id,
            ExamAttemptRequest request) {
        return assess(authHeader, id, request, false);
    }

    @PUT
    @Path("/{id}/progress")
    public Response progress(@HeaderParam(HttpHeaders.AUTHORIZATION) String authHeader,
                             @PathParam("id") Long id, ExamAttemptRequest request) {
        return assess(authHeader, id, request, true);
    }

    private Response assess(String authHeader, Long id, ExamAttemptRequest request, boolean partial) {
        Claims claims = authenticateStudent(authHeader);
        Optional<Exam> examOpt = examRepository.findById(id);
        if (examOpt.isEmpty()) {
            return Response.status(Response.Status.NOT_FOUND)
                    .entity(Map.of("error", "Examen introuvable"))
                    .build();
        }

        Exam exam = examOpt.get();
        if (request == null || request.getSessionId() == null) return badRequest("Session requise");
        orderQuestions(exam, request.getSessionId());
        List<ExamQuestion> questions = exam.getQuestions();
        if (questions.isEmpty()) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity(Map.of("error", "Cet examen ne contient aucune question"))
                    .build();
        }
        List<List<Integer>> answers = request == null ? null : request.getAnswers();
        if (answers == null || answers.size() != questions.size()) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity(Map.of("error", "Répondez à toutes les questions avant de terminer l'examen"))
                    .build();
        }

        int correctCount = 0;
        long earned = 0;
        long possible = 0;
        for (int questionIndex = 0; questionIndex < questions.size(); questionIndex++) {
            ExamQuestion question = questions.get(questionIndex);
            long weight = Math.round(question.getPoints() * 10);
            possible += weight;
            List<Integer> selected = answers.get(questionIndex);
            if (partial && selected != null && selected.isEmpty()) continue;
            if (selected == null || selected.isEmpty()
                    || selected.stream().anyMatch(optionIndex ->
                            optionIndex == null || optionIndex < 0 || optionIndex >= question.getOptions().size())
                    || new HashSet<>(selected).size() != selected.size()
                    || ("SINGLE".equalsIgnoreCase(question.getQuestionType()) && selected.size() != 1)) {
                return Response.status(Response.Status.BAD_REQUEST)
                        .entity(Map.of("error", "Une ou plusieurs réponses sont invalides"))
                        .build();
            }

            Set<Integer> correct = new HashSet<>();
            for (int optionIndex = 0; optionIndex < question.getOptions().size(); optionIndex++) {
                if (question.getOptions().get(optionIndex).isCorrect()) {
                    correct.add(optionIndex);
                }
            }
            if (!correct.isEmpty() && correct.size() == selected.size() && correct.containsAll(selected)) {
                correctCount++;
                earned += weight;
            }
        }

        int totalQuestions = questions.size();
        if (possible <= 0) return badRequest("Barème invalide");
        double score = Math.round(earned * 10000.0 / possible) / 100.0;
        if (partial) {
            boolean saved = examRepository.progress(id, claims.get("userId", Long.class),
                    request.getSessionId(), correctCount, score, answers.toString());
            return saved ? Response.ok(Map.of("saved", true)).build() : Response.status(409).build();
        }
        ExamAttemptDTO result = examRepository.createAttempt(
                request.getSessionId(),
                id,
                claims.get("userId", Long.class),
                claims.get("name", String.class),
                claims.getSubject(),
                correctCount,
                totalQuestions,
                score,
                exam.getTitle()
        );
        if (result == null) return Response.status(409)
                .entity(Map.of("error", "Session terminée, expirée ou indisponible")).build();
        if (!Boolean.TRUE.equals(exam.getRevealResults()) ||
                (exam.getPublishAt() != null && java.time.LocalDateTime.parse(exam.getPublishAt()).isAfter(now()))) result.hidden();
        return Response.status(Response.Status.CREATED).entity(result).build();
    }

    @POST
    public Response createExam(@HeaderParam(HttpHeaders.AUTHORIZATION) String authHeader, Exam exam) {
        Claims claims = authenticateTeacher(authHeader);

        String validationError = validateExam(exam);
        if (validationError != null) {
            return badRequest(validationError);
        }

        Long teacherId = claims.get("userId", Long.class);
        String teacherName = claims.get("name", String.class);
        exam.setTeacherId(teacherId);
        exam.setTeacherName(teacherName);

        try {
            Exam created = examRepository.createExam(exam);
            return Response.status(Response.Status.CREATED).entity(created).build();
        } catch (Exception e) {
            return Response.status(Response.Status.INTERNAL_SERVER_ERROR)
                    .entity(Map.of("error", "Opération impossible sur cet examen"))
                    .build();
        }
    }

    /**
     * Met à jour un examen existant (édition complète).
     * Refusé avec 409 si l'examen possède déjà au moins une tentative (D5-B).
     */
    @PUT
    @Path("/{id}")
    public Response updateExam(
            @HeaderParam(HttpHeaders.AUTHORIZATION) String authHeader,
            @PathParam("id") Long id,
            Exam exam) {
        Claims claims = authenticateTeacher(authHeader);
        Long teacherId = claims.get("userId", Long.class);

        Optional<Exam> existing = examRepository.findById(id);
        if (existing.isEmpty()) {
            return notFound("Examen introuvable");
        }
        if (!existing.get().getTeacherId().equals(teacherId)) {
            return Response.status(Response.Status.FORBIDDEN)
                    .entity(Map.of("error", "Vous n'êtes pas autorisé à modifier cet examen"))
                    .build();
        }

        String validationError = validateExam(exam);
        if (validationError != null) {
            return badRequest(validationError);
        }

        exam.setId(id);
        exam.setTeacherId(teacherId);
        exam.setTeacherName(claims.get("name", String.class));

        ExamRepository.UpdateStatus status;
        try {
            status = examRepository.updateExam(exam);
        } catch (Exception e) {
            return Response.status(Response.Status.INTERNAL_SERVER_ERROR)
                    .entity(Map.of("error", "Opération impossible sur cet examen"))
                    .build();
        }

        return switch (status) {
            case NOT_FOUND -> notFound("Examen introuvable ou non autorisé");
            case LOCKED_BY_ATTEMPTS -> Response.status(Response.Status.CONFLICT)
                    .entity(Map.of("error", "Une tentative est en cours ou enregistrée. Dupliquez cet examen pour le modifier."))
                    .build();
            case UPDATED -> Response.ok(examRepository.findById(id).orElse(exam)).build();
        };
    }

    /** Régénère le code d'accès côté serveur et réactive l'accès. */
    @POST
    @Path("/{id}/regenerate-code")
    @Consumes(MediaType.WILDCARD)
    public Response regenerateAccessCode(
            @HeaderParam(HttpHeaders.AUTHORIZATION) String authHeader,
            @PathParam("id") Long id) {
        Claims claims = authenticateTeacher(authHeader);
        Long teacherId = claims.get("userId", Long.class);

        Optional<String> code = examRepository.regenerateAccessCode(id, teacherId);
        if (code.isEmpty()) {
            return notFound("Examen introuvable ou non autorisé");
        }
        return Response.ok(Map.of("accessCode", code.get(), "accessEnabled", examRepository.findById(id).map(Exam::getAccessEnabled).orElse(false))).build();
    }

    /** Active / désactive l'accès à un examen. */
    @PATCH
    @Path("/{id}/access")
    public Response setExamAccess(
            @HeaderParam(HttpHeaders.AUTHORIZATION) String authHeader,
            @PathParam("id") Long id,
            Map<String, Boolean> body) {
        Claims claims = authenticateTeacher(authHeader);
        Long teacherId = claims.get("userId", Long.class);

        Boolean enabled = body == null ? null : body.get("enabled");
        if (enabled == null) {
            return badRequest("Le champ 'enabled' est obligatoire");
        }

        boolean updated = examRepository.setAccessEnabled(id, teacherId, enabled);
        if (!updated) {
            return notFound("Examen introuvable ou non autorisé");
        }
        return Response.ok(Map.of("accessEnabled", enabled)).build();
    }

    @GET
    @Path("/my")
    public Response getTeacherExams(@HeaderParam(HttpHeaders.AUTHORIZATION) String authHeader) {
        Claims claims = authenticateTeacher(authHeader);
        Long teacherId = claims.get("userId", Long.class);
        List<Exam> exams = examRepository.findByTeacherId(teacherId);
        return Response.ok(exams).build();
    }

    @GET
    @Path("/{id}")
    public Response getExamById(
            @HeaderParam(HttpHeaders.AUTHORIZATION) String authHeader,
            @PathParam("id") Long id) {
        Claims claims = authenticateTeacher(authHeader);
        Optional<Exam> examOpt = examRepository.findById(id);
        if (examOpt.isEmpty()) {
            return Response.status(Response.Status.NOT_FOUND)
                    .entity(Map.of("error", "Examen introuvable"))
                    .build();
        }
        if (!examOpt.get().getTeacherId().equals(claims.get("userId", Long.class))) {
            return Response.status(Response.Status.FORBIDDEN)
                    .entity(Map.of("error", "Vous n'êtes pas autorisé à consulter cet examen"))
                    .build();
        }
        return Response.ok(examOpt.get()).build();
    }

    @DELETE
    @Path("/{id}")
    public Response deleteExam(@HeaderParam(HttpHeaders.AUTHORIZATION) String authHeader, @PathParam("id") Long id) {
        Claims claims = authenticateTeacher(authHeader);
        Long teacherId = claims.get("userId", Long.class);
        boolean deleted = examRepository.deleteExam(id, teacherId);
        if (!deleted) {
            return Response.status(Response.Status.NOT_FOUND)
                    .entity(Map.of("error", "Examen introuvable ou non autorisé"))
                    .build();
        }
        return Response.ok(Map.of("message", "Examen archivé avec succès")).build();
    }

    // ------------------------------------------------------------------
    // Validation et réponses d'erreur partagées (POST / PUT)
    // ------------------------------------------------------------------

    /** Retourne un message d'erreur, ou null si l'examen est valide. */
    private String validateExam(Exam exam) {
        if (exam == null || exam.getTitle() == null || exam.getTitle().trim().isEmpty()) {
            return "Le titre de l'examen est obligatoire";
        }

        if (exam.getQuestions() == null || exam.getQuestions().isEmpty()) {
            return "L'examen doit contenir au moins une question";
        }

        // Validate each question
        for (int i = 0; i < exam.getQuestions().size(); i++) {
            ExamQuestion q = exam.getQuestions().get(i);
            if (q == null || q.getQuestion() == null || q.getQuestion().trim().isEmpty()) {
                return "La question n°" + (i + 1) + " n'a pas de texte";
            }
            if (q.getOptions() == null || q.getOptions().size() < 2) {
                return "La question n°" + (i + 1) + " doit avoir au moins 2 options";
            }

            if (!"SINGLE".equals(q.getQuestionType()) && !"MULTIPLE".equals(q.getQuestionType()))
                return "Type de question invalide";
            if (q.getOptions().stream().anyMatch(o -> o == null || o.getOptionText() == null || o.getOptionText().isBlank()))
                return "Option vide";
            long correctCount = q.getOptions().stream().filter(QuestionOption::isCorrect).count();
            if (correctCount == 0) {
                return "La question n°" + (i + 1) + " doit avoir au moins une réponse correcte";
            }

            // Si le type est SINGLE mais plusieurs réponses sont cochées
            if ("SINGLE".equalsIgnoreCase(q.getQuestionType()) && correctCount > 1) {
                return "La question n°" + (i + 1) + " est à choix unique mais possède plusieurs réponses correctes";
            }

            if (!Double.isFinite(q.getPoints()) || q.getPoints() <= 0 || q.getPoints() > 999.9
                    || Math.rint(q.getPoints() * 10) != q.getPoints() * 10) {
                return "Barème positif avec une décimale maximum requis";
            }
        }

        return validateMetadata(exam);
    }

    /** Valide les métadonnées produit (Phase 1). */
    private String validateMetadata(Exam exam) {
        if (exam.getTargets() != null && exam.getTargets().stream().anyMatch(id -> id == null || !PROGRAMS.contains(id)))
            return "Filière inconnue";
        if (exam.getTitle().length() > 200 || (exam.getSubject() != null && exam.getSubject().length() > 120))
            return "Titre ou matière trop long";
        if (exam.getAccessMode() != null && !Set.of("code", "direct").contains(exam.getAccessMode()))
            return "Mode d’accès invalide";
        if (exam.getAutoSubmit() && exam.getDurationMinutes() == null && exam.getClosesAt() == null)
            return "Choisissez une durée ou une fermeture pour la remise automatique";
        if (exam.getMaxAttempts() != null && (exam.getMaxAttempts() < 1 || exam.getMaxAttempts() > 100))
            return "Le nombre de tentatives doit être compris entre 1 et 100";
        try {
            if (exam.getClosesAt() != null) {
                var close = java.time.LocalDateTime.parse(exam.getClosesAt());
                if (exam.getOpensAt() != null && !exam.getOpensAt().isBlank()
                        && !close.withSecond(0).withNano(0).isAfter(java.time.LocalDateTime.parse(exam.getOpensAt())))
                    return "La fermeture doit suivre l’ouverture";
                exam.setClosesAt(close.withSecond(0).withNano(0).toString());
            }
            if (exam.getPublishAt() != null)
                exam.setPublishAt(java.time.LocalDateTime.parse(exam.getPublishAt()).withSecond(0).withNano(0).toString());
        } catch (java.time.DateTimeException ex) { return "Date ou heure incorrecte"; }
        if (exam.getOpensAt() != null && !exam.getOpensAt().isBlank()) {
            try { java.time.LocalDateTime.parse(exam.getOpensAt()); }
            catch (java.time.DateTimeException invalid) { return "Date d’ouverture invalide"; }
        }
        if (exam.getStatus() != null && !exam.getStatus().isBlank()
                && !Set.of("draft", "published", "finished").contains(exam.getStatus().trim().toLowerCase())) {
            return "Statut d'examen invalide (attendu : draft, published ou finished)";
        }
        if (exam.getLanguage() != null && !exam.getLanguage().isBlank()
                && !Set.of("fr", "en").contains(exam.getLanguage().trim().toLowerCase())) {
            return "Langue invalide (attendu : fr ou en)";
        }
        if (exam.getMode() != null && !exam.getMode().isBlank()
                && !Set.of("manual", "ai").contains(exam.getMode().trim().toLowerCase())) {
            return "Mode de création invalide (attendu : manual ou ai)";
        }
        if (exam.getDurationMinutes() != null && (exam.getDurationMinutes() <= 0 || exam.getDurationMinutes() > 300)) {
            return "Durée attendue entre 1 et 300 minutes";
        }
        if (exam.getAccessCode() != null && !exam.getAccessCode().isBlank()
                && !exam.getAccessCode().trim().toUpperCase().matches("[A-Z0-9]{4,6}")) {
            return "Le code d'accès doit contenir entre 4 et 6 caractères alphanumériques";
        }
        return null;
    }

    private Response badRequest(String message) {
        return Response.status(Response.Status.BAD_REQUEST)
                .entity(Map.of("error", message))
                .build();
    }

    private Response notFound(String message) {
        return Response.status(Response.Status.NOT_FOUND)
                .entity(Map.of("error", message))
                .build();
    }
}
