package com.classchange.identity;

import java.util.UUID;

public record GroupMember(UUID groupId, String groupCode, UUID studentId, String email) {
}
