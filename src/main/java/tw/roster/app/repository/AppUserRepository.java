package tw.roster.app.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import tw.roster.app.domain.AppUser;

import java.util.List;
import java.util.Optional;

public interface AppUserRepository extends JpaRepository<AppUser, Long> {
    Optional<AppUser> findByUsernameIgnoreCase(String username);

    boolean existsByUsernameIgnoreCase(String username);

    boolean existsByDisplayName(String displayName);

    List<AppUser> findAllByOrderByRoleDescDisplayNameAsc();

    List<AppUser> findAllByBranchIdOrderByRoleDescDisplayNameAsc(Long branchId);
}
