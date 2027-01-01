package com.ute.utecommerce.repository;

import com.ute.utecommerce.entity.Role;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RoleRepository extends JpaRepository<Role, Long> {

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    Optional<Role> findLockedByName(String name);

    Optional<Role> findByName(String name);

    boolean existsByName(String name);
}
