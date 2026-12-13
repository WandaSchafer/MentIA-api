package com.mentia.session;

import java.text.Normalizer;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import com.mentia.ai.AiPurpose;
import com.mentia.ai.AiRequest;
import com.mentia.ai.GuardedAiService;
import com.mentia.catalog.CatalogService;
import com.mentia.session.dto.SessionResultResponse;
import com.mentia.session.dto.SessionResultResponse.Feedback;
import com.mentia.session.dto.SessionResultResponse.FeedbackSource;

import jakarta.annotation.PreDestroy;

/**
 * Feedback de una línea al terminar la sesión (E2-17). Primero arma el texto con reglas ({@link FeedbackComposer});
 * si la IA está prendida le pide que lo diga con otras palabras, con un tiempo máximo corto. Si la IA falla, tarda,
 * se pasa del tope o devuelve algo que no pasa los chequeos, queda el texto de las reglas.
 *
 * <p>Se llama al cerrar la sesión, es decir entre sesiones. Al proveedor solo se le manda el texto de las reglas
 * (área y nivel), nunca IDs ni datos de la persona. El feedback no cambia nada del entrenamiento.
 */
@Service
public class SessionFeedbackService {

    private static final Logger log = LoggerFactory.getLogger(SessionFeedbackService.class);

    /**
     * Raíces de términos clínicos o de comparación que el texto de la IA no puede traer (reglas 2 y 5). Se comparan
     * sin tildes y en minúscula; van como raíces para que este archivo no use los términos prohibidos.
     */
    static final List<String> FORBIDDEN = List.of("diagnos", "defici", "capacidad", "cognitiv", "deterior",
            "trastorno", "paciente", "terapia", "tratamiento", "otras personas", "otros usuarios", "promedio",
            "percentil", "ranking");

    private static final Pattern DIGITS = Pattern.compile("\\d+");

    private static final String SYSTEM_PROMPT = """
            Escribís una sola línea de feedback para una app de entrenamiento con juegos. Español rioplatense, con voseo, \
            tono cálido y breve, sin emojis. No uses términos clínicos ni de salud, no compares con otras personas y no \
            agregues datos que no estén en el mensaje. Respondé solo con la línea.""";

    private final SessionProperties.Feedback properties;
    private final FeedbackComposer composer;
    private final CatalogService catalogService;
    private final ObjectProvider<GuardedAiService> ai;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    public SessionFeedbackService(SessionProperties sessionProperties, CatalogService catalogService,
            ObjectProvider<GuardedAiService> ai) {
        this.properties = sessionProperties.feedback();
        this.composer = new FeedbackComposer(properties.accuracyDeltaMin());
        this.catalogService = catalogService;
        this.ai = ai;
    }

    public Feedback feedback(UUID userId, SessionResultResponse result) {
        Map<String, String> names = new HashMap<>();
        catalogService.activeCategories().forEach(c -> names.put(c.code(), c.name()));
        Feedback rules = composer.compose(result, names);
        GuardedAiService service = properties.useAi() ? ai.getIfAvailable() : null;
        if (service == null) {
            return rules;
        }
        AiRequest request = new AiRequest(SYSTEM_PROMPT,
                "Decí esto con otras palabras, en una línea de hasta " + properties.maxChars() + " caracteres: \""
                        + rules.text() + "\"",
                properties.maxTokens());
        try {
            String text = CompletableFuture
                    .supplyAsync(() -> service.generate(AiPurpose.USER_FEEDBACK, request, userId).text(), executor)
                    .get(properties.aiTimeout().toMillis(), TimeUnit.MILLISECONDS);
            String line = clean(text);
            if (acceptable(line, rules.text(), properties.maxChars())) {
                return new Feedback(line, rules.kind(), FeedbackSource.AI);
            }
            log.info("Feedback de IA descartado por no pasar los chequeos (kind={})", rules.kind());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            log.info("Feedback con reglas: la IA no respondió a tiempo o falló ({})", e.getClass().getSimpleName());
        }
        return rules;
    }

    /** Saca comillas y espacios de los bordes. */
    static String clean(String text) {
        if (text == null) {
            return "";
        }
        return text.strip().replaceAll("^[\"'«“]+|[\"'»”]+$", "").strip();
    }

    /**
     * Una sola línea, no vacía, dentro del largo, sin términos prohibidos y sin números que no estén en el texto de
     * las reglas (para que no invente datos).
     */
    static boolean acceptable(String line, String rulesText, int maxChars) {
        if (line.isBlank() || line.length() > maxChars || line.contains("\n") || line.contains("\r")) {
            return false;
        }
        String lower = Normalizer.normalize(line, Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT);
        if (FORBIDDEN.stream().anyMatch(lower::contains)) {
            return false;
        }
        Matcher numbers = DIGITS.matcher(line);
        while (numbers.find()) {
            if (!DIGITS.matcher(rulesText).results().anyMatch(m -> m.group().equals(numbers.group()))) {
                return false;
            }
        }
        return true;
    }

    @PreDestroy
    void shutdown() {
        executor.shutdownNow();
    }
}
