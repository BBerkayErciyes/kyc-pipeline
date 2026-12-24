package core_backend.dto;

import core_backend.entity.Role;

/** The signed-in user. */
public record MeResponse(String email, Role role) {
}
