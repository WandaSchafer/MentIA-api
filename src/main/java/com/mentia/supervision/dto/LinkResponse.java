package com.mentia.supervision.dto;

import java.time.Instant;
import java.util.UUID;

/** Un vínculo activo visto desde un lado: {@code username} es el alias de la otra persona. */
public record LinkResponse(UUID linkId, String username, Instant since) {
}
