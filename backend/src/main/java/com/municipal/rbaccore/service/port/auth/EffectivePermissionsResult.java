package com.municipal.rbaccore.service.port.auth;

import com.municipal.rbaccore.service.port.resource.SystemResult;
import java.util.List;

/** 有效权限并集与已授角色、相关应用的当前状态。 */
public record EffectivePermissionsResult(
    List<EffectivePermissionResult> permissions,
    List<EffectivePermissionSource> roles,
    List<SystemResult> applications) {}
