package com.ute.utecommerce.repository;

import com.ute.utecommerce.entity.UserRole;
import com.ute.utecommerce.entity.UserRoleId;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRoleRepository extends JpaRepository<UserRole, UserRoleId> {

    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = "role")
    List<UserRole> findByUser_Id(Long userId);

    boolean existsByUser_IdAndRole_Name(Long userId, String roleName);
}
