package com.classchange.scheduling;

import java.time.LocalDate;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.classchange.identity.GroupMember;
import com.classchange.identity.GroupMembershipRepository;
import com.classchange.identity.SecondaryMembership;
import com.classchange.identity.StudentGroupRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AffectedStudentsService {

    private final ClassSessionRepository sessions;
    private final ClassSeriesRepository allSeries;
    private final StudentGroupRepository groups;
    private final GroupMembershipRepository memberships;

    AffectedStudentsService(ClassSessionRepository sessions, ClassSeriesRepository allSeries,
                            StudentGroupRepository groups, GroupMembershipRepository memberships) {
        this.sessions = sessions;
        this.allSeries = allSeries;
        this.groups = groups;
        this.memberships = memberships;
    }

    @Transactional(readOnly = true)
    public AffectedAudience forSession(UUID sessionId) {
        ClassSession session = sessions.findById(sessionId)
                .orElseThrow(() -> new UnknownSessionException(sessionId));
        ClassSeries series = allSeries.findById(session.getSeriesId())
                .orElseThrow(() -> new IllegalStateException(
                        "session " + sessionId + " points at a series that is not there"));

        Set<UUID> groupIds = series.getGroupIds();
        LocalDate on = session.getLocalDate();
        List<GroupMember> members = memberships.findMembersOfGroupsOn(groupIds, on);

        Map<UUID, Long> countByGroup = members.stream()
                .collect(Collectors.groupingBy(GroupMember::groupId, Collectors.counting()));

        List<AffectedGroup> affectedGroups = groups.findAllById(groupIds).stream()
                .map(group -> new AffectedGroup(group.getId(), group.getCode(),
                        countByGroup.getOrDefault(group.getId(), 0L).intValue()))
                .sorted(Comparator.comparing(AffectedGroup::code))
                .toList();

        List<AffectedStudent> recipients = members.stream()
                .map(member -> new AffectedStudent(member.studentId(), member.email()))
                .distinct()
                .sorted(Comparator.comparing(AffectedStudent::email))
                .toList();

        return new AffectedAudience(sessionId, on, affectedGroups, recipients);
    }

    @Transactional(readOnly = true)
    public Map<UUID, Set<UUID>> secondaryGroupsOf(Collection<UUID> studentIds,
                                                  Collection<UUID> exceptGroups,
                                                  LocalDate from, LocalDate to) {
        if (studentIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, Set<UUID>> elsewhere = new LinkedHashMap<>();
        for (SecondaryMembership membership
                : memberships.findOtherGroupsOf(studentIds, exceptGroups, from, to)) {
            elsewhere.computeIfAbsent(membership.studentId(), student -> new LinkedHashSet<>())
                    .add(membership.groupId());
        }
        return elsewhere;
    }
}
