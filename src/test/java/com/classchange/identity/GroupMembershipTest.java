package com.classchange.identity;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.classchange.support.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

@Transactional
class GroupMembershipTest extends AbstractIntegrationTest {

    private static final LocalDate ENROLLED = LocalDate.of(2026, 10, 1);
    private static final LocalDate WITHDRAWN = LocalDate.of(2026, 11, 15);
    private static final LocalDate AFTER_WITHDRAWAL = LocalDate.of(2026, 11, 20);

    @Autowired
    private StudentRepository students;

    @Autowired
    private StudentGroupRepository groups;

    @Autowired
    private GroupMembershipRepository memberships;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void withdrawnStudentIsNotAMemberAfterTheLastDay() {
        Student ada = students.save(new Student("ada@example.edu"));
        StudentGroup cs2a = groups.save(new StudentGroup("CS-2A", UUID.randomUUID(), 30));
        memberships.save(new GroupMembership(ada, cs2a, ENROLLED, WITHDRAWN));

        assertThat(memberships.findMembersOfGroupsOn(List.of(cs2a.getId()), AFTER_WITHDRAWAL)).isEmpty();
    }

    @Test
    void theLastDayOfMembershipStillCountsAsMembership() {
        Student ada = students.save(new Student("ada.boundary@example.edu"));
        StudentGroup cs2a = groups.save(new StudentGroup("CS-2A", UUID.randomUUID(), 30));
        memberships.save(new GroupMembership(ada, cs2a, ENROLLED, WITHDRAWN));

        assertThat(memberships.findMembersOfGroupsOn(List.of(cs2a.getId()), WITHDRAWN))
                .extracting(GroupMember::email)
                .containsExactly("ada.boundary@example.edu");
    }

    @Test
    void aStudentInTwoGroupsIsReportedOncePerGroup() {
        Student grace = students.save(new Student("grace@example.edu"));
        UUID term = UUID.randomUUID();
        StudentGroup cs2a = groups.save(new StudentGroup("CS-2A", term, 30));
        StudentGroup cs2b = groups.save(new StudentGroup("CS-2B", term, 25));
        memberships.save(new GroupMembership(grace, cs2a, ENROLLED, null));
        memberships.save(new GroupMembership(grace, cs2b, ENROLLED, null));

        assertThat(memberships.findMembersOfGroupsOn(List.of(cs2a.getId(), cs2b.getId()), AFTER_WITHDRAWAL))
                .extracting(GroupMember::groupCode, GroupMember::email)
                .containsExactly(tuple("CS-2A", "grace@example.edu"), tuple("CS-2B", "grace@example.edu"));
    }

    @Test
    void openEndedMembershipIsStillActive() {
        Student linus = students.save(new Student("linus@example.edu"));
        StudentGroup cs2a = groups.save(new StudentGroup("CS-2A", UUID.randomUUID(), 30));
        memberships.save(new GroupMembership(linus, cs2a, ENROLLED, null));

        assertThat(memberships.findMembersOfGroupsOn(List.of(cs2a.getId()), LocalDate.of(2027, 6, 1)))
                .extracting(GroupMember::email)
                .containsExactly("linus@example.edu");
    }

    @Test
    void theSameEnrolmentCannotBeRecordedTwice() {
        Student ada = students.save(new Student("ada.duplicate@example.edu"));
        StudentGroup cs2a = groups.save(new StudentGroup("CS-2A", UUID.randomUUID(), 30));
        memberships.saveAndFlush(new GroupMembership(ada, cs2a, ENROLLED, null));

        assertThatThrownBy(() -> memberships.saveAndFlush(new GroupMembership(ada, cs2a, ENROLLED, WITHDRAWN)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void theRecipientLookupIsIndexed() {
        List<String> definitions = jdbc.queryForList(
                "SELECT indexdef FROM pg_indexes WHERE tablename = 'group_membership'", String.class);

        assertThat(definitions).anyMatch(d -> d.contains("(group_id, valid_from, valid_to)"));
    }

    @Test
    void membershipRangeIncludesBothEndpoints() {
        GroupMembership closed = new GroupMembership(null, null, ENROLLED, WITHDRAWN);

        assertThat(closed.isActiveOn(ENROLLED.minusDays(1))).isFalse();
        assertThat(closed.isActiveOn(ENROLLED)).isTrue();
        assertThat(closed.isActiveOn(WITHDRAWN)).isTrue();
        assertThat(closed.isActiveOn(WITHDRAWN.plusDays(1))).isFalse();
    }
}
