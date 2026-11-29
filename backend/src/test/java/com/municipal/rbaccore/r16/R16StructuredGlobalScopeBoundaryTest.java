package com.municipal.rbaccore.r16;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.infrastructure.persistence.entity.*;
import com.municipal.rbaccore.infrastructure.persistence.repository.*;
import com.municipal.rbaccore.service.port.department.*;
import com.municipal.rbaccore.service.port.importing.ImportPlan;
import com.municipal.rbaccore.service.port.security.*;
import com.municipal.rbaccore.service.port.user.*;
import com.municipal.rbaccore.service.structured.security.*;
import com.municipal.rbaccore.shared.StructuredOrganizationFixture;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 核对并发修改和最后维护者保护。 */
class R16StructuredGlobalScopeBoundaryTest extends StructuredOrganizationFixture {
  /** 根来源不合法或无法覆盖全树时不能产生全局权限。 */
  @Test
  @DisplayName("TC-R16 结构化全局范围拒绝非根来源和不完整子树")
  void R16_rootSourceMustBeRootAndComplete() {
    DepartmentJpaRepository departments = mock(DepartmentJpaRepository.class);
    ImportSourceJpaRepository sources = mock(ImportSourceJpaRepository.class);
    DepartmentEntity root = department(1L, null, DepartmentType.HEADQUARTERS);
    ImportPlan.Organization row = new ImportPlan.Organization(2, "总公司", "负责人", "", "总公司", "root");
    when(sources.findByKindAndSourceKey(ImportSourceEntity.Kind.ORGANIZATION, "总公司"))
        .thenReturn(Optional.of(ImportSourceEntity.organization(row, "hash", "[]", root)));
    when(departments.subtreeIds(1L)).thenReturn(List.of(1L));
    when(departments.countByDeletedFalse()).thenReturn(2L);
    StructuredDepartmentScopeService scope =
        new StructuredDepartmentScopeService(departments, sources);
    CurrentIdentity actor = new CurrentIdentity(1L, "admin", 1L);
    assertFalse(scope.isGlobal(actor));
    root.moveTo(department(2L, null, DepartmentType.COMPANY));
    assertFalse(scope.isGlobal(actor));
  }
}
