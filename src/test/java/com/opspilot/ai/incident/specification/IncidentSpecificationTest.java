package com.opspilot.ai.incident.specification;

import com.opspilot.ai.incident.model.Incident;
import com.opspilot.ai.incident.model.IncidentStatus;
import com.opspilot.ai.incident.model.Severity;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.data.jpa.domain.Specification;

import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyChar;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class IncidentSpecificationTest {

    private Root<Incident> root;
    private CriteriaQuery<?> query;
    private CriteriaBuilder criteriaBuilder;
    private Predicate expectedPredicate;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        root = mock(Root.class);
        query = mock(CriteriaQuery.class);
        criteriaBuilder = mock(CriteriaBuilder.class);
        expectedPredicate = mock(Predicate.class);
    }

    @Test
    void shouldBuildPartialLikePredicateForTitle() {

        Path<String> titlePath = mockPath();
        Expression<String> loweredTitle = mockExpression();

        when(root.<String>get("title")).thenReturn(titlePath);
        when(criteriaBuilder.lower(titlePath)).thenReturn(loweredTitle);
        when(criteriaBuilder.like(loweredTitle, "%database%", '\\'))
                .thenReturn(expectedPredicate);

        Specification<Incident> specification =
                IncidentSpecification.hasTitle("Database");

        Predicate result = specification.toPredicate(root, query, criteriaBuilder);

        assertSame(expectedPredicate, result);
        verify(criteriaBuilder).lower(titlePath);
        verify(criteriaBuilder).like(loweredTitle, "%database%", '\\');
    }

    @ParameterizedTest
    @ValueSource(strings = {"database", "DATABASE", "DaTaBaSe"})
    void shouldNormalizeTitleCaseInsensitively(String searchTerm) {

        Path<String> titlePath = mockPath();
        Expression<String> loweredTitle = mockExpression();

        when(root.<String>get("title")).thenReturn(titlePath);
        when(criteriaBuilder.lower(titlePath)).thenReturn(loweredTitle);
        when(criteriaBuilder.like(loweredTitle, "%database%", '\\'))
                .thenReturn(expectedPredicate);

        Specification<Incident> specification =
                IncidentSpecification.hasTitle(searchTerm);

        Predicate result = specification.toPredicate(root, query, criteriaBuilder);

        assertSame(expectedPredicate, result);
        verify(criteriaBuilder).like(loweredTitle, "%database%", '\\');
    }

    @Test
    void shouldTrimLeadingAndTrailingWhitespaceFromTitle() {

        Path<String> titlePath = mockPath();
        Expression<String> loweredTitle = mockExpression();

        when(root.<String>get("title")).thenReturn(titlePath);
        when(criteriaBuilder.lower(titlePath)).thenReturn(loweredTitle);
        when(criteriaBuilder.like(loweredTitle, "%database%", '\\'))
                .thenReturn(expectedPredicate);

        Specification<Incident> specification =
                IncidentSpecification.hasTitle("   Database   ");

        Predicate result = specification.toPredicate(root, query, criteriaBuilder);

        assertSame(expectedPredicate, result);
        verify(criteriaBuilder).like(loweredTitle, "%database%", '\\');
    }

    @Test
    void shouldLowercaseTitleUsingRootLocale() {

        Locale originalLocale = Locale.getDefault();
        try {
            // In Turkish locale, "I".toLowerCase() produces dotless 'ı' (\u0131),
            // whereas Locale.ROOT produces standard ASCII 'i'.
            Locale.setDefault(Locale.forLanguageTag("tr-TR"));

            Path<String> titlePath = mockPath();
            Expression<String> loweredTitle = mockExpression();

            when(root.<String>get("title")).thenReturn(titlePath);
            when(criteriaBuilder.lower(titlePath)).thenReturn(loweredTitle);
            when(criteriaBuilder.like(loweredTitle, "%incident%", '\\'))
                    .thenReturn(expectedPredicate);

            Specification<Incident> specification =
                    IncidentSpecification.hasTitle("INCIDENT");

            Predicate result = specification.toPredicate(root, query, criteriaBuilder);

            assertSame(expectedPredicate, result);
            verify(criteriaBuilder).like(loweredTitle, "%incident%", '\\');
        } finally {
            Locale.setDefault(originalLocale);
        }
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t\n"})
    void shouldReturnConjunctionWhenTitleIsNullEmptyOrWhitespace(String blankTitle) {

        when(criteriaBuilder.conjunction()).thenReturn(expectedPredicate);

        Specification<Incident> specification =
                IncidentSpecification.hasTitle(blankTitle);

        Predicate result = specification.toPredicate(root, query, criteriaBuilder);

        assertSame(expectedPredicate, result);
        verify(criteriaBuilder).conjunction();
        verify(criteriaBuilder, never()).lower(any());
        verify(criteriaBuilder, never()).like(any(), anyString(), anyChar());
    }

    @Test
    void shouldEscapeLiteralPercentCharacterInTitle() {

        Path<String> titlePath = mockPath();
        Expression<String> loweredTitle = mockExpression();

        when(root.<String>get("title")).thenReturn(titlePath);
        when(criteriaBuilder.lower(titlePath)).thenReturn(loweredTitle);
        when(criteriaBuilder.like(loweredTitle, "%100\\% cpu%", '\\'))
                .thenReturn(expectedPredicate);

        Specification<Incident> specification =
                IncidentSpecification.hasTitle("100% CPU");

        Predicate result = specification.toPredicate(root, query, criteriaBuilder);

        assertSame(expectedPredicate, result);
        verify(criteriaBuilder).like(loweredTitle, "%100\\% cpu%", '\\');
    }

    @Test
    void shouldEscapeLiteralUnderscoreCharacterInTitle() {

        Path<String> titlePath = mockPath();
        Expression<String> loweredTitle = mockExpression();

        when(root.<String>get("title")).thenReturn(titlePath);
        when(criteriaBuilder.lower(titlePath)).thenReturn(loweredTitle);
        when(criteriaBuilder.like(loweredTitle, "%db\\_pool\\_error%", '\\'))
                .thenReturn(expectedPredicate);

        Specification<Incident> specification =
                IncidentSpecification.hasTitle("db_pool_error");

        Predicate result = specification.toPredicate(root, query, criteriaBuilder);

        assertSame(expectedPredicate, result);
        verify(criteriaBuilder).like(loweredTitle, "%db\\_pool\\_error%", '\\');
    }

    @Test
    void shouldEscapeLiteralBackslashCharacterInTitle() {

        Path<String> titlePath = mockPath();
        Expression<String> loweredTitle = mockExpression();

        when(root.<String>get("title")).thenReturn(titlePath);
        when(criteriaBuilder.lower(titlePath)).thenReturn(loweredTitle);
        when(criteriaBuilder.like(loweredTitle, "%c:\\\\logs\\\\app%", '\\'))
                .thenReturn(expectedPredicate);

        Specification<Incident> specification =
                IncidentSpecification.hasTitle("C:\\logs\\app");

        Predicate result = specification.toPredicate(root, query, criteriaBuilder);

        assertSame(expectedPredicate, result);
        verify(criteriaBuilder).like(loweredTitle, "%c:\\\\logs\\\\app%", '\\');
    }

    @Test
    void shouldBuildEqualityPredicateForSeverity() {

        Path<Object> severityPath = mockPath();
        when(root.get("severity")).thenReturn(severityPath);
        when(criteriaBuilder.equal(severityPath, Severity.P1))
                .thenReturn(expectedPredicate);

        Specification<Incident> specification =
                IncidentSpecification.hasSeverity(Severity.P1);

        Predicate result = specification.toPredicate(root, query, criteriaBuilder);

        assertSame(expectedPredicate, result);
        verify(criteriaBuilder).equal(severityPath, Severity.P1);
    }

    @Test
    void shouldBuildEqualityPredicateForStatus() {

        Path<Object> statusPath = mockPath();
        when(root.get("status")).thenReturn(statusPath);
        when(criteriaBuilder.equal(statusPath, IncidentStatus.INVESTIGATING))
                .thenReturn(expectedPredicate);

        Specification<Incident> specification =
                IncidentSpecification.hasStatus(IncidentStatus.INVESTIGATING);

        Predicate result = specification.toPredicate(root, query, criteriaBuilder);

        assertSame(expectedPredicate, result);
        verify(criteriaBuilder).equal(statusPath, IncidentStatus.INVESTIGATING);
    }

    @Test
    void shouldBuildEqualityPredicateForAssigneeName() {

        Path<Object> assigneePath = mockPath();
        when(root.get("assigneeName")).thenReturn(assigneePath);
        when(criteriaBuilder.equal(assigneePath, "Aslam"))
                .thenReturn(expectedPredicate);

        Specification<Incident> specification =
                IncidentSpecification.hasAssigneeName("Aslam");

        Predicate result = specification.toPredicate(root, query, criteriaBuilder);

        assertSame(expectedPredicate, result);
        verify(criteriaBuilder).equal(assigneePath, "Aslam");
    }

    @Test
    void shouldBuildIsNullPredicateForActiveSpecification() {

        Path<Object> archivedAtPath = mockPath();
        when(root.get("archivedAt")).thenReturn(archivedAtPath);
        when(criteriaBuilder.isNull(archivedAtPath))
                .thenReturn(expectedPredicate);

        Specification<Incident> specification = IncidentSpecification.isActive();

        Predicate result = specification.toPredicate(root, query, criteriaBuilder);

        assertSame(expectedPredicate, result);
        verify(criteriaBuilder).isNull(archivedAtPath);
    }

    @Test
    void shouldBuildIsNotNullPredicateForArchivedSpecification() {

        Path<Object> archivedAtPath = mockPath();
        when(root.get("archivedAt")).thenReturn(archivedAtPath);
        when(criteriaBuilder.isNotNull(archivedAtPath))
                .thenReturn(expectedPredicate);

        Specification<Incident> specification = IncidentSpecification.isArchived();

        Predicate result = specification.toPredicate(root, query, criteriaBuilder);

        assertSame(expectedPredicate, result);
        verify(criteriaBuilder).isNotNull(archivedAtPath);
    }

    @SuppressWarnings("unchecked")
    private <T> Path<T> mockPath() {
        return mock(Path.class);
    }

    @SuppressWarnings("unchecked")
    private <T> Expression<T> mockExpression() {
        return mock(Expression.class);
    }
}
