package com.roysitumorang.busify.models;

import com.roysitumorang.busify.helper.ApplicationException;
import java.util.UUID;

/** Who sent the request. {@code employeeId} is null for an account without an employee. */
public record CurrentUser(UUID id, Role role, UUID employeeId, UUID tokenId) {
    /** The employee behind the account, for "my attendance", "my leaves" and "my trips". */
    public UUID requireEmployeeId() {
        if (employeeId == null) {
            throw ApplicationException.ruleBroken("your account isn't linked to an employee");
        }
        return employeeId;
    }
}
