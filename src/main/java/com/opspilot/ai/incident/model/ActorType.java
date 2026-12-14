package com.opspilot.ai.incident.model;

/**
 * Identifies the category of actor responsible for an incident lifecycle event,
 * supporting clear audit trails across human engineers, AI agents, and system jobs.
 */
public enum ActorType {

    /**
     * A human operator, engineer, SRE, or incident commander.
     */
    HUMAN,

    /**
     * An automated AI investigation or triage agent acting within permitted policies.
     */
    AI_AGENT,

    /**
     * An internal platform process, scheduler, or automated system integration.
     */
    SYSTEM
}
