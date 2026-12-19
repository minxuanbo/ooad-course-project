package com.municipal.rbaccore.service.port.user;

/** 员工资料整体替换命令，不携带登录工号、口令、授权或任职部门。 */
public record UpdateProfileCommand(String name, String phone, String position) {}
