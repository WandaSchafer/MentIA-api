/**
 * Capa de IA (IA-01): puerto {@code AiClient}, límites de costo y circuit breaker.
 *
 * <p>Desde E2-07 el agente propone la próxima sesión ({@link com.mentia.ai.SessionAgent} la pide y {@link com.mentia.ai.AgentProposalService} la guarda),
 * pero no decide: el motor la revisa con {@code engine.ProposalValidator} antes de usarla. Los consumidores
 * (generación de contenido por lotes, feedback en lenguaje natural) entran por {@link com.mentia.ai.GuardedAiService}
 * y deben tener un fallback para cuando lance {@link com.mentia.ai.AiUnavailableException}.
 */
package com.mentia.ai;
