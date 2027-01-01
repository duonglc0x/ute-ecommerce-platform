package com.ute.utecommerce.repository;

import com.ute.utecommerce.entity.UserRole;
import com.ute.utecommerce.entity.UserRoleId;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRoleRepository extends JpaRepository<UserRole, UserRoleId> {

    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = "role")
    List<UserRole> findByUser_Id(Long userId);

    @org.springframework.data.jpa.repository.Query("""
            select count(g) from UserRole g where g.role.name = 'ADMIN'
              and g.user.status = ACTIVE and g.user.emailVerified = true
            """)
    long countActiveAdmins();

    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = "role")
    List<UserRole> findByUser_IdIn(java.util.Collection<Long> ids);

    boolean existsByUser_IdAndRole_Name(Long userId, String roleName);
}
