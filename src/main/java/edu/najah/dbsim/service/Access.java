package edu.najah.dbsim.service;

import edu.najah.dbsim.model.AppUser;
import edu.najah.dbsim.model.Simulation;
import edu.najah.dbsim.model.UserRole;
import jakarta.persistence.EntityManager;

/** Who may see and change what. */
final class Access {

    private Access() {
    }

    static boolean isAdmin(AppUser user) {
        return user.getRole() == UserRole.ADMIN;
    }

    static boolean mayPublish(AppUser user) {
        return user.getRole() != UserRole.STUDENT;
    }

    static boolean mayEdit(AppUser user, Simulation simulation) {
        return isAdmin(user) || simulation.getOwner().getUserId().equals(user.getUserId());
    }

    /** Finds a simulation that the user may see. */
    static Simulation visible(EntityManager em, AppUser user, int simulationId) {
        Simulation simulation = em.find(Simulation.class, simulationId);
        if (simulation == null || !(simulation.isPublic() || mayEdit(user, simulation))) {
            throw new UserException("This simulation does not exist, or you may not open it.");
        }
        return simulation;
    }

    /** Finds a simulation that the user may change. */
    static Simulation editable(EntityManager em, AppUser user, int simulationId) {
        Simulation simulation = visible(em, user, simulationId);
        if (!mayEdit(user, simulation)) {
            throw new UserException("Only the owner can change this simulation.");
        }
        return simulation;
    }
}
