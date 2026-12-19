package ma.ensiasd.evalia.ai;

import jakarta.json.Json;
import java.util.List;

public class GeminiContract {
    private static String envelope(String indices) {
        String text = """
            [{"question":"Q","options":["A","B","C","D"],"correctIndices":%s}]
            """.formatted(indices);
        return Json.createObjectBuilder().add("candidates", Json.createArrayBuilder()
                .add(Json.createObjectBuilder().add("content", Json.createObjectBuilder()
                .add("parts", Json.createArrayBuilder().add(Json.createObjectBuilder()
                .add("text", text)))))).build().toString();
    }

    public static void main(String[] args) {
        if (AiClient.selectModel(null, 1).equals(AiClient.selectModel(null, 2))
                || !"chosen".equals(AiClient.selectModel("chosen", 2))
                || !AiClient.transientFailure(503) || AiClient.transientFailure(429)
                || AiClient.transientFailure(403)) throw new AssertionError("Retry policy");
        String prompt = AiClient.buildPrompt("TEST", 5, "en", "L2", "hard", true);
        for (String term : List.of("TEST", "5 questions", "anglais", "L2", "hard", "deux ou trois")) {
            if (!prompt.contains(term)) throw new AssertionError(term);
        }
        if (AiClient.parseQuestions(envelope("[1]"), 1, false).get(0).correctIndex != 1)
            throw new AssertionError("Single");
        if (!AiClient.parseQuestions(envelope("[0,2]"), 1, true).get(0).correctIndices.equals(List.of(0, 2)))
            throw new AssertionError("Multiple");
        for (String indices : List.of("[1,1]", "[]", "[0]", "[0,4]", "[0,1,2,3]")) {
            try {
                AiClient.parseQuestions(envelope(indices), 1, true);
                throw new AssertionError(indices);
            } catch (IllegalArgumentException expected) {
                // Invalid response must be rejected.
            }
        }
        System.out.println("PASS Gemini contract, single, multiple, invalid responses");
    }
}
