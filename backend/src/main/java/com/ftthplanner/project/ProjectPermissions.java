package com.ftthplanner.project;

import com.ftthplanner.auth.AuthUser;
import com.ftthplanner.user.RoleName;

/**
 * Who may do what with projects (all within the caller's organization):
 * <ul>
 *   <li>read: everyone</li>
 *   <li>create / edit: ADMIN, PLANNER — planning is a team activity, so any planner may edit</li>
 *   <li>delete: ADMIN, or the PLANNER who owns the project — deletion also wipes the network design</li>
 * </ul>
 */
public final class ProjectPermissions {

    private ProjectPermissions() {}

    public static boolean canCreate(AuthUser user) {
        return user.hasRole(RoleName.ADMIN) || user.hasRole(RoleName.PLANNER);
    }

    public static boolean canEdit(AuthUser user) {
        return canCreate(user);
    }

    public static boolean canDelete(AuthUser user, Project project) {
        if (user.hasRole(RoleName.ADMIN)) {
            return true;
        }
        return user.hasRole(RoleName.PLANNER)
                && project.getOwner() != null
                && project.getOwner().getId().equals(user.id());
    }
}
