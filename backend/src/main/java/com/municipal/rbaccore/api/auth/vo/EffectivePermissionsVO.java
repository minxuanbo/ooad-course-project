package com.municipal.rbaccore.api.auth.vo;

import com.municipal.rbaccore.api.resource.vo.SystemVO;
import java.util.List;

/** 有效权限并集及独立展示的角色与应用状态。 */
public record EffectivePermissionsVO(
    List<EffectivePermissionVO> permissions,
    List<EffectivePermissionSourceVO> roles,
    List<SystemVO> applications) {}
