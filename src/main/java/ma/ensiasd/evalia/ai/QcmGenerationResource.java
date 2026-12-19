package ma.ensiasd.evalia.ai;

import jakarta.inject.Inject;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.EntityPart;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import java.io.IOException;
import java.io.InputStream;

@Path("/ai")
public class QcmGenerationResource {

    @Inject QcmGenerationService service;

    @POST
    @Path("/generate")
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    @Produces(MediaType.APPLICATION_JSON)
    public Response generate(@FormParam("file") EntityPart file,
                             @HeaderParam("Authorization") String auth,
                             @QueryParam("language") @DefaultValue("fr") String language,
                             @QueryParam("subject") @DefaultValue("") String subject,
                             @QueryParam("level") @DefaultValue("") String level,
                             @QueryParam("difficulty") @DefaultValue("medium") String difficulty,
                             @QueryParam("responseType") @DefaultValue("single") String type,
                             @QueryParam("nb") @DefaultValue("5") int nb) throws IOException {
        try {
            if (auth == null || !auth.startsWith("Bearer ")) return failure(401, "Connexion requise");
            String role = ma.ensiasd.evalia.auth.JwtUtil.validateToken(auth.substring(7)).get("role", String.class);
            if (!java.util.Set.of("TEACHER", "STUDENT").contains(role)) return failure(403, "Accès refusé");
        } catch (RuntimeException invalid) {
            return failure(401, "Session expirée");
        }
        if (file == null) return failure(400, "Fichier PDF requis");
        if (nb < 1 || nb > 10 || !java.util.Set.of("fr", "en").contains(language)
                || !java.util.Set.of("easy", "medium", "hard").contains(difficulty)
                || !java.util.Set.of("single", "multiple").contains(type)
                || subject.length() > 120 || subject.chars().anyMatch(Character::isISOControl)
                || level.length() > 160 || level.chars().anyMatch(Character::isISOControl))
            return failure(400, "Paramètres de génération invalides");
        try (InputStream in = file.getContent()) {
            byte[] bytes = in.readNBytes(20 * 1024 * 1024 + 1);
            if (bytes.length > 20 * 1024 * 1024) return failure(413, "PDF limité à 20 Mo");
            return Response.ok(service.generate(file.getFileName().orElse(""), new java.io.ByteArrayInputStream(bytes),
                    nb, language, level, difficulty, subject, type.equals("multiple"))).build();
        } catch (BadRequestException invalid) {
            return failure(400, invalid.getMessage());
        }
    }

    private Response failure(int status, String message) {
        return Response.status(status).type(MediaType.TEXT_PLAIN).entity(message).build();
    }
}
