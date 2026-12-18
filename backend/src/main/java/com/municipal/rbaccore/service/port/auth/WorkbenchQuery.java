package com.municipal.rbaccore.service.port.auth;

/** 本人入口的搜索和分页，不接受指定人员。 */
public record WorkbenchQuery(String q, int page, int size) {}
