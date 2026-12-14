package com.opspilot.ai.incident.specification;
import com.opspilot.ai.incident.model.Incident;
import com.opspilot.ai.incident.model.IncidentStatus;
import com.opspilot.ai.incident.model.Severity;
import org.springframework.data.jpa.domain.Specification;

import java.util.Locale;

public class IncidentSpecification {

    public static Specification<Incident> hasSeverity(Severity severity) {

        return (root, query, criteriaBuilder) ->
                criteriaBuilder.equal(root.get("severity"), severity);
    }

    public static Specification<Incident> hasStatus(IncidentStatus status) {

        return (root, query, criteriaBuilder) ->
                criteriaBuilder.equal(root.get("status"), status);
    }

    public static Specification<Incident> hasAssigneeName(String assigneeName) {

        return (root, query, criteriaBuilder) ->
                criteriaBuilder.equal(root.get("assigneeName"), assigneeName);
    }



    private static String escapeLikePattern(String value) {

        return value
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
    }

    public static Specification<Incident> hasTitle(String title) {

        return (root, query, criteriaBuilder) -> {

            if (title == null || title.isBlank()) {
                return criteriaBuilder.conjunction();
            }

            String escapedTitle = escapeLikePattern(
                    title.trim().toLowerCase(Locale.ROOT)
            );

            String pattern = "%" + escapedTitle + "%";

            return criteriaBuilder.like(
                    criteriaBuilder.lower(root.get("title")),
                    pattern,
                    '\\'
            );
        };
    }

    public static Specification<Incident> isActive() {
        return (root, query, criteriaBuilder) ->
                criteriaBuilder.isNull(root.get("archivedAt"));
    }

    public static Specification<Incident> isArchived() {
        return (root, query, criteriaBuilder) ->
                criteriaBuilder.isNotNull(root.get("archivedAt"));
    }

}
