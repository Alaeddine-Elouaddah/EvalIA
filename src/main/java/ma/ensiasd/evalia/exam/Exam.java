package ma.ensiasd.evalia.exam;

import java.util.ArrayList;
import java.util.List;

public class Exam {
    private String savedAnswers;
    public String getSavedAnswers() { return savedAnswers; }
    public void setSavedAnswers(String value) { savedAnswers = value; }

    private String closesAt;
    public String getClosesAt() { return closesAt; }
    public void setClosesAt(String value) { closesAt = value; }
    private String publishAt;
    public String getPublishAt() { return publishAt; }
    public void setPublishAt(String value) { publishAt = value; }
    private Integer maxAttempts;
    public Integer getMaxAttempts() { return maxAttempts; }
    public void setMaxAttempts(Integer value) { maxAttempts = value; }
    private boolean shuffleOptions;
    public boolean getShuffleOptions() { return shuffleOptions; }
    public void setShuffleOptions(boolean value) { shuffleOptions = value; }
    private boolean autoSubmit;
    public boolean getAutoSubmit() { return autoSubmit; }
    public void setAutoSubmit(boolean value) { autoSubmit = value; }
    private Long id;
    private String title;
    private String description;
    private Long teacherId;
    private String teacherName;
    private String createdAt;
    private List<ExamQuestion> questions = new ArrayList<>();

    // --- Métadonnées produit (Phase 1) ---
    private String subject;
    private String status;              // "draft" | "published" | "finished"
    private String accessCode;
    private Boolean accessEnabled;
    private Integer durationMinutes;
    private String opensAt;             // ISO local : "yyyy-MM-ddTHH:mm"
    private String language;            // "fr" | "en"
    private String mode;                // "manual" | "ai"
    private List<String> targets;
    private Boolean revealResults;
    private Boolean randomizeQuestions;
    private int participants;           // calculé (COUNT DISTINCT student_id), lecture seule
    private String sessionId;
    private Long remainingSeconds;
    public String getSessionId() { return sessionId; }
    public void setSessionId(String value) { sessionId = value; }
    public Long getRemainingSeconds() { return remainingSeconds; }
    public void setRemainingSeconds(Long value) { remainingSeconds = value; }

    private String accessMode;          // "code" | "direct"

    public Exam() {}

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public Long getTeacherId() {
        return teacherId;
    }

    public void setTeacherId(Long teacherId) {
        this.teacherId = teacherId;
    }

    public String getTeacherName() {
        return teacherName;
    }

    public void setTeacherName(String teacherName) {
        this.teacherName = teacherName;
    }

    public String getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(String createdAt) {
        this.createdAt = createdAt;
    }

    public List<ExamQuestion> getQuestions() {
        return questions;
    }

    public void setQuestions(List<ExamQuestion> questions) {
        this.questions = questions;
    }

    public String getSubject() {
        return subject;
    }

    public void setSubject(String subject) {
        this.subject = subject;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getAccessCode() {
        return accessCode;
    }

    public void setAccessCode(String accessCode) {
        this.accessCode = accessCode;
    }

    public Boolean getAccessEnabled() {
        return accessEnabled;
    }

    public void setAccessEnabled(Boolean accessEnabled) {
        this.accessEnabled = accessEnabled;
    }

    public Integer getDurationMinutes() {
        return durationMinutes;
    }

    public void setDurationMinutes(Integer durationMinutes) {
        this.durationMinutes = durationMinutes;
    }

    public String getOpensAt() {
        return opensAt;
    }

    public void setOpensAt(String opensAt) {
        this.opensAt = opensAt;
    }

    public String getLanguage() {
        return language;
    }

    public void setLanguage(String language) {
        this.language = language;
    }

    public String getMode() {
        return mode;
    }

    public void setMode(String mode) {
        this.mode = mode;
    }

    public List<String> getTargets() {
        return targets;
    }

    public void setTargets(List<String> targets) {
        this.targets = targets;
    }

    public Boolean getRevealResults() {
        return revealResults;
    }

    public void setRevealResults(Boolean revealResults) {
        this.revealResults = revealResults;
    }

    public Boolean getRandomizeQuestions() {
        return randomizeQuestions;
    }

    public void setRandomizeQuestions(Boolean randomizeQuestions) {
        this.randomizeQuestions = randomizeQuestions;
    }

    public int getParticipants() {
        return participants;
    }

    public void setParticipants(int participants) {
        this.participants = participants;
    }

    public String getAccessMode() {
        return accessMode;
    }

    public void setAccessMode(String accessMode) {
        this.accessMode = accessMode;
    }
}
