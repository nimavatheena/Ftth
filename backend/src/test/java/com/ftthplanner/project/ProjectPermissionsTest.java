package com.ftthplanner.project;

import static org.assertj.core.api.Assertions.assertThat;

import com.ftthplanner.auth.AuthUser;
import com.ftthplanner.organization.Organization;
import com.ftthplanner.user.RoleName;
import com.ftthplanner.user.User;
import java.lang.reflect.Field;
import java.util.EnumSet;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ProjectPermissionsTest {

    private static final UUID ORG = UUID.randomUUID();

    private static AuthUser user(UUID id, RoleName... roles) {
        return new AuthUser(id, "x@example.com", ORG, roles.length == 0
                ? EnumSet.noneOf(RoleName.class) : EnumSet.of(roles[0], roles));
    }

    private static Project ownedBy(UUID ownerId) throws Exception {
        User owner = new User(new Organization("o"), "Owner", "o@example.com", "h", true);
        Field id = User.class.getDeclaredField("id");
        id.setAccessible(true);
        id.set(owner, ownerId);
        Project p = new Project(ORG);
        p.setOwner(owner);
        return p;
    }

    @Test
    void createAndEditAreForAdminsAndPlanners() {
        assertThat(ProjectPermissions.canCreate(user(UUID.randomUUID(), RoleName.ADMIN))).isTrue();
        assertThat(ProjectPermissions.canEdit(user(UUID.randomUUID(), RoleName.PLANNER))).isTrue();
        assertThat(ProjectPermissions.canEdit(user(UUID.randomUUID(), RoleName.SURVEYOR))).isFalse();
        assertThat(ProjectPermissions.canCreate(user(UUID.randomUUID(), RoleName.VIEWER))).isFalse();
    }

    @Test
    void deleteIsForAdminsOrTheOwningPlanner() throws Exception {
        UUID me = UUID.randomUUID();
        assertThat(ProjectPermissions.canDelete(user(me, RoleName.PLANNER), ownedBy(me))).isTrue();
        assertThat(ProjectPermissions.canDelete(user(me, RoleName.PLANNER), ownedBy(UUID.randomUUID()))).isFalse();
        assertThat(ProjectPermissions.canDelete(user(me, RoleName.ADMIN), ownedBy(UUID.randomUUID()))).isTrue();
        assertThat(ProjectPermissions.canDelete(user(me, RoleName.VIEWER), ownedBy(me))).isFalse();
        assertThat(ProjectPermissions.canDelete(user(me, RoleName.PLANNER), new Project(ORG))).isFalse();
    }
}
