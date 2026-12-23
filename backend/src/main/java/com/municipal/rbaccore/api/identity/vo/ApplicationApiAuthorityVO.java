package com.municipal.rbaccore.api.identity.vo;

/** 沿用课程协议字段名，回显查询的 API 权限短码及判断结果。 */
public record ApplicationApiAuthorityVO(String operationId, boolean allowed) {}
