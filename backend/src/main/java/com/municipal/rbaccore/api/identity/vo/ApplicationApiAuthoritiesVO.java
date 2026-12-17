package com.municipal.rbaccore.api.identity.vo;

import java.util.List;

/** 课程客户端按 operationIds 读取全局权限码，无业务授权时返回空数组。 */
public record ApplicationApiAuthoritiesVO(List<String> operationIds) {}
