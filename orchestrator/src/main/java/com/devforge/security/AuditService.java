package com.devforge.security;

import com.devforge.domain.AuditEvent;
import com.devforge.repository.AuditEventRepository;
import org.springframework.stereotype.Service;

@Service
public class AuditService {
    private final AuditEventRepository auditRepository;

    public AuditService(AuditEventRepository auditRepository) {
        this.auditRepository = auditRepository;
    }

    public void record(String actor, String action, String resourceType, String resourceId, String detailsJson) {
        AuditEvent ev = new AuditEvent();
        ev.setActor(actor == null || actor.isBlank() ? "system" : actor);
        ev.setAction(action);
        ev.setResourceType(resourceType);
        ev.setResourceId(resourceId);
        ev.setDetailsJson(SecretRedactor.redact(detailsJson));
        auditRepository.save(ev);
    }
}
