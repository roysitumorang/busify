package com.roysitumorang.busify.router;

import com.roysitumorang.busify.models.Role;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

/** Who may call a route. An owner may call every route. */
public record Access(boolean isPublic, Set<Role> roles) {
    /** Anyone, without signing in. */
    public static final Access PUBLIC = new Access(true, Set.of());
    /** Every signed-in user. */
    public static final Access SIGNED_IN = new Access(false, Set.of(Role.values()));
    public static final Access OWNER = only();

    /** These roles, and an owner. */
    public static Access only(Role... roles) {
        return new Access(false, Set.of(roles));
    }

    public boolean allows(Role role) {
        return role == Role.OWNER || roles.contains(role);
    }

    /** For the list of routes: "public", "everyone signed in", or the roles. */
    public String describe() {
        if (isPublic) {
            return "public";
        }
        if (roles.size() == Role.values().length) {
            return "everyone signed in";
        }
        return Arrays.stream(Role.values()).filter(this::allows).map(Role::value).collect(Collectors.joining(", "));
    }
}
